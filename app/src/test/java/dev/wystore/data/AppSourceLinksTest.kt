package dev.wystore.data

import dev.wystore.data.fdroid.FDroidPackage
import dev.wystore.data.fdroid.FDroidRepositories
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class AppSourceLinksTest {
    @Test fun `library links to its own stable application release while RuStore keeps its listing`() {
        assertEquals(
            "https://github.com/wyrtensi/wystore-library/releases/tag/org.example.app-library",
            AppSourceLinks.page(ManagedSource.WY_STORE, "org.example.app")
        )
        assertEquals(
            "https://www.rustore.ru/catalog/app/org.example.app",
            AppSourceLinks.page(ManagedSource.RUSTORE, "org.example.app")
        )
        assertEquals(
            "https://f-droid.org/packages/org.example.app/",
            AppSourceLinks.page(ManagedSource.FDROID, "org.example.app")
        )
    }

    @Test fun `shareUrl preserves RuStore and Wy Store Library links even with upstreamUrl`() {
        val rustoreApp = sampleStoreApp(
            packageName = "ru.example.app",
            source = ManagedSource.RUSTORE,
            upstreamUrl = "https://example.ru/app"
        )
        val libraryApp = sampleStoreApp(
            packageName = "org.example.lib",
            source = ManagedSource.WY_STORE,
            upstreamUrl = "https://example.org/upstream"
        )

        assertEquals("https://www.rustore.ru/catalog/app/ru.example.app", AppSourceLinks.shareUrl(rustoreApp))
        assertEquals(
            "https://github.com/wyrtensi/wystore-library/releases/tag/org.example.lib-library",
            AppSourceLinks.shareUrl(libraryApp)
        )
    }

    @Test fun `official F-Droid package shares f-droid org listing`() {
        val pkg = FDroidPackage(
            packageName = "org.mozilla.fennec_fdroid",
            repoId = FDroidRepositories.OFFICIAL_ID,
            repoName = "F-Droid",
            repoBaseUrl = FDroidRepositories.OFFICIAL_URL,
            webSite = "https://www.mozilla.org"
        )
        val app = pkg.toStoreApp(ManagedSource.FDROID)

        assertEquals("https://f-droid.org/packages/org.mozilla.fennec_fdroid/", app.sourcePageUrl)
        assertEquals("https://f-droid.org/packages/org.mozilla.fennec_fdroid/", AppSourceLinks.shareUrl(app))
    }

    @Test fun `official F-Droid host matches even with custom repo id`() {
        val pkg = FDroidPackage(
            packageName = "org.fdroid.fdroid",
            repoId = "custom-official-mirror",
            repoBaseUrl = "https://f-droid.org/archive",
            repoName = "F-Droid Archive"
        )
        val app = pkg.toStoreApp(ManagedSource.FDROID)

        assertEquals("https://f-droid.org/packages/org.fdroid.fdroid/", app.sourcePageUrl)
        assertEquals("https://f-droid.org/packages/org.fdroid.fdroid/", AppSourceLinks.shareUrl(app))
    }

    @Test fun `IzzyOnDroid package shares apt izzysoft de apk listing`() {
        val byId = FDroidPackage(
            packageName = "com.example.izzy",
            repoId = FDroidRepositories.IZZYONDROID_ID,
            repoName = "IzzyOnDroid",
            repoBaseUrl = FDroidRepositories.IZZYONDROID_URL,
            webSite = "https://example.com/izzy"
        ).toStoreApp(ManagedSource.FDROID)

        val byHost = FDroidPackage(
            packageName = "com.example.izzy.custom",
            repoId = "custom-123456",
            repoName = "Izzy Custom",
            repoBaseUrl = "https://apt.izzysoft.de/fdroid/repo"
        ).toStoreApp(ManagedSource.FDROID)

        assertEquals("https://apt.izzysoft.de/fdroid/index/apk/com.example.izzy", byId.sourcePageUrl)
        assertEquals("https://apt.izzysoft.de/fdroid/index/apk/com.example.izzy", AppSourceLinks.shareUrl(byId))
        assertEquals("https://apt.izzysoft.de/fdroid/index/apk/com.example.izzy.custom", byHost.sourcePageUrl)
        assertEquals("https://apt.izzysoft.de/fdroid/index/apk/com.example.izzy.custom", AppSourceLinks.shareUrl(byHost))
    }

    @Test fun `custom F-Droid repo prefers HTTPS webSite then sourceCode`() {
        val withWebsite = FDroidPackage(
            packageName = "org.example.custom",
            repoId = "custom-abcdef",
            repoName = "Custom Repo",
            repoBaseUrl = "https://repo.example.org/fdroid/repo",
            webSite = "https://example.org/app",
            sourceCode = "https://codeberg.org/example/app"
        ).toStoreApp(ManagedSource.FDROID)

        val withSourceCodeOnly = FDroidPackage(
            packageName = "org.example.custom2",
            repoId = "custom-abcdef",
            repoName = "Custom Repo",
            repoBaseUrl = "https://repo.example.org/fdroid/repo",
            webSite = "http://insecure.example.org/app",
            sourceCode = "https://codeberg.org/example/app"
        ).toStoreApp(ManagedSource.FDROID)

        assertEquals("https://example.org/app", withWebsite.sourcePageUrl)
        assertEquals("https://example.org/app", AppSourceLinks.shareUrl(withWebsite))
        assertEquals("https://codeberg.org/example/app", withSourceCodeOnly.sourcePageUrl)
        assertEquals("https://codeberg.org/example/app", AppSourceLinks.shareUrl(withSourceCodeOnly))
    }

    @Test fun `custom F-Droid repo without webSite or sourceCode falls back to cleaned HTTPS repo URL`() {
        val nestedRepo = FDroidPackage(
            packageName = "org.example.nested",
            repoId = "custom-1",
            repoName = "Custom Nested",
            repoBaseUrl = "https://repo.example.org/fdroid/repo/"
        ).toStoreApp(ManagedSource.FDROID)

        val rootRepo = FDroidPackage(
            packageName = "org.example.root",
            repoId = "custom-2",
            repoName = "Custom Root",
            repoBaseUrl = "https://repo.example.org/repo"
        ).toStoreApp(ManagedSource.FDROID)

        val customPathRepo = FDroidPackage(
            packageName = "org.example.path",
            repoId = "custom-3",
            repoName = "Custom Path",
            repoBaseUrl = "https://releases.example.org/apps"
        ).toStoreApp(ManagedSource.FDROID)

        assertEquals("https://repo.example.org/fdroid", nestedRepo.sourcePageUrl)
        assertEquals("https://repo.example.org/fdroid", AppSourceLinks.shareUrl(nestedRepo))
        assertEquals("https://repo.example.org", rootRepo.sourcePageUrl)
        assertEquals("https://repo.example.org", AppSourceLinks.shareUrl(rootRepo))
        assertEquals("https://releases.example.org/apps", customPathRepo.sourcePageUrl)
        assertEquals("https://releases.example.org/apps", AppSourceLinks.shareUrl(customPathRepo))
        assertFalse(AppSourceLinks.shareUrl(nestedRepo).contains("f-droid.org"))
        assertFalse(AppSourceLinks.shareUrl(rootRepo).contains("f-droid.org"))
        assertFalse(AppSourceLinks.shareUrl(customPathRepo).contains("f-droid.org"))
    }

    @Test fun `custom F-Droid repo rejects unsafe non-HTTPS URLs and never emits f-droid org`() {
        val insecurePkg = FDroidPackage(
            packageName = "org.example.insecure",
            repoId = "custom-insecure",
            repoName = "Insecure",
            repoBaseUrl = "http://repo.example.org/fdroid/repo",
            webSite = "http://example.org",
            sourceCode = "javascript:alert(1)"
        ).toStoreApp(ManagedSource.FDROID)

        assertNull(insecurePkg.sourcePageUrl)
    }

    @Test fun `shareUrl falls back to HTTPS upstreamUrl for F-Droid apps without sourcePageUrl`() {
        val withUpstream = sampleStoreApp(
            packageName = "org.example.fdroid",
            source = ManagedSource.FDROID,
            upstreamUrl = "https://github.com/example/app",
            sourcePageUrl = null
        )
        val withInsecureSourcePage = sampleStoreApp(
            packageName = "org.example.fdroid",
            source = ManagedSource.FDROID,
            upstreamUrl = "https://github.com/example/app",
            sourcePageUrl = "http://insecure.example.org"
        )
        val withoutAnyHttps = sampleStoreApp(
            packageName = "org.example.fdroid",
            source = ManagedSource.FDROID,
            upstreamUrl = "http://insecure.example.org",
            sourcePageUrl = null
        )

        assertEquals("https://github.com/example/app", AppSourceLinks.shareUrl(withUpstream))
        assertEquals("https://github.com/example/app", AppSourceLinks.shareUrl(withInsecureSourcePage))
        assertEquals("https://f-droid.org/packages/org.example.fdroid/", AppSourceLinks.shareUrl(withoutAnyHttps))
    }

    private fun sampleStoreApp(
        packageName: String,
        source: ManagedSource,
        upstreamUrl: String? = null,
        sourcePageUrl: String? = null
    ): StoreApp = StoreApp(
        appId = null,
        packageName = packageName,
        name = "Sample",
        publisher = "Publisher",
        categories = emptyList(),
        shortDescription = "",
        fullDescription = "",
        iconUrl = null,
        screenshots = emptyList(),
        rating = null,
        ratingCount = null,
        downloadsText = null,
        versionName = "1.0.0",
        versionCode = 1L,
        updatedAt = null,
        sizeBytes = 0L,
        minAndroidVersion = null,
        signatureHint = null,
        sourceVersionId = null,
        source = source,
        upstreamUrl = upstreamUrl,
        sourcePageUrl = sourcePageUrl
    )
}
