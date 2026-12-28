package dev.wystore.agent

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import dev.wystore.data.GitHubCatalog
import dev.wystore.data.GitHubRepository
import dev.wystore.data.GitHubRepositoryParser
import dev.wystore.data.ManagedApp
import dev.wystore.data.ManagedSource
import dev.wystore.data.PackageNameValidator
import dev.wystore.data.ReservedGitHubRepository
import dev.wystore.updates.model.QueueItemSnapshot
import dev.wystore.updates.model.QueueState

/**
 * The decisions behind [AgentProvider], kept free of Android so they can be tested.
 *
 * The provider is how an agent on a computer asks Wy Store, over adb, to fetch a list of apps that
 * the agent then installs with Wy Store as their installer - see docs/plans/2026-10-09-adb-agent-install.md.
 */
object AgentPolicy {
    const val AUTHORITY = "app.wystore.agent"
    const val MAX_PACKAGES = 50

    private const val SHELL_UID = 2000
    private const val ROOT_UID = 0

    /**
     * Only adb's shell, or root, may drive installs. The provider has to be exported for
     * `content call` to reach it, so the uid is the whole of the protection.
     */
    fun isAllowedCaller(uid: Int): Boolean = uid == SHELL_UID || uid == ROOT_UID

    enum class RequestedSource {
        AUTO,
        RUSTORE,
        WY_STORE,
        FDROID,
        GITHUB;

        fun toManagedSourceOrNull(): ManagedSource? = when (this) {
            AUTO -> null
            RUSTORE -> ManagedSource.RUSTORE
            WY_STORE -> ManagedSource.WY_STORE
            FDROID -> ManagedSource.FDROID
            GITHUB -> ManagedSource.GITHUB
        }
    }

    data class InstallRequest(
        val raw: String,
        val source: RequestedSource,
        val packageName: String? = null,
        val githubRepository: GitHubRepository? = null
    ) {
        val target: String
            get() = packageName ?: githubRepository?.displayName ?: raw
    }

    data class ParsedInstallRequests(
        val valid: List<InstallRequest>,
        val invalid: List<String>,
        val overLimit: List<String>,
        val invalidSource: String? = null
    )

    data class ParsedPackages(
        val valid: List<String>,
        val invalid: List<String>,
        val overLimit: List<String>
    )

    fun parseSource(raw: String?): RequestedSource? {
        val normalized = raw?.trim()?.lowercase()
        if (normalized.isNullOrEmpty()) return RequestedSource.AUTO
        return when (normalized) {
            "auto" -> RequestedSource.AUTO
            "rustore" -> RequestedSource.RUSTORE
            "wystore", "library", "wy_store" -> RequestedSource.WY_STORE
            "fdroid" -> RequestedSource.FDROID
            "github" -> RequestedSource.GITHUB
            else -> null
        }
    }

