package dev.wystore.updates

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import dev.wystore.BuildConfig
import dev.wystore.data.SigningVerifier
import dev.wystore.localization.VerificationTextResolver
import dev.wystore.data.StoreRepository
import dev.wystore.data.local.InstallSessionEntity
import dev.wystore.data.local.WyStoreDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * These split parts cannot be installed on this device: it refuses sessions, and the install
 * intent takes a single file. Not a failure of the download - the same app is fetched again whole.
 */
class WholeApkRequiredException(val queueId: String, val packageName: String) :
    IllegalStateException("Split APKs need an installer session, which this device refuses")

sealed interface PreparedInstall {
    val queueId: String
    val packageName: String

    data class LegacySingleApk(
        override val queueId: String,
        override val packageName: String,
        val intent: Intent
    ) : PreparedInstall

    data class Session(
        override val queueId: String,
        override val packageName: String,
        val sessionId: Int,
        val callbackToken: String,
        /** Asked Android to skip the dialog; see [SilentInstallRefusal]. */
        val silent: Boolean = false
    ) : PreparedInstall
}

/**
 * API-gated [PackageInstaller.SessionParams] configuration computed independently of the Android
 * framework so unit tests can assert every SDK boundary directly on the JVM.
 */
data class InstallSessionParamsSpec(
    val packageName: String,
    val installReason: Int,
    val packageSource: Int?,
    val requireUserAction: Int?,
    val requestUpdateOwnership: Boolean,
    val requestsSilence: Boolean
)

object InstallSessionParamsPolicy {
    @SuppressLint("InlinedApi")
    fun build(
        sdkInt: Int,
        packageName: String,
        silent: Boolean,
        requiresUpdateOwnership: Boolean
    ): InstallSessionParamsSpec {
        val requestsSilence = silent && !requiresUpdateOwnership && sdkInt >= Build.VERSION_CODES.S
        val requireUserAction = when {
            requiresUpdateOwnership && sdkInt >= Build.VERSION_CODES.S ->
                PackageInstaller.SessionParams.USER_ACTION_REQUIRED
            requestsSilence ->
                PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED
            else -> null
        }
        val packageSource = if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            PackageInstaller.PACKAGE_SOURCE_STORE
        } else {
            null
        }
        return InstallSessionParamsSpec(
            packageName = packageName,
            installReason = PackageManager.INSTALL_REASON_USER,
            packageSource = packageSource,
            requireUserAction = requireUserAction,
            requestUpdateOwnership = sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            requestsSilence = requestsSilence
        )
    }
}

class InstallSessionWriter(private val context: Context) {
    private val appContext = context.applicationContext
    private val database = WyStoreDatabase.getInstance(appContext)
    private val packageInstaller = appContext.packageManager.packageInstaller
    private val storeRepository = StoreRepository(appContext)

