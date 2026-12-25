package dev.wystore.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AppSourceIdentityTest {

    private fun app(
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

    @Test
    fun prefersWyStoreOverCached404RuStoreAndKeepsAvailableSourcesAccurate() {
        val rustoreWish = app("com.contextlogic.wish", name = "Wish", source = ManagedSource.RUSTORE)
        val libraryWish = app("com.contextlogic.wish", name = "Wish", source = ManagedSource.WY_STORE)
        val fdroidWish = app("com.contextlogic.wish", name = "Wish", source = ManagedSource.FDROID)

        val merged = AppSourceIdentity.merge(
            apps = listOf(rustoreWish, fdroidWish, libraryWish),
            ruStoreUnavailablePackages = setOf("com.contextlogic.wish")
        )

        assertEquals(1, merged.size)
        assertEquals(ManagedSource.WY_STORE, merged.single().source)
        assertEquals(
            setOf(ManagedSource.WY_STORE, ManagedSource.FDROID),
            merged.single().availableSources
        )
    }

    @Test
    fun prefersWyStoreWhenRuStoreHasNoInstallableVersion() {
        val rustoreUnavailable = app(
            "com.contextlogic.wish",
            name = "Wish",
            source = ManagedSource.RUSTORE,
            installationAvailable = false
        )
        val libraryWish = app("com.contextlogic.wish", name = "Wish", source = ManagedSource.WY_STORE)

        val merged = AppSourceIdentity.merge(listOf(rustoreUnavailable, libraryWish))

        assertEquals(1, merged.size)
        assertEquals(ManagedSource.WY_STORE, merged.single().source)
        assertEquals(
            setOf(ManagedSource.RUSTORE, ManagedSource.WY_STORE),
            merged.single().availableSources
        )
    }

    @Test
    fun keepsRuStorePrimaryWhenAvailableAndNotCachedNotFound() {
        val rustoreApp = app("org.telegram.messenger", name = "Telegram", source = ManagedSource.RUSTORE)
        val libraryApp = app("org.telegram.messenger", name = "Telegram", source = ManagedSource.WY_STORE)

        val merged = AppSourceIdentity.merge(listOf(rustoreApp, libraryApp))

        assertEquals(1, merged.size)
        assertEquals(ManagedSource.RUSTORE, merged.single().source)
        assertEquals(
            setOf(ManagedSource.RUSTORE, ManagedSource.WY_STORE),
            merged.single().availableSources
        )
    }

    @Test
    fun keepsSoleRuStoreEntryIntactEvenWhenCachedNotFound() {
        val rustoreOnly = app("com.only.rustore", name = "Only RuStore", source = ManagedSource.RUSTORE)

        val merged = AppSourceIdentity.merge(
            apps = listOf(rustoreOnly),
            ruStoreUnavailablePackages = setOf("com.only.rustore")
        )

        assertEquals(1, merged.size)
        assertEquals(ManagedSource.RUSTORE, merged.single().source)
        assertEquals(setOf(ManagedSource.RUSTORE), merged.single().availableSources)
    }
}
