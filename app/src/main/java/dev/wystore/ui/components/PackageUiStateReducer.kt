package dev.wystore.ui.components

import android.content.res.Resources
import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.data.AndroidSdkCompatibility
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.PendingUpdate
import dev.wystore.data.StoreApp
import dev.wystore.data.VerificationError
import dev.wystore.updates.QueuePauseReasonPolicy
import dev.wystore.updates.UnverifiedSourceConsent

object PackageUiStateReducer {
    fun reduce(
        app: StoreApp? = null,
        installed: InstalledApp? = null,
        managed: ManagedApp? = null,
        queueItem: InstallQueueItem? = null,
        pendingUpdate: PendingUpdate? = null,
        deviceSdkInt: Int = android.os.Build.VERSION.SDK_INT,
        resources: Resources? = null,
        installedSnapshotReady: Boolean = true
    ): PackageUiState = reduceState(
        app,
        installed,
        managed,
        queueItem,
        pendingUpdate,
        deviceSdkInt,
        resources,
        installedSnapshotReady
    ).let { reduced -> reduced.copy(
        // What the catalogue says about the app, whatever is happening to it: a row reads like a
        // store listing - rating and section - rather than like a package dump.
        rating = app?.rating?.takeIf { it > 0.0 },
        category = app?.categories?.firstOrNull()?.takeIf { it.isNotBlank() },
        availableSources = app?.availableSources.orEmpty(),
        sourceProvenance = queueItem?.takeUnless { it.status == InstallQueueStatus.COMPLETE || it.status == InstallQueueStatus.CANCELED }
            ?.source?.name ?: reduced.sourceProvenance
    ) }