    suspend fun prepare(queueId: String): PreparedInstall = withContext(Dispatchers.IO) {
        val entity = database.updateQueueDao.getById(queueId)
            ?: throw IllegalArgumentException("Queue item not found: $queueId")

        SourceSelectionCoordinator.requireCurrent(appContext, entity)
        if (entity.sourceReplacement && storeRepository.installedAppFresh(entity.packageName) != null) {
            throw dev.wystore.data.TransferFailure(false, dev.wystore.updates.model.QueueErrorCode.SIGNATURE,
                detail = "Replacement requires explicit removal confirmation")
        }
        val artifacts = database.updateQueueDao.getArtifactsForQueue(queueId)
        val files = QueueArtifactIntegrity.requireMatches(entity, artifacts)
        require(files.isNotEmpty() && files.all { it.isFile && it.length() > 0L }) {
            "Downloaded APK files are missing or unreadable"
        }

        val installed = storeRepository.installedAppFresh(entity.packageName)
        val verification = SigningVerifier.verifyArtifacts(
            packageManager = appContext.packageManager,
            files = files,
            installed = installed,
            expectedPackageName = entity.packageName,
            // Download time allowed the same version through because a person asked for it, and
            // this check refused it again at the last step: "hand updates to Wy Store" fetched the
            // APK and then answered "nothing to update". The install is the point - it is what
            // makes Wy Store the installer of record.
            allowReinstall = QueueOrigin.isUserRequested(entity.priority)
        )
        if (!verification.isValid) {
            throw IllegalStateException(
                verification.error?.let { VerificationTextResolver.resolve(appContext, it) }
                    ?: appContext.getString(dev.wystore.R.string.msg_install_reverify_failed)
            )
        }
        if (verification.identity.versionCode != entity.versionCode) {
            throw dev.wystore.data.TransferFailure(false, dev.wystore.updates.model.QueueErrorCode.INTEGRITY,
                detail = "The archive version changed after verification")
        }

        val silent = SilentUpdatePolicy.allows(
            enabled = storeRepository.settings().silentUpdatesEnabled,
            refusedOnThisFirmware = SilentInstallRefusal(appContext).refusedOnThisFirmware(),
            // Asked of the package manager rather than of the library: StoreRepository leaves Wy
            // Store out of the installed list on purpose, and reading "is this an update?" from
            // there made every self-update look like a first install.
            isUpdate = isInstalled(entity.packageName),
            installerOfRecord = installerOfRecord(entity.packageName),
            ownPackageName = appContext.packageName,
            requiresUpdateOwnership = entity.requiresUpdateOwnership,
            requiresUserConfirmation = entity.requiresUserConfirmation
        )

        val sessionsRefused = SessionInstallSupport(appContext).sessionsRefused()
        when (UserInstallRouting.select(Build.VERSION.SDK_INT, files.size, sessionsRefused)) {
            UserInstallRoute.LEGACY_SINGLE_APK -> prepareLegacySingleApk(queueId, entity.packageName, files.single())
            UserInstallRoute.PACKAGE_INSTALLER_SESSION ->
                prepareSession(queueId, entity.packageName, files, silent, entity.requiresUpdateOwnership)
            UserInstallRoute.WHOLE_APK_REQUIRED -> throw WholeApkRequiredException(queueId, entity.packageName)
        }
    }

