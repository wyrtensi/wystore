package dev.wystore.data

import dev.wystore.data.library.LibraryCard
import dev.wystore.data.library.LibrarySearchText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class QuickInstallSourcePolicyTest {

    private fun storeApp(
        pkg: String,
        name: String = pkg,
        source: ManagedSource = ManagedSource.RUSTORE,
        installationAvailable: Boolean = true
    ) = StoreApp(
        appId = null,
        packageName = pkg,
        name = name,
        publisher = "dev",
        categories = emptyList(),
        shortDescription = "",
        fullDescription = "",
        iconUrl = null,
        screenshots = emptyList(),
        rating = null,
        ratingCount = null,
        downloadsText = null,
        versionName = "1.0",
        versionCode = 1L,
        updatedAt = null,
        sizeBytes = 0L,
        minAndroidVersion = null,
        signatureHint = null,
        sourceVersionId = null,
        source = source,
        installationAvailable = installationAvailable
    )

    private fun libraryCard(
        pkg: String,
        title: String = "Wish",
        locales: Map<String, LibrarySearchText> = emptyMap(),
        foreign: Boolean = true
    ) = LibraryCard(
        packageName = pkg,
        title = title,
        developer = "ContextLogic",
        iconUrl = null,
        foreignCategory = foreign,
        locales = locales
    )

    @Test
    fun explicitSourceFromClickedCardIsPreservedEvenWhenRuStoreSearchAlsoHasPackage() {
        val chosen = QuickInstallSourcePolicy.resolveInitialSource(
            packageName = "com.contextlogic.wish",
            explicitSource = ManagedSource.WY_STORE,
            selectedSource = null,
            managedSource = null,
            searchSources = SearchSources.ALL,
            inRuStoreSearch = true,
            libraryEnabled = true,
            inLibrary = true,
            fdroidEnabled = true,
            inFDroid = false
        )
        assertEquals(ManagedSource.WY_STORE, chosen)

        val fdroidChosen = QuickInstallSourcePolicy.resolveInitialSource(
            packageName = "org.example.foss",
            explicitSource = ManagedSource.FDROID,
            selectedSource = null,
            managedSource = null,
            searchSources = SearchSources.ALL,
            inRuStoreSearch = true,
            libraryEnabled = true,
            inLibrary = false,
            fdroidEnabled = true,
            inFDroid = true
        )
        assertEquals(ManagedSource.FDROID, fdroidChosen)
    }

    @Test
    fun explicitRuStoreCardFallsBackToWyStoreOrFDroidWhenRuStoreIsCachedUnavailable() {
        val wyFallback = QuickInstallSourcePolicy.resolveInitialSource(
            packageName = "com.contextlogic.wish",
            explicitSource = ManagedSource.RUSTORE,
            selectedSource = null,
            managedSource = null,
            searchSources = SearchSources.ALL,
            inRuStoreSearch = true,
            libraryEnabled = true,
            inLibrary = true,
            fdroidEnabled = true,
            inFDroid = true,
            ruStoreUnavailable = true
        )
        assertEquals(ManagedSource.WY_STORE, wyFallback)

        val fdroidFallback = QuickInstallSourcePolicy.resolveInitialSource(
            packageName = "org.example.foss",
            explicitSource = ManagedSource.RUSTORE,
            selectedSource = null,
            managedSource = null,
            searchSources = SearchSources.ALL,
            inRuStoreSearch = true,
            libraryEnabled = true,
            inLibrary = false,
            fdroidEnabled = true,
            inFDroid = true,
            ruStoreUnavailable = true
        )
        assertEquals(ManagedSource.FDROID, fdroidFallback)

        val noFallback = QuickInstallSourcePolicy.resolveInitialSource(
            packageName = "com.only.rustore",
            explicitSource = ManagedSource.RUSTORE,
            selectedSource = null,
            managedSource = null,
            searchSources = SearchSources.ALL,
            inRuStoreSearch = true,
            libraryEnabled = true,
            inLibrary = false,
            fdroidEnabled = false,
            inFDroid = true,
            ruStoreUnavailable = true
        )
        assertEquals(ManagedSource.RUSTORE, noFallback)
    }

    @Test
    fun wyForeignCategoryBrowseWithEmptyQueryResolvesToWyStoreEvenByBarePackageName() {
        // When browsing wy-foreign inside Search with an empty query, state.search is null
        // and librarySearchResults() is empty, yet state.libraryCards contains Wish.
        val resolved = QuickInstallSourcePolicy.resolveInitialSource(
            packageName = "com.contextlogic.wish",
            explicitSource = null,
            selectedSource = null,
            managedSource = null,
            searchSources = SearchSources.ALL,
            inRuStoreSearch = false,
            libraryEnabled = true,
            inLibrary = true,
            fdroidEnabled = false,
            inFDroid = false
        )
        assertEquals(ManagedSource.WY_STORE, resolved)
    }

    @Test
    fun barePackageQuickInstallPrefersWyStoreWhenRuStoreHitIsKnown404() {
        val resolved = QuickInstallSourcePolicy.resolveInitialSource(
            packageName = "com.contextlogic.wish",
            explicitSource = null,
            selectedSource = null,
            managedSource = null,
            searchSources = SearchSources.ALL,
            inRuStoreSearch = true,
            libraryEnabled = true,
            inLibrary = true,
            fdroidEnabled = false,
            inFDroid = false,
            ruStoreUnavailable = true
        )
        assertEquals(ManagedSource.WY_STORE, resolved)
    }

    @Test
    fun barePackageQuickInstallRespectsDisabledLibraryAndFDroidSettings() {
        val libraryDisabled = QuickInstallSourcePolicy.resolveInitialSource(
            packageName = "com.contextlogic.wish",
            explicitSource = null,
            selectedSource = null,
            managedSource = null,
            searchSources = SearchSources.ALL,
            inRuStoreSearch = false,
            libraryEnabled = false,
            inLibrary = true,
            fdroidEnabled = false,
            inFDroid = true,
            ruStoreUnavailable = true
        )
        assertEquals(ManagedSource.RUSTORE, libraryDisabled)
    }

    @Test
    fun barePackageQuickInstallHonorsManagedSource() {
        val managedWy = QuickInstallSourcePolicy.resolveInitialSource(
            packageName = "com.contextlogic.wish",
            explicitSource = null,
            selectedSource = null,
            managedSource = ManagedSource.WY_STORE,
            searchSources = SearchSources.RUSTORE,
            inRuStoreSearch = true,
            libraryEnabled = true,
            inLibrary = true,
            fdroidEnabled = false,
            inFDroid = false
        )
        assertEquals(ManagedSource.WY_STORE, managedWy)
    }

    @Test
    fun ruStore404AndAndroidAppVerFailuresTriggerFallbackToWyStoreOrFDroid() {
        val http404 = SourceFormatException(SourceError.RUSTORE_NOT_FOUND, "RuStore HTTP 404")
        val missingVer = IllegalStateException("Couldn't find required data, error: android_app_ver")
        val noDownload = SourceFormatException(SourceError.RUSTORE_NO_DOWNLOAD_LINK, "v5 returned no downloads")
        val formatChanged = SourceFormatException(SourceError.FORMAT_CHANGED, "Missing RuStore application identity")
        val networkIo = IOException("Connection timed out")
        val githubNotFound = SourceFormatException(SourceError.GITHUB_REPOSITORY_NOT_FOUND, "404")

        assertTrue(QuickInstallSourcePolicy.isRuStoreNotFound(http404))
        assertTrue(QuickInstallSourcePolicy.isRuStoreNotFound(missingVer))
        assertFalse(QuickInstallSourcePolicy.isRuStoreNotFound(noDownload))
        assertFalse(QuickInstallSourcePolicy.isRuStoreNotFound(networkIo))
        assertFalse(QuickInstallSourcePolicy.isRuStoreNotFound(githubNotFound))

        assertEquals(
            ManagedSource.WY_STORE,
            QuickInstallSourcePolicy.fallbackAfterRuStoreFailure(
                error = http404,
                libraryEnabled = true,
                inLibrary = true,
                fdroidEnabled = true,
                inFDroid = true
            )
        )
        assertEquals(
            ManagedSource.WY_STORE,
            QuickInstallSourcePolicy.fallbackAfterRuStoreFailure(
                error = missingVer,
                libraryEnabled = true,
                inLibrary = true,
                fdroidEnabled = false,
                inFDroid = false
            )
        )
        assertEquals(
            ManagedSource.FDROID,
            QuickInstallSourcePolicy.fallbackAfterRuStoreFailure(
                error = http404,
                libraryEnabled = true,
                inLibrary = false,
                fdroidEnabled = true,
                inFDroid = true
            )
        )
        assertEquals(
            ManagedSource.FDROID,
            QuickInstallSourcePolicy.fallbackAfterRuStoreFailure(
                error = noDownload,
                libraryEnabled = false,
                inLibrary = true,
                fdroidEnabled = true,
                inFDroid = true
            )
        )
        assertEquals(
            ManagedSource.WY_STORE,
            QuickInstallSourcePolicy.fallbackAfterRuStoreFailure(
                error = formatChanged,
                libraryEnabled = true,
                inLibrary = true,
                fdroidEnabled = false,
                inFDroid = false
            )
        )
        assertNull(
            QuickInstallSourcePolicy.fallbackAfterRuStoreFailure(
                error = networkIo,
                libraryEnabled = true,
                inLibrary = true,
                fdroidEnabled = true,
                inFDroid = true
            )
        )
        assertNull(
            QuickInstallSourcePolicy.fallbackAfterRuStoreFailure(
                error = githubNotFound,
                libraryEnabled = true,
                inLibrary = true,
                fdroidEnabled = true,
                inFDroid = true
            )
        )
        assertNull(
            QuickInstallSourcePolicy.fallbackAfterRuStoreFailure(
                error = http404,
                libraryEnabled = true,
                inLibrary = false,
                fdroidEnabled = true,
                inFDroid = false
            )
        )
    }

    @Test
    fun resolveLabelFindsLocalizedLibraryCardNameAndFDroidPicksInsteadOfRawPackageName() {
        val wishCard = libraryCard(
            pkg = "com.contextlogic.wish",
            title = "Wish Raw",
            locales = mapOf(
                "en_US" to LibrarySearchText(title = "Wish", shortDescription = "Shopping"),
                "ru_RU" to LibrarySearchText(title = "<b>Wish — покупки</b>", shortDescription = "Магазин")
            )
        )

        assertEquals(
            "Wish — покупки",
            QuickInstallSourcePolicy.resolveLabel(
                packageName = "com.contextlogic.wish",
                locale = "ru_RU",
                libraryCards = listOf(wishCard),
                queueLabel = "com.contextlogic.wish"
            )
        )
        assertEquals(
            "Wish",
            QuickInstallSourcePolicy.resolveLabel(
                packageName = "com.contextlogic.wish",
                locale = "en_US",
                libraryCards = listOf(wishCard)
            )
        )
        assertEquals(
            "Clicked Wish",
            QuickInstallSourcePolicy.resolveLabel(
                packageName = "com.contextlogic.wish",
                locale = "ru_RU",
                preferredLabel = "Clicked Wish",
                libraryCards = listOf(wishCard)
            )
        )
        assertEquals(
            "Organic Maps",
            QuickInstallSourcePolicy.resolveLabel(
                packageName = "app.organicmaps",
                locale = "en_US",
                fdroidPicks = listOf(storeApp("app.organicmaps", name = "Organic Maps", source = ManagedSource.FDROID))
            )
        )
        // Raw package name as preferredLabel is skipped in favor of a real catalog title.
        assertEquals(
            "Wish",
            QuickInstallSourcePolicy.resolveLabel(
                packageName = "com.contextlogic.wish",
                locale = "en_US",
                preferredLabel = "com.contextlogic.wish",
                libraryCards = listOf(wishCard)
            )
        )
        assertEquals(
            "com.unknown.pkg",
            QuickInstallSourcePolicy.resolveLabel(
                packageName = "com.unknown.pkg",
                locale = "en_US"
            )
        )
    }
}
