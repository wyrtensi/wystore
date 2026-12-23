package dev.wystore.data.fdroid

import dev.wystore.data.SourceFormatException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class FDroidIndexParserTest {

    private val shaA = "a".repeat(64)
    private val shaB = "b".repeat(64)
    private val shaC = "c".repeat(64)
    private val signer1 = "1".repeat(64)

    private val realisticIndexV2 = """
        {
          "repo": {
            "name": { "en-US": "F-Droid", "ru-RU": "F-Droid Официальный" },
            "description": { "en-US": "Free and Open Source Android software" },
            "address": "https://f-droid.org/repo",
            "timestamp": 1730000000000,
            "mirrors": [{"url": "https://mirror.example/repo"}]
          },
          "packages": {
            "org.example.reader": {
              "metadata": {
                "added": 1600000000000,
                "lastUpdated": 1730000000000,
                "categories": ["Reading", "Internet"],
                "license": "GPL-3.0-only",
                "authorName": "Example Dev",
                "webSite": "https://example.org",
                "sourceCode": "https://github.com/example/reader",
                "issueTracker": "https://github.com/example/reader/issues",
                "name": { "en-US": "Example Reader", "ru-RU": "Пример Читалки" },
                "summary": { "en-US": "Offline book reader", "ru": "Офлайн-читалка книг" },
                "description": { "en-US": "Full English description" },
                "icon": {
                  "en-US": { "name": "/org.example.reader/en-US/icon_123.png", "sha256": "$shaA", "size": 4096 },
                  "ru-RU": { "name": "/org.example.reader/ru-RU/icon_ru.png", "sha256": "$shaB", "size": 4096 }
                },
                "screenshots": { "phone": { "en-US": [{"name": "/ignored.png"}] } }
              },
              "versions": {
                "$shaA": {
                  "added": 1720000000000,
                  "file": { "name": "/org.example.reader_200.apk", "sha256": "$shaA", "size": 12000000 },
                  "manifest": {
                    "versionName": "2.0.0",
                    "versionCode": 200,
                    "usesSdk": { "minSdkVersion": 26, "targetSdkVersion": 34 },
                    "maxSdkVersion": 36,
                    "nativecode": ["arm64-v8a"],
                    "signer": { "sha256": ["$signer1"] }
                  },
                  "antiFeatures": {
                    "NonFreeNet": { "en-US": "Connects to non-free services" }
                  },
                  "whatsNew": { "en-US": "Added dark theme", "ru-RU": "Добавлена тёмная тема" }
                },
                "$shaB": {
                  "added": 1710000000000,
                  "file": { "name": "/org.example.reader_190.apk", "sha256": "$shaB", "size": 10000000 },
                  "manifest": {
                    "versionName": "1.9.0",
                    "versionCode": 190,
                    "usesSdk": { "minSdkVersion": 21, "targetSdkVersion": 33 },
                    "nativecode": ["armeabi-v7a"]
                  }
                },
                "bad-version-no-sha": {
                  "added": 1730000000000,
                  "file": { "name": "/broken.apk", "sha256": "not-hex", "size": 100 },
                  "manifest": { "versionName": "9.9.9", "versionCode": 999 }
                }
              }
            },
            "org.example.minimal": {
              "metadata": {
                "name": { "de-DE": "Nur Deutsch" },
                "categories": ["System"]
              },
              "versions": {
                "$shaC": {
                  "file": { "name": "/org.example.minimal_10.apk", "sha256": "$shaC", "size": 500000 },
                  "manifest": {
                    "versionCode": 10,
                    "usesSdk": { "minSdkVersion": 24 }
                  },
                  "antiFeatures": ["Tracking"]
                }
              }
            },
            "not a valid package": {
              "metadata": { "name": { "en-US": "Broken" } }
            },
            "org.example.malformed": "not-an-object"
          }
        }
    """.trimIndent()

    @Test
    fun parsesMetadataLocalizedStringsVersionsAndSkipsMalformedEntries() {
        val index = FDroidIndexParser.parse(
            json = realisticIndexV2,
            repoId = FDroidRepositories.OFFICIAL_ID,
            repoName = "F-Droid",
            repoBaseUrl = FDroidRepositories.OFFICIAL_URL
        )

        assertEquals("F-Droid Официальный", index.repo.name.resolve("ru_RU"))
        assertEquals("F-Droid", index.repo.name.resolve("fr-FR"))
        assertEquals(1730000000000L, index.repo.timestamp)
        assertEquals(setOf("org.example.reader", "org.example.minimal"), index.packages.keys)

        val reader = index.packages.getValue("org.example.reader")
        assertEquals("Пример Читалки", reader.localizedName("ru_RU"))
        assertEquals("Example Reader", reader.localizedName("es-ES"))
        assertEquals("Офлайн-читалка книг", reader.localizedSummary("ru-RU"))
        assertEquals("Full English description", reader.localizedDescription("ru-RU"))
        assertEquals("Example Dev", reader.authorName)
        assertEquals("GPL-3.0-only", reader.license)
        assertEquals("https://example.org", reader.webSite)
        assertEquals("https://github.com/example/reader", reader.sourceCode)
        assertEquals(listOf("Reading", "Internet"), reader.categories)
        assertEquals(
            "https://f-droid.org/repo/org.example.reader/ru-RU/icon_ru.png",
            reader.iconUrl("ru-RU")
        )
        assertEquals(
            "https://f-droid.org/repo/org.example.reader/en-US/icon_123.png",
            reader.iconUrl("ja-JP")
        )

        // Malformed third version was skipped; valid two remain sorted newest first.
        assertEquals(listOf(200L, 190L), reader.versions.map { it.versionCode })
        val v200 = reader.versions.first()
        assertEquals("2.0.0", v200.versionName)
        assertEquals(26, v200.minSdk)
        assertEquals(34, v200.targetSdk)
        assertEquals(36, v200.maxSdk)
        assertEquals(listOf("arm64-v8a"), v200.nativeCode)
        assertEquals(setOf(signer1), v200.signerSha256)
        assertEquals(setOf("NonFreeNet"), v200.antiFeatures)
        assertEquals("Добавлена тёмная тема", v200.whatsNew.resolve("ru"))

        // Minimal package with missing optional fields and non-English only localization.
        val minimal = index.packages.getValue("org.example.minimal")
        assertEquals("Nur Deutsch", minimal.localizedName("ru-RU"))
        assertNull(minimal.authorName)
        assertNull(minimal.iconUrl("en-US"))
        assertEquals("10", minimal.versions.single().versionName)
        assertEquals(setOf("Tracking"), minimal.versions.single().antiFeatures)
    }

    @Test
    fun transparentlyDecompressesGzippedIndexStream() {
        val compressed = ByteArrayOutputStream().use { baos ->
            GZIPOutputStream(baos).use { gz ->
                gz.write(realisticIndexV2.toByteArray(Charsets.UTF_8))
            }
            baos.toByteArray()
        }
        val index = FDroidIndexParser.parseStream(
            input = ByteArrayInputStream(compressed),
            repoId = FDroidRepositories.OFFICIAL_ID,
            repoName = "F-Droid",
            repoBaseUrl = FDroidRepositories.OFFICIAL_URL
        )
        assertNotNull(index.packages["org.example.reader"])
        assertEquals(2, index.packages.size)
    }

    @Test
    fun malformedTopLevelJsonThrowsSourceFormatException() {
        assertThrows(SourceFormatException::class.java) {
            FDroidIndexParser.parse("[]", "id", "name", "https://example.org/repo")
        }
        assertThrows(SourceFormatException::class.java) {
            FDroidIndexParser.parse("{broken", "id", "name", "https://example.org/repo")
        }
        val empty = FDroidIndexParser.parse("{}", "id", "name", "https://example.org/repo")
        assertTrue(empty.packages.isEmpty())
    }
}