    private fun prepareLegacySingleApk(queueId: String, packageName: String, file: File): PreparedInstall.LegacySingleApk {
        val uri = FileProvider.getUriForFile(appContext, "${BuildConfig.APPLICATION_ID}.pending-updates", file)
        val intent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            clipData = ClipData.newRawUri("APK", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return PreparedInstall.LegacySingleApk(queueId, packageName, intent)
    }

    private fun isInstalled(packageName: String): Boolean = dev.wystore.data.InstalledPackageLookup.isInstalled(appContext.packageManager, packageName)

    /** Who Android considers responsible for this app, or null when nobody was given the job. */
    private fun installerOfRecord(packageName: String): String? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            appContext.packageManager.getInstallSourceInfo(packageName).let { source ->
                if (Build.VERSION.SDK_INT >= 34) source.updateOwnerPackageName ?: source.installingPackageName
                else source.installingPackageName
            }
        } else {
            @Suppress("DEPRECATION")
            appContext.packageManager.getInstallerPackageName(packageName)
        }
    }.getOrNull()

    private suspend fun prepareSession(
        queueId: String,
        packageName: String,
        files: List<File>,
        silent: Boolean,
        requiresUpdateOwnership: Boolean
    ): PreparedInstall.Session {
        val spec = InstallSessionParamsPolicy.build(
            sdkInt = Build.VERSION.SDK_INT,
            packageName = packageName,
            silent = silent,
            requiresUpdateOwnership = requiresUpdateOwnership
        )
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(spec.packageName)
            setInstallReason(spec.installReason)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                spec.packageSource?.let(::setPackageSource)
            }
            // A request, not an instruction. When Android declines - the app targets too old an
            // API, someone else has since become its installer - the session reports that user
            // action is needed and the ordinary confirmation runs, exactly as it did before.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                spec.requireUserAction?.let(::setRequireUserAction)
            }
            // Android 14 can assign update ownership on initial installation. This requests that
            // role; Android may decline it or exempt another installer from the ownership prompt,
            // including privileged installers operating in managed profiles.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && spec.requestUpdateOwnership) {
                setRequestUpdateOwnership(true)
            }
        }
        val sessionId = packageInstaller.createSession(params)
        // Recorded against the row so a session can be told from a later one in the database;
        // it is not a security check. Nothing needs one here: the result comes back to a receiver
        // declared exported="false" through an explicit intent, so no other app can deliver to it,
        // and the queue id in the same intent already says which item the result belongs to.
        val callbackToken = InstallAttemptTracker.current(queueId) ?: UUID.randomUUID().toString()

        try {
            packageInstaller.openSession(sessionId).use { session ->
                files.forEachIndexed { index, file ->
                    file.inputStream().use { input ->
                        session.openWrite("artifact_$index.apk", 0, file.length()).use { output ->
                            input.copyTo(output)
                            session.fsync(output)
                        }
                    }
                }
            }

            database.updateQueueDao.insertOrReplaceSession(
                InstallSessionEntity(
                    queueId = queueId,
                    packageName = packageName,
                    sessionId = sessionId,
                    callbackToken = callbackToken,
                    state = SESSION_PREPARED
                )
            )

            return PreparedInstall.Session(queueId, packageName, sessionId, callbackToken, spec.requestsSilence)
        } catch (e: Exception) {
            packageInstaller.abandonSession(sessionId)
            throw e
        }
    }

    suspend fun commitSession(session: PreparedInstall.Session) = withContext(Dispatchers.IO) {
        val ownsAttempt = InstallAttemptTracker.current(session.queueId) == null
        if (ownsAttempt) check(InstallAttemptTracker.begin(session.queueId, session.callbackToken) != null)
        check(InstallAttemptTracker.current(session.queueId) == session.callbackToken)
        try { SourceSelectionGate.locked {
        val row = database.updateQueueDao.getById(session.queueId) ?: error("Install request was removed")
        SourceSelectionCoordinator.requireCurrent(appContext, row)
        check(row.state == dev.wystore.updates.model.QueueState.INSTALLING.name) { "Install request is no longer active" }
        database.updateQueueDao.updateSessionState(session.queueId, SESSION_COMMITTED, System.currentTimeMillis())
        val callbackIntent = Intent(appContext, InstallResultReceiver::class.java).apply {
            action = ACTION_INSTALL_RESULT
            putExtra(EXTRA_QUEUE_ID, session.queueId)
            putExtra(EXTRA_PACKAGE_NAME, session.packageName)
            putExtra(EXTRA_SESSION_ID, session.sessionId)
            putExtra(EXTRA_SILENT, session.silent)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val pendingIntent = PendingIntent.getBroadcast(appContext, session.sessionId, callbackIntent, flags)

        packageInstaller.openSession(session.sessionId).use { openSession ->
            openSession.commit(pendingIntent.intentSender)
        }
        } } finally { if (ownsAttempt) InstallAttemptTracker.end(session.queueId, session.callbackToken) }
    }

    /**
     * Drops a prepared-but-never-committed session. Without this the staged bytes stay charged to
     * the app's session quota until Android decides to reap them.
     */
    suspend fun abandon(queueId: String): Boolean = withContext(Dispatchers.IO) {
        val session = database.updateQueueDao.getSession(queueId) ?: return@withContext true
        if (packageInstaller.getSessionInfo(session.sessionId) != null) packageInstaller.abandonSession(session.sessionId)
        if (packageInstaller.getSessionInfo(session.sessionId) != null) return@withContext false
        database.updateQueueDao.deleteSession(queueId)
        true
    }

    companion object {
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        /** Derived, so two builds with different ids never answer for each other's installs. */
        const val ACTION_INSTALL_RESULT = BuildConfig.APPLICATION_ID + ".action.INSTALL_RESULT"
        const val EXTRA_QUEUE_ID = "extra_queue_id"
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_SESSION_ID = "extra_session_id"
        const val EXTRA_SILENT = "extra_silent"

        const val SESSION_PREPARED = "PREPARED"
        const val SESSION_COMMITTED = "COMMITTED"

        /**
         * Android asked for the user's answer. The session's updatedAt then says when, which is
         * what [StuckInstallPolicy] needs to tell an abandoned dialog from a running install.
         */
        const val SESSION_AWAITING_USER = "AWAITING_USER"
    }
}