    fun parsePackages(argument: String?): ParsedPackages {
        val names = argument.orEmpty()
            .split(',', ' ', '\n', '\t', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val (valid, invalid) = names.partition(::isValidPackageName)
        return ParsedPackages(valid.take(MAX_PACKAGES), invalid, valid.drop(MAX_PACKAGES))
    }

    /**
     * Parses a multi-source install request list. Each item may specify an explicit
     * `<source>:<target>` prefix (`auto`, `rustore`, `wystore`, `library`, `fdroid`, `github`),
     * falling back to [defaultSourceArg] (defaulting to `auto`) when unprefixed.
     */
    fun parseInstallRequests(
        argument: String?,
        defaultSourceArg: String? = null
    ): ParsedInstallRequests {
        val defaultSource = parseSource(defaultSourceArg)
        val invalidSource = if (defaultSource == null) defaultSourceArg?.trim() else null
        val tokens = argument.orEmpty()
            .split(',', ' ', '\n', '\t', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val valid = mutableListOf<InstallRequest>()
        val invalid = mutableListOf<String>()
        val seenValid = LinkedHashSet<String>()
        val seenInvalid = LinkedHashSet<String>()

        for (token in tokens) {
            val request = parseSingleRequest(token, defaultSource)
            if (request == null) {
                if (seenInvalid.add(token)) invalid += token
                continue
            }
            val dedupKey = if (request.source == RequestedSource.GITHUB) {
                "GITHUB|${request.githubRepository?.displayName?.lowercase().orEmpty()}"
            } else {
                "${request.source.name}|${request.packageName.orEmpty()}"
            }
            if (seenValid.add(dedupKey)) {
                valid += request
            }
        }
        return ParsedInstallRequests(
            valid = valid.take(MAX_PACKAGES),
            invalid = invalid,
            overLimit = valid.drop(MAX_PACKAGES).map { it.raw },
            invalidSource = invalidSource
        )
    }

    private fun parseSingleRequest(
        token: String,
        defaultSource: RequestedSource?
    ): InstallRequest? {
        val isHttpUrl = token.startsWith("https://", ignoreCase = true) ||
            token.startsWith("http://", ignoreCase = true)
        val colonIndex = if (isHttpUrl) -1 else token.indexOf(':')
        val source: RequestedSource
        val target: String
        if (colonIndex >= 0) {
            val prefix = token.substring(0, colonIndex).trim()
            if (prefix.isEmpty()) return null
            source = parseSource(prefix) ?: return null
            target = token.substring(colonIndex + 1).trim()
            if (target.isEmpty()) return null
        } else {
            source = defaultSource ?: return null
            target = token
        }

        return when (source) {
            RequestedSource.GITHUB -> {
                val repo = GitHubRepositoryParser.parseOrNull(target)
                if (repo != null) {
                    InstallRequest(
                        raw = token,
                        source = RequestedSource.GITHUB,
                        packageName = null,
                        githubRepository = repo
                    )
                } else if (isValidPackageName(target)) {
                    val curated = GitHubCatalog.findByPackage(target) ?: return null
                    InstallRequest(
                        raw = token,
                        source = RequestedSource.GITHUB,
                        packageName = target,
                        githubRepository = curated.repository
                    )
                } else {
                    null
                }
            }
            RequestedSource.AUTO,
            RequestedSource.RUSTORE,
            RequestedSource.WY_STORE,
            RequestedSource.FDROID -> {
                if (!isValidPackageName(target)) return null
                InstallRequest(
                    raw = token,
                    source = source,
                    packageName = target,
                    githubRepository = null
                )
            }
        }
    }

    private fun isValidPackageName(name: String): Boolean =
        runCatching { PackageNameValidator.requireValid(name) }.isSuccess

    /**
     * When `auto` resolves an already-managed app, keep its currently selected source (if that
     * source is still enabled and addressable) instead of probing RuStore first and forcing a
     * source switch or signature mismatch.
     */
    fun preferredManagedSourceForAuto(
        managed: ManagedApp?,
        libraryEnabled: Boolean,
        fdroidEnabled: Boolean,
        githubEnabled: Boolean
    ): ManagedSource? {
        val source = managed?.source ?: return null
        return when (source) {
            ManagedSource.RUSTORE -> ManagedSource.RUSTORE
            ManagedSource.WY_STORE -> if (libraryEnabled) ManagedSource.WY_STORE else null
            ManagedSource.FDROID -> if (fdroidEnabled) ManagedSource.FDROID else null
            ManagedSource.GITHUB -> {
                if (!githubEnabled) return null
                val repo = managed.githubRepository
                    ?: managed.knownGithubRepository
                    ?: GitHubCatalog.findByPackage(managed.packageName)?.repository
                    ?: return null
                if (ReservedGitHubRepository.error(repo) == null) ManagedSource.GITHUB else null
            }
        }
    }

    /**
     * Resolves the expected Android package name for a GitHub install target so managed-source
     * checks and verification run against the known package id even when the caller passed
     * `owner/repo` for a curated entry.
     */
    fun resolveGitHubExpectedPackageName(
        repository: GitHubRepository,
        requestedPackageName: String?
    ): String? {
        val curated = GitHubCatalog.find(repository.displayName)
        return when {
            requestedPackageName != null && (curated == null || curated.packageName == requestedPackageName) ->
                requestedPackageName
            curated?.packageName != null -> curated.packageName
            else -> null
        }
    }

    private val BUSY_QUEUE_STATES = setOf(
        QueueState.CHECKING,
        QueueState.DOWNLOADING,
        QueueState.VERIFYING,
        QueueState.INSTALLING,
        QueueState.READY_TO_INSTALL,
        QueueState.AWAITING_UNKNOWN_SOURCES_PERMISSION,
        QueueState.AWAITING_USER_CONFIRMATION
    )

    private val WAITING_QUEUE_STATES = setOf(
        QueueState.AVAILABLE,
        QueueState.PAUSED
    )

    /**
     * Selects an existing non-terminal GitHub row to reuse for the same repository: busy/ready
     * rows first, then waiting (`AVAILABLE`/`PAUSED`) rows so a background check's queued row is
     * promoted instead of duplicated.
     */
    fun selectReusableGitHubRow(rows: List<QueueItemSnapshot>): QueueItemSnapshot? {
        val busy = rows.filter { it.state in BUSY_QUEUE_STATES }.maxByOrNull { it.updatedAt }
        if (busy != null) return busy
        return rows.filter { it.state in WAITING_QUEUE_STATES }.maxByOrNull { it.updatedAt }
    }

    /**
     * Whether what is on the device now is the file Wy Store verified for this row: at least its
     * version, signed by exactly the keys checked at download. Anything else is someone else's
     * install and must not be adopted as Wy Store's.
     */
    fun confirmsInstall(
        expectedVersionCode: Long,
        verifiedDigests: Set<String>,
        installedVersionCode: Long?,
        installedDigests: Set<String>
    ): Boolean =
        verifiedDigests.isNotEmpty() &&
            installedVersionCode != null &&
            installedVersionCode >= expectedVersionCode &&
            installedDigests == verifiedDigests

    data class RowStatus(val row: QueueItemSnapshot, val artifactSizes: List<Long>)

    fun artifactUri(queueId: String, index: Int): String = "content://$AUTHORITY/artifact/$queueId/$index"

    fun statusJson(rows: List<RowStatus>): String = JsonObject().apply {
        add("rows", JsonArray().apply {
            rows.forEach { (row, sizes) ->
                add(JsonObject().apply {
                    addProperty("id", row.id)
                    addProperty("package", row.packageName)
                    addProperty("label", row.label)
                    addProperty("source", row.source.name)
                    row.githubRepository?.let { addProperty("githubRepository", it.displayName) }
                    addProperty("state", row.state.name)
                    addProperty("versionName", row.versionName)
                    addProperty("versionCode", row.versionCode)
                    addProperty("downloadedBytes", row.downloadedBytes)
                    addProperty("totalBytes", row.totalBytes)
                    row.errorCode?.let { addProperty("error", it.name) }
                    row.errorDetail?.let { addProperty("detail", it) }
                    add("artifacts", JsonArray().apply {
                        sizes.forEachIndexed { index, size ->
                            add(JsonObject().apply {
                                addProperty("uri", artifactUri(row.id, index))
                                addProperty("size", size)
                            })
                        }
                    })
                })
            }
        })
    }.toString()
}