    private fun reduceState(
        app: StoreApp?,
        installed: InstalledApp?,
        managed: ManagedApp?,
        queueItem: InstallQueueItem?,
        pendingUpdate: PendingUpdate?,
        deviceSdkInt: Int,
        resources: Resources?,
        installedSnapshotReady: Boolean
    ): PackageUiState {
        val packageName = app?.packageName
            ?: installed?.packageName
            ?: managed?.packageName
            ?: queueItem?.packageName
            ?: pendingUpdate?.packageName
            ?: ""

        val label = app?.name
            ?: installed?.label
            ?: managed?.label
            ?: queueItem?.label
            ?: pendingUpdate?.label
            ?: packageName

        val iconUrl = app?.iconUrl
        val publisher = app?.publisher

        // The source gives either an API level or a release number, and the two are not the same
        // scale: read as an API level, "Android 9" is SDK 9 and passes on every device there is.
        val minSdk = app?.minSdkVersion
            ?: app?.minAndroidVersion?.let(AndroidSdkCompatibility::sdkForRelease)
        val effectiveSdk = if (deviceSdkInt > 0) deviceSdkInt else 35
        val isCompatible = (minSdk == null || effectiveSdk >= minSdk) && app?.installationAvailable != false

        if (queueItem != null) {
            val progressFraction = queueItem.progress?.fraction
            // Speed only once there is one: the first sample has nothing to compare against.
            val transferInfo = queueItem.progress?.let {
                val sizes = "${formatSize(resources, it.downloadedBytes)} / ${formatSize(resources, it.totalBytes)}"
                if (it.bytesPerSecond > 0 && resources != null) "$sizes · ${formatSpeed(resources, it.bytesPerSecond)}" else sizes
            }

            when (queueItem.status) {
                InstallQueueStatus.DOWNLOADING -> {
                    return PackageUiState(
                        packageName = packageName,
                        label = label,
                        versionName = app?.versionName ?: installed?.versionName,
                        versionCode = app?.versionCode ?: installed?.versionCode,
                        iconUrl = iconUrl,
                        publisher = publisher,
                        status = StatusMessage(
                            StatusCode.DOWNLOADING,
                            queueItem.progress?.let { progress ->
                                mapOf(
                                    "percent" to "${(progress.fraction * 100).toInt()}",
                                    "downloaded" to formatSize(resources, progress.downloadedBytes),
                                    "total" to formatSize(resources, progress.totalBytes)
                                )
                            } ?: emptyMap()
                        ),
                        primaryAction = PrimaryAction.Pause,
                        secondaryAction = SecondaryAction.Cancel,
                        progress = progressFraction,
                        transferInfo = transferInfo,
                        sourceProvenance = managed?.source?.name ?: app?.source?.name,
                        isCompatible = isCompatible
                    )
                }
                InstallQueueStatus.PAUSED -> {
                    val reason = QueuePauseReasonPolicy.decode(queueItem.detail)
                    return PackageUiState(
                        packageName = packageName,
                        label = label,
                        versionName = app?.versionName ?: installed?.versionName,
                        versionCode = app?.versionCode ?: installed?.versionCode,
                        iconUrl = iconUrl,
                        publisher = publisher,
                        status = StatusMessage(
                            code = StatusCode.PAUSED,
                            args = mapOf(StatusMessage.ARG_PAUSE_REASON to reason.name)
                        ),
                        primaryAction = PrimaryAction.Resume,
                        secondaryAction = SecondaryAction.Cancel,
                        // The bytes already fetched are kept, and the bar keeps showing them:
                        // a paused download that reads as empty looks like a lost one.
                        progress = progressFraction,
                        transferInfo = null,
                        sourceProvenance = managed?.source?.name ?: app?.source?.name,
                        isCompatible = isCompatible,
                        pauseReason = reason
                    )
                }
                InstallQueueStatus.VERIFYING -> {
                    return PackageUiState(
                        packageName = packageName,
                        label = label,
                        versionName = app?.versionName ?: installed?.versionName,
                        versionCode = app?.versionCode ?: installed?.versionCode,
                        iconUrl = iconUrl,
                        publisher = publisher,
                        status = StatusMessage(StatusCode.VERIFYING),
                        primaryAction = PrimaryAction.Installing,
                        secondaryAction = null,
                        progress = null,
                        transferInfo = null,
                        sourceProvenance = managed?.source?.name ?: app?.source?.name,
                        isCompatible = isCompatible
                    )
                }
                InstallQueueStatus.INSTALLING -> {
                    val statusCode = if (queueItem.awaitingConfirmation) {
                        StatusCode.AWAITING_USER_CONFIRMATION
                    } else {
                        StatusCode.INSTALLING
                    }
                    return PackageUiState(
                        packageName = packageName,
                        label = label,
                        versionName = app?.versionName ?: installed?.versionName,
                        versionCode = app?.versionCode ?: installed?.versionCode,
                        iconUrl = iconUrl,
                        publisher = publisher,
                        status = StatusMessage(statusCode),
                        primaryAction = PrimaryAction.Installing,
                        secondaryAction = if (queueItem.awaitingConfirmation) SecondaryAction.Cancel else null,
                        progress = null,
                        transferInfo = null,
                        sourceProvenance = managed?.source?.name ?: app?.source?.name,
                        isCompatible = isCompatible
                    )
                }
                InstallQueueStatus.READY -> {
                    // Downloaded and verified: the only thing left is the user's confirmation, so the
                    // card offers Install. Even if pendingUpdate's separate IO flow lags briefly behind
                    // the queue emission, keep READY_TO_INSTALL instead of flashing NOT_INSTALLED.
                    return PackageUiState(
                        packageName = packageName,
                        label = label,
                        versionName = pendingUpdate?.versionName
                            ?: queueItem.versionName.takeIf { it.isNotBlank() }
                            ?: app?.versionName
                            ?: installed?.versionName,
                        versionCode = pendingUpdate?.versionCode ?: app?.versionCode ?: installed?.versionCode,
                        iconUrl = iconUrl,
                        publisher = publisher,
                        status = StatusMessage(StatusCode.READY_TO_INSTALL),
                        primaryAction = PrimaryAction.Install,
                        secondaryAction = SecondaryAction.Cancel,
                        progress = null,
                        transferInfo = null,
                        sourceProvenance = pendingUpdate?.source?.name ?: queueItem.source.name,
                        isCompatible = isCompatible
                    )
                }
                InstallQueueStatus.CANCELED -> {
                    return PackageUiState(
                        packageName = packageName,
                        label = label,
                        versionName = app?.versionName ?: installed?.versionName,
                        versionCode = app?.versionCode ?: installed?.versionCode,
                        iconUrl = iconUrl,
                        publisher = publisher,
                        status = StatusMessage(StatusCode.CANCELLED),
                        primaryAction = PrimaryAction.Retry,
                        secondaryAction = null,
                        progress = null,
                        transferInfo = null,
                        sourceProvenance = managed?.source?.name ?: app?.source?.name,
                        isCompatible = isCompatible
                    )
                }
                InstallQueueStatus.RESOLVING, InstallQueueStatus.QUEUED -> {
                    return PackageUiState(
                        packageName = packageName,
                        label = label,
                        versionName = app?.versionName ?: installed?.versionName,
                        versionCode = app?.versionCode ?: installed?.versionCode,
                        iconUrl = iconUrl,
                        publisher = publisher,
                        status = StatusMessage(StatusCode.QUEUED),
                        // Waiting in line, and the useful thing to offer is a way out of the
                        // line. This used to read "Continue" and do nothing at all: it asked
                        // Android to install a file that had not been downloaded, while the other
                        // path returns early because the package is already queued.
                        primaryAction = PrimaryAction.DownloadNow,
                        secondaryAction = SecondaryAction.Cancel,
                        progress = null,
                        transferInfo = null,
                        sourceProvenance = managed?.source?.name ?: app?.source?.name,
                        isCompatible = isCompatible
                    )
                }
                InstallQueueStatus.FAILED -> {
                    val unconfirmed = UnverifiedSourceConsent
                        .isAnswerable(queueItem.errorCode, queueItem.detail)
                    return PackageUiState(
                        packageName = packageName,
                        label = label,
                        versionName = app?.versionName ?: installed?.versionName,
                        versionCode = app?.versionCode ?: installed?.versionCode,
                        iconUrl = iconUrl,
                        publisher = publisher,
                        status = StatusMessage(
                            code = FailureStatusPolicy.statusFor(queueItem.errorCode, queueItem.detail),
                            args = failureArgs(queueItem)
                        ),
                        // Retrying a file the source refused to vouch for fetches the same file and
                        // refuses it again, so the answer is the button and the retry stands beside
                        // it - the download can also simply have gone wrong on the way.
                        primaryAction = if (unconfirmed) PrimaryAction.ConfirmSource else PrimaryAction.Retry,
                        secondaryAction = if (unconfirmed) SecondaryAction.Retry else null,
                        progress = null,
                        // Nothing is being transferred. The failure detail used to be passed here,
                        // which put the same untranslated sentence under the row a second time -
                        // and, because the row draws a bar whenever it has transfer text, ran a
                        // progress animation under a download that had stopped.
                        transferInfo = null,
                        sourceProvenance = managed?.source?.name ?: app?.source?.name,
                        isCompatible = isCompatible
                    )
                }
                InstallQueueStatus.COMPLETE -> {
                    // Fallthrough to installed handling
                }
            }
        }

        if (pendingUpdate != null) {
            return PackageUiState(
                packageName = packageName,
                label = label,
                versionName = pendingUpdate.versionName,
                versionCode = pendingUpdate.versionCode,
                iconUrl = iconUrl,
                publisher = publisher,
                status = StatusMessage(StatusCode.READY_TO_INSTALL),
                primaryAction = PrimaryAction.Install,
                secondaryAction = null,
                progress = null,
                transferInfo = null,
                sourceProvenance = pendingUpdate.source.name,
                isCompatible = isCompatible
            )
        }

        if (!isCompatible) {
            return PackageUiState(
                packageName = packageName,
                label = label,
                versionName = app?.versionName,
                versionCode = app?.versionCode,
                iconUrl = iconUrl,
                publisher = publisher,
                status = StatusMessage(StatusCode.SKIPPED),
                primaryAction = PrimaryAction.None,
                secondaryAction = null,
                progress = null,
                transferInfo = null,
                sourceProvenance = app?.source?.name,
                isCompatible = false
            )
        }

        if (installed != null) {
            val hasUpdate = app != null && app.versionCode > installed.versionCode
            if (hasUpdate) {
                return PackageUiState(
                    packageName = packageName,
                    label = label,
                    versionName = app.versionName,
                    versionCode = app.versionCode,
                    iconUrl = iconUrl,
                    publisher = publisher,
                    status = StatusMessage(StatusCode.OFFER_NEXT),
                    primaryAction = PrimaryAction.Update,
                    secondaryAction = null,
                    progress = null,
                    transferInfo = null,
                    sourceProvenance = managed?.source?.name ?: app.source.name,
                    isCompatible = true
                )
            } else {
                return PackageUiState(
                    packageName = packageName,
                    label = label,
                    versionName = installed.versionName,
                    versionCode = installed.versionCode,
                    iconUrl = iconUrl,
                    publisher = publisher,
                    status = StatusMessage(StatusCode.INSTALLED),
                    primaryAction = PrimaryAction.Open,
                    secondaryAction = null,
                    progress = null,
                    transferInfo = null,
                    sourceProvenance = managed?.source?.name ?: installed.source.name,
                    isCompatible = true
                )
            }
        }

        // During an active install or a transient PackageManager failure, the bulk installed list
        // can momentarily miss a package (or be empty) while `managed` still confirms the app is
        // on the device. Never collapse a known-managed app or an unloaded snapshot into
        // NOT_INSTALLED / "Install".
        if (managed != null) {
            return PackageUiState(
                packageName = packageName,
                label = label,
                versionName = app?.versionName,
                versionCode = app?.versionCode,
                iconUrl = iconUrl,
                publisher = publisher,
                status = StatusMessage(StatusCode.INSTALLED),
                primaryAction = PrimaryAction.Open,
                secondaryAction = null,
                progress = null,
                transferInfo = null,
                sourceProvenance = managed.source?.name ?: app?.source?.name,
                isCompatible = true
            )
        }

        if (!installedSnapshotReady) {
            return PackageUiState(
                packageName = packageName,
                label = label,
                versionName = app?.versionName,
                versionCode = app?.versionCode,
                iconUrl = iconUrl,
                publisher = publisher,
                status = StatusMessage(StatusCode.CHECKING),
                primaryAction = PrimaryAction.None,
                secondaryAction = null,
                progress = null,
                transferInfo = null,
                sourceProvenance = app?.source?.name,
                isCompatible = true
            )
        }

        return PackageUiState(
            packageName = packageName,
            label = label,
            versionName = app?.versionName,
            versionCode = app?.versionCode,
            iconUrl = iconUrl,
            publisher = publisher,
            // Nothing has been downloaded for this one: it is a catalogue entry the device does
            // not have. Saying "ready to install" here read exactly like an update already waiting
            // on disk, which is a different state with the same words.
            status = StatusMessage(StatusCode.NOT_INSTALLED),
            primaryAction = PrimaryAction.Install,
            secondaryAction = null,
            progress = null,
            transferInfo = null,
            sourceProvenance = app?.source?.name,
            isCompatible = true
        )
    }
}

/**
 * The codes a failed row passes to the resolver: what the queue recorded, and - when the detail
 * names one - which of verification's checks refused the file. The detail itself goes no further.
 */
private fun failureArgs(queueItem: InstallQueueItem): Map<String, String> = buildMap {
    queueItem.errorCode?.let { put(StatusMessage.ARG_ERROR_CODE, it.name) }
    queueItem.detail
        ?.takeIf { name -> VerificationError.entries.any { it.name == name } }
        ?.let { put(StatusMessage.ARG_VERIFICATION_ERROR, it) }
}
