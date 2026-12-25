package dev.wystore.data

object AppSourceIdentity {
    fun merge(
        apps: List<StoreApp>,
        ruStoreUnavailablePackages: Set<String> = emptySet()
    ): List<StoreApp> = apps.groupBy { it.packageName }.values.map { matches ->
        val primary = selectPrimary(matches, ruStoreUnavailablePackages)
        val mergedSources = matches.flatMapTo(LinkedHashSet()) { it.availableSources + it.source }
        val effectiveSources = if (
            primary.packageName in ruStoreUnavailablePackages &&
            primary.source != ManagedSource.RUSTORE &&
            mergedSources.any { it != ManagedSource.RUSTORE }
        ) {
            mergedSources - ManagedSource.RUSTORE
        } else {
            mergedSources
        }
        primary.copy(availableSources = effectiveSources)
    }

    private fun selectPrimary(
        matches: List<StoreApp>,
        ruStoreUnavailablePackages: Set<String>
    ): StoreApp {
        if (matches.size <= 1) return matches.first()
        val first = matches.first()
        val firstUnavailableRuStore = first.source == ManagedSource.RUSTORE &&
            (first.packageName in ruStoreUnavailablePackages || !first.installationAvailable)
        if (!firstUnavailableRuStore) return first
        return matches
            .filter { it.source != ManagedSource.RUSTORE && it.installationAvailable }
            .minByOrNull { fallbackPriority(it.source) }
            ?: first
    }

    private fun fallbackPriority(source: ManagedSource): Int = when (source) {
        ManagedSource.WY_STORE -> 0
        ManagedSource.FDROID -> 1
        ManagedSource.GITHUB -> 2
        ManagedSource.RUSTORE -> 3
    }
}
