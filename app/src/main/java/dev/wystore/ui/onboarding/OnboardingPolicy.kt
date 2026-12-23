package dev.wystore.ui.onboarding

import dev.wystore.BuildConfig
import dev.wystore.InstallQueueItem
import dev.wystore.InstallQueueStatus
import dev.wystore.data.GitHubRepository
import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedSource
import dev.wystore.updates.ReplaceOfferPolicy
import dev.wystore.updates.model.QueueErrorCode

/** Ordered steps of the 4-step first-install setup wizard. */
enum class OnboardingStep {
    SOURCES,
    INSTALL_METHOD_AND_PERMISSIONS,
    SMART_ADOPTION,
    QUICK_START
}

/** Explicit user resolution for an app with a confirmed APK signature conflict. */
enum class SignatureConflictChoice {
    SKIP,
    REINSTALL
}

/** Categorized installed apps shown on step 3 of onboarding. */
data class OnboardingAdoptionBuckets(
    /** Non-Google-Play installed apps matched in active sources with no signature conflict. */
    val cleanMatches: List<InstalledApp>,
    /** Installed apps from Google Play, kept collapsed and opt-in to prevent auto-update conflicts. */
    val googlePlayConflicts: List<InstalledApp>,
    /** Installed apps with a real verified APK/install signature incompatibility (never catalogue hints). */
    val signatureConflicts: List<InstalledApp>,
    /** Remaining unmanaged installed apps with no matched source in enabled catalogues. */
    val noSourceApps: List<InstalledApp>
) {
    val totalActionable: Int
        get() = cleanMatches.size + googlePlayConflicts.size + signatureConflicts.size
}

/** One optional popular starter app offered on step 4 (Quick start). */
data class OnboardingStarterApp(
    val packageName: String,
    val name: String,
    val subtitle: String,
    val source: ManagedSource,
    val iconUrl: String? = null,
    val githubRepository: GitHubRepository? = null
)

/**
 * Pure step navigation and smart app categorization logic for the first-install wizard.
 */
object OnboardingPolicy {

    val STEPS: List<OnboardingStep> = OnboardingStep.entries

    fun stepNumber(step: OnboardingStep): Int = step.ordinal + 1

    fun totalSteps(): Int = STEPS.size

    fun progress(step: OnboardingStep): Float = stepNumber(step).toFloat() / totalSteps().toFloat()

    fun next(step: OnboardingStep): OnboardingStep? = STEPS.getOrNull(step.ordinal + 1)

    fun previous(step: OnboardingStep): OnboardingStep? = STEPS.getOrNull(step.ordinal - 1)

    /**
     * Extracts ONLY packages that have hit a real APK/install signature incompatibility
     * (`INSTALL_CONFLICT` / `INSTALL_FAILED_UPDATE_INCOMPATIBLE` / verified APK mismatch).
     * Stale catalogue `signatureHint` values are intentionally ignored.
     */
    fun resolveSignatureConflictPackages(queue: List<InstallQueueItem>): Set<String> =
        queue.filter { item ->
            item.status == InstallQueueStatus.FAILED &&
                (item.errorCode == QueueErrorCode.INSTALL_CONFLICT ||
                    ReplaceOfferPolicy.offersReplace(item.errorCode, item.detail, appInstalled = true))
        }.mapTo(mutableSetOf()) { it.packageName }

    /**
     * Categorizes unmanaged installed apps into clean matches, Google Play conflict warnings,
     * real signature conflicts, and no-source apps.
     */
    fun categorizeInstalledApps(
        installed: List<InstalledApp>,
        managedPackages: Set<String>,
        knownSourcePackages: Set<String>,
        signatureConflictPackages: Set<String> = emptySet(),
        selfPackageName: String = BuildConfig.APPLICATION_ID
    ): OnboardingAdoptionBuckets {
        val candidates = installed
            .filterNot { it.packageName == selfPackageName || it.packageName in managedPackages }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }

        val clean = mutableListOf<InstalledApp>()
        val googlePlay = mutableListOf<InstalledApp>()
        val signature = mutableListOf<InstalledApp>()
        val noSource = mutableListOf<InstalledApp>()

        for (app in candidates) {
            when {
                app.packageName in signatureConflictPackages -> signature += app
                app.source == InstallSource.GOOGLE_PLAY -> googlePlay += app
                app.packageName in knownSourcePackages -> clean += app
                else -> noSource += app
            }
        }

        return OnboardingAdoptionBuckets(
            cleanMatches = clean,
            googlePlayConflicts = googlePlay,
            signatureConflicts = signature,
            noSourceApps = noSource
        )
    }

    /**
     * Pre-selects ONLY safe/clean matches. Google Play apps and signature conflicts are never
     * pre-selected by default.
     */
    fun defaultSelectedPackages(buckets: OnboardingAdoptionBuckets): Set<String> =
        buckets.cleanMatches.mapTo(mutableSetOf()) { it.packageName }

    /** Defaults every real signature conflict to [SignatureConflictChoice.SKIP] so no surprise uninstall happens. */
    fun defaultSignatureChoices(buckets: OnboardingAdoptionBuckets): Map<String, SignatureConflictChoice> =
        buckets.signatureConflicts.associate { it.packageName to SignatureConflictChoice.SKIP }

    /** Filters starter picks to enabled sources and excludes already-installed apps if requested. */
    fun filterStarterPicks(
        picks: List<OnboardingStarterApp>,
        rustoreEnabled: Boolean = true,
        libraryEnabled: Boolean = true,
        githubEnabled: Boolean = true,
        fdroidEnabled: Boolean = true
    ): List<OnboardingStarterApp> = picks
        .filter { pick ->
            when (pick.source) {
                ManagedSource.RUSTORE -> rustoreEnabled
                ManagedSource.WY_STORE -> libraryEnabled
                ManagedSource.GITHUB -> githubEnabled
                ManagedSource.FDROID -> fdroidEnabled
            }
        }
        .distinctBy { "${it.source.name}:${it.packageName}" }
}
