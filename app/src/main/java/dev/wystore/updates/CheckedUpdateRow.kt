package dev.wystore.updates

import dev.wystore.data.local.UpdateQueueEntity
import dev.wystore.updates.model.QueueState

/**
 * The row an update check writes for an update it found.
 *
 * A check finds the same update again on every run until it is installed, so the row is often one
 * that was already downloaded and verified. The row used to be rebuilt from defaults each time:
 * the verified signing digests were wiped, so tapping Install discarded the APK as unverifiable;
 * a row someone had started by hand dropped back to a background priority; and a refusal lost the
 * error code its Confirm/Replace actions are offered from. An existing row now takes only what the
 * check knows better - the name and version the source publishes - and keeps everything else.
 */
object CheckedUpdateRow {

    private val ALREADY_FETCHED_OR_IN_FLIGHT = setOf(
        QueueState.CHECKING.name,
        QueueState.DOWNLOADING.name,
        QueueState.PAUSED.name,
        QueueState.VERIFYING.name,
        QueueState.READY_TO_INSTALL.name,
        QueueState.AWAITING_UNKNOWN_SOURCES_PERMISSION.name,
        QueueState.AWAITING_USER_CONFIRMATION.name,
        QueueState.INSTALLING.name
    )

    private val TERMINAL_INSTALLED = setOf(
        QueueState.INSTALLED.name,
        QueueState.OFFER_NEXT.name
    )

    /**
     * The row of [rows] (one package's) that a check's finding belongs to.
     *
     * Terminal INSTALLED rows are excluded so a fresh check never merges into a finished install
     * or inherits its old manual priority (which enables allowReinstall). Among active/non-terminal
     * rows: exact version first; then GitHub release id (verification replaces the placeholder
     * versionCode with the APK's real version); then already-fetched/in-flight rows with matching
     * versionName (catalog versionCode can differ from the verified APK versionCode); last, a
     * non-terminal manual row that has no version yet.
     */
    fun existing(
        rows: List<UpdateQueueEntity>,
        versionCode: Long,
        source: String,
        githubReleaseId: Long?,
        versionName: String? = null
    ): UpdateQueueEntity? {
        val candidates = rows.filter { it.source == source && it.state !in TERMINAL_INSTALLED }
        return candidates.firstOrNull { it.versionCode == versionCode }
            ?: githubReleaseId?.let { release -> candidates.firstOrNull { it.githubReleaseId == release } }
            ?: versionName?.takeIf { it.isNotBlank() }?.let { name ->
                candidates.firstOrNull {
                    it.state in ALREADY_FETCHED_OR_IN_FLIGHT && it.versionName.equals(name, ignoreCase = true)
                }
            }
            ?: candidates.firstOrNull { it.versionCode == 0L }
    }

    fun merge(
        existing: UpdateQueueEntity?,
        newId: String,
        packageName: String,
        label: String,
        versionName: String,
        versionCode: Long,
        source: String,
        priority: Int,
        githubRepositoryOwner: String?,
        githubRepositoryName: String?,
        githubReleaseId: Long?,
        now: Long
    ): UpdateQueueEntity = existing?.copy(
        label = label,
        versionName = versionName,
        // A row started by hand knows its version only once verified; until then it is zero.
        versionCode = if (existing.versionCode == 0L) versionCode else existing.versionCode,
        priority = maxOf(existing.priority, priority),
        githubRepositoryOwner = existing.githubRepositoryOwner ?: githubRepositoryOwner,
        githubRepositoryName = existing.githubRepositoryName ?: githubRepositoryName,
        githubReleaseId = existing.githubReleaseId ?: githubReleaseId,
        updatedAt = now
    ) ?: UpdateQueueEntity(
        id = newId,
        packageName = packageName,
        label = label,
        versionName = versionName,
        versionCode = versionCode,
        source = source,
        state = QueueState.AVAILABLE.name,
        priority = priority,
        githubRepositoryOwner = githubRepositoryOwner,
        githubRepositoryName = githubRepositoryName,
        githubReleaseId = githubReleaseId,
        createdAt = now,
        updatedAt = now
    )
}
