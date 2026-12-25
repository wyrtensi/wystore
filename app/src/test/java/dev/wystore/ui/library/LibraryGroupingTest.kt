package dev.wystore.ui.library

import dev.wystore.data.InstallSource
import dev.wystore.data.InstalledApp
import dev.wystore.data.ManagedApp
import dev.wystore.data.ManagedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class LibraryGroupingTest {

    private fun app(
        name: String,
        source: InstallSource = InstallSource.OTHER,
        installer: String? = null,
        preinstalled: Boolean = false,
        updateOwner: String? = null
    ) = InstalledApp(
        packageName = name,
        label = name,
        versionName = "1",
        versionCode = 1,
        lastUpdateTime = 0,
        source = source,
        signingDigests = emptySet(),
        installerPackageName = installer,
        preinstalled = preinstalled,
        updateOwnerPackageName = updateOwner
    )

    private val apps = listOf(app("a"), app("b"), app("c"), app("d"))
    private val adopted = setOf("b", "d")

    private fun List<LibraryGrouping.Group>.shape() = map { it.key to it.apps.map { app -> app.packageName } }

    @Test
    fun `under All the apps not accepted yet are a group of their own, in the same order`() {
        assertEquals(
            listOf(LibraryGrouping.ADOPTED to listOf("b", "d"), LibraryGrouping.NOT_ADOPTED to listOf("a", "c")),
            LibraryGrouping.groups(apps, adopted, LibrarySort.ALL, selecting = false).shape()
        )
        assertEquals(
            listOf(LibraryGrouping.ADOPTED to listOf("b", "d"), LibraryGrouping.NOT_ADOPTED to listOf("a", "c")),
            LibraryGrouping.groups(
                apps,
                adopted,
                LibraryAdoptionFilter.ALL,
                LibraryAutoFilter.ALL,
                selecting = false
            ).shape()
        )
    }

    @Test
    fun `an empty group is not shown`() {
        assertEquals(
            listOf(LibraryGrouping.ADOPTED to listOf("b", "d")),
            LibraryGrouping.groups(apps.filter { it.packageName in adopted }, adopted, LibrarySort.ALL, false).shape()
        )
    }

    @Test
    fun `the Not accepted filter and choosing several show only what can be accepted`() {
        val expected = listOf(LibraryGrouping.NOT_ADOPTED to listOf("a", "c"))
        assertEquals(expected, LibraryGrouping.groups(apps, adopted, LibrarySort.NOT_ADOPTED, false).shape())
        assertEquals(expected, LibraryGrouping.groups(apps, adopted, LibrarySort.GITHUB, selecting = true).shape())
        assertEquals(
            expected,
            LibraryGrouping.groups(apps, adopted, LibraryAdoptionFilter.NOT_ACCEPTED, LibraryAutoFilter.ALL, false)
                .shape()
        )
        assertEquals(
            expected,
            LibraryGrouping.groups(apps, adopted, LibraryAdoptionFilter.ACCEPTED, LibraryAutoFilter.ON, selecting = true)
                .shape()
        )
    }

    @Test
    fun `accepted and auto filters stay one untitled list`() {
        val legacyGroups = LibraryGrouping.groups(apps, adopted, LibrarySort.AUTO_ON, false)
        assertEquals(1, legacyGroups.size)
        assertEquals(false, legacyGroups.single().titled)

        val acceptedGroups = LibraryGrouping.groups(
            apps.filter { it.packageName in adopted },
            adopted,
            LibraryAdoptionFilter.ACCEPTED,
            LibraryAutoFilter.ALL,
            false
        )
        assertEquals(1, acceptedGroups.size)
        assertFalse(acceptedGroups.single().titled)

        val autoOffGroups = LibraryGrouping.groups(
            apps.filter { it.packageName in adopted },
            adopted,
            LibraryAdoptionFilter.ALL,
            LibraryAutoFilter.OFF,
            false
        )
        assertEquals(1, autoOffGroups.size)
        assertFalse(autoOffGroups.single().titled)
    }

    @Test
    fun sourceFiltersMatchFDroidWyStoreAndOtherAccurately() {
        val fdroidApp = app("org.fdroid.app")
        val fdroidManaged = ManagedApp("org.fdroid.app", "F", emptySet(), source = ManagedSource.FDROID)
        val wyApp = app("org.wy.app", InstallSource.WY_STORE)
        val playApp = app("com.google.app", InstallSource.GOOGLE_PLAY)

        assertTrue(LibraryGrouping.matchesFilter(fdroidApp, fdroidManaged, LibrarySort.FDROID))
        assertFalse(LibraryGrouping.matchesFilter(fdroidApp, fdroidManaged, LibrarySort.RUSTORE))
        assertTrue(LibraryGrouping.matchesFilter(wyApp, null, LibrarySort.WY_STORE))
        assertFalse(LibraryGrouping.matchesFilter(wyApp, null, LibrarySort.OTHER))
        assertTrue(LibraryGrouping.matchesFilter(playApp, null, LibrarySort.OTHER))
    }

    @Test
    fun `installerOf resolves managed sources, major stores, vendor stores, unknown stores, manual, and preinstalled`() {
        assertEquals(
            LibraryInstallerFilter.GitHub,
            LibraryGrouping.installerOf(
                app("gh", installer = "app.wystore"),
                ManagedApp("gh", "GH", emptySet(), source = ManagedSource.GITHUB)
            )
        )
        assertEquals(
            LibraryInstallerFilter.FDroid,
            LibraryGrouping.installerOf(
                app("fd", installer = "com.android.vending"),
                ManagedApp("fd", "FD", emptySet(), source = ManagedSource.FDROID)
            )
        )
        assertEquals(
            LibraryInstallerFilter.WyStore,
            LibraryGrouping.installerOf(
                app("wy1", installer = "app.wystore"),
                null
            )
        )
        assertEquals(
            LibraryInstallerFilter.WyStore,
            LibraryGrouping.installerOf(
                app("wy2", source = InstallSource.WY_STORE, installer = "app.wystore.debug"),
                null
            )
        )
        assertEquals(
            LibraryInstallerFilter.WyStore,
            LibraryGrouping.installerOf(
                app("wy3"),
                ManagedApp("wy3", "WY", emptySet(), source = ManagedSource.WY_STORE)
            )
        )
        assertEquals(
            LibraryInstallerFilter.RuStore,
            LibraryGrouping.installerOf(app("ru1", installer = "ru.vk.store"), null)
        )
        assertEquals(
            LibraryInstallerFilter.RuStore,
            LibraryGrouping.installerOf(
                app("ru2", installer = "com.android.vending"),
                ManagedApp("ru2", "RU", emptySet(), source = ManagedSource.RUSTORE)
            )
        )
        assertEquals(
            LibraryInstallerFilter.GooglePlay,
            LibraryGrouping.installerOf(app("gp1", installer = "com.android.vending"), null)
        )
        assertEquals(
            LibraryInstallerFilter.GooglePlay,
            LibraryGrouping.installerOf(app("gp2", source = InstallSource.GOOGLE_PLAY), null)
        )
        assertEquals(
            LibraryInstallerFilter.FDroid,
            LibraryGrouping.installerOf(app("fdb", installer = "org.fdroid.basic"), null)
        )
        assertEquals(
            LibraryInstallerFilter.Store("Galaxy Store"),
            LibraryGrouping.installerOf(app("sam", installer = "com.sec.android.app.samsungapps"), null)
        )
        assertEquals(
            LibraryInstallerFilter.Store("AppGallery"),
            LibraryGrouping.installerOf(app("hw", installer = "com.huawei.appmarket"), null)
        )
        assertEquals(
            LibraryInstallerFilter.Store("App Market"),
            LibraryGrouping.installerOf(app("op", installer = "com.oplus.market"), null)
        )
        assertEquals(
            LibraryInstallerFilter.Store("NashStore"),
            LibraryGrouping.installerOf(app("ns", installer = "ru.nashstore.app"), null)
        )
        assertEquals(
            LibraryInstallerFilter.Store("Custom Store"),
            LibraryGrouping.installerOf(
                app("custom", installer = "com.custom.market"),
                null,
                installerLabelResolver = { if (it == "com.custom.market") "Custom Store" else null }
            )
        )
        assertEquals(
            LibraryInstallerFilter.Store("com.unknown.store"),
            LibraryGrouping.installerOf(app("unk", installer = "com.unknown.store"), null)
        )
        assertEquals(
            LibraryInstallerFilter.Manual,
            LibraryGrouping.installerOf(app("man1", installer = "com.google.android.packageinstaller"), null)
        )
        assertEquals(
            LibraryInstallerFilter.Manual,
            LibraryGrouping.installerOf(app("man2", installer = "com.android.shell"), null)
        )
        assertEquals(
            LibraryInstallerFilter.Manual,
            LibraryGrouping.installerOf(app("man3", installer = null), null)
        )
        assertEquals(
            LibraryInstallerFilter.Preinstalled,
            LibraryGrouping.installerOf(app("sys1", installer = null, preinstalled = true), null)
        )
        assertEquals(
            LibraryInstallerFilter.Preinstalled,
            LibraryGrouping.installerOf(app("sys2", installer = "android"), null)
        )
        // Update owner supersedes installer and preinstalled status on Android 14+.
        assertEquals(
            LibraryInstallerFilter.RuStore,
            LibraryGrouping.installerOf(
                app("takeover", installer = "com.android.vending", preinstalled = true, updateOwner = "ru.vk.store"),
                null
            )
        )
    }

    @Test
    fun `availableInstallerFilters returns only present stores in priority order`() {
        val installed = listOf(
            app("p1", preinstalled = true),
            app("m1", installer = "com.android.packageinstaller"),
            app("v1", installer = "com.bbk.appstore"), // V-Appstore
            app("v2", installer = "com.huawei.appmarket"), // AppGallery
            app("v3", installer = "com.sec.android.app.samsungapps"), // Galaxy Store
            app("v4", installer = "com.huawei.appmarket"), // duplicate AppGallery
            app("fd1", installer = "org.fdroid.fdroid"),
            app("gh1", installer = "app.wystore"),
            app("gp1", installer = "com.android.vending"),
            app("ru1", installer = "ru.vk.store"),
            app("wy1", installer = "app.wystore")
        )
        val managed = mapOf(
            "gh1" to ManagedApp("gh1", "GH", emptySet(), source = ManagedSource.GITHUB)
        )

        val filters = LibraryGrouping.availableInstallerFilters(installed, managed)
        assertEquals(
            listOf(
                LibraryInstallerFilter.All,
                LibraryInstallerFilter.WyStore,
                LibraryInstallerFilter.RuStore,
                LibraryInstallerFilter.GooglePlay,
                LibraryInstallerFilter.GitHub,
                LibraryInstallerFilter.FDroid,
                LibraryInstallerFilter.Store("AppGallery"),
                LibraryInstallerFilter.Store("Galaxy Store"),
                LibraryInstallerFilter.Store("V-Appstore"),
                LibraryInstallerFilter.Manual,
                LibraryInstallerFilter.Preinstalled
            ),
            filters
        )
    }

    @Test
    fun `availableInstallerFilters omits absent stores and resolves fallback when selected store disappears`() {
        val installed = listOf(
            app("gp1", installer = "com.android.vending"),
            app("sam1", installer = "com.sec.android.app.samsungapps")
        )
        val availableBefore = LibraryGrouping.availableInstallerFilters(installed, emptyMap())
        assertEquals(
            listOf(
                LibraryInstallerFilter.All,
                LibraryInstallerFilter.GooglePlay,
                LibraryInstallerFilter.Store("Galaxy Store")
            ),
            availableBefore
        )

        val galaxy = LibraryInstallerFilter.Store("Galaxy Store")
        assertEquals(galaxy, LibraryGrouping.resolveActiveInstallerFilter(galaxy, availableBefore))

        // After uninstalling the only Galaxy Store app, selection falls back to All.
        val availableAfter = LibraryGrouping.availableInstallerFilters(listOf(installed.first()), emptyMap())
        assertEquals(
            listOf(LibraryInstallerFilter.All, LibraryInstallerFilter.GooglePlay),
            availableAfter
        )
        assertEquals(
            LibraryInstallerFilter.All,
            LibraryGrouping.resolveActiveInstallerFilter(galaxy, availableAfter)
        )
    }

    @Test
    fun `orthogonal installer, adoption, and auto filters combine with AND logic`() {
        val ruAcceptedAutoOn = app("ru.on", installer = "ru.vk.store")
        val ruAcceptedAutoOff = app("ru.off", installer = "ru.vk.store")
        val ruNotAccepted = app("ru.raw", installer = "ru.vk.store")
        val gpNotAccepted = app("gp.raw", installer = "com.android.vending")

        val managed = mapOf(
            "ru.on" to ManagedApp("ru.on", "On", emptySet(), autoUpdate = true, source = ManagedSource.RUSTORE),
            "ru.off" to ManagedApp("ru.off", "Off", emptySet(), autoUpdate = false, source = ManagedSource.RUSTORE)
        )

        assertTrue(
            LibraryGrouping.matchesFilter(
                ruAcceptedAutoOn,
                managed["ru.on"],
                installer = LibraryInstallerFilter.RuStore,
                adoption = LibraryAdoptionFilter.ACCEPTED,
                autoUpdate = LibraryAutoFilter.ON
            )
        )
        assertFalse(
            LibraryGrouping.matchesFilter(
                ruAcceptedAutoOff,
                managed["ru.off"],
                installer = LibraryInstallerFilter.RuStore,
                adoption = LibraryAdoptionFilter.ACCEPTED,
                autoUpdate = LibraryAutoFilter.ON
            )
        )
        assertTrue(
            LibraryGrouping.matchesFilter(
                ruAcceptedAutoOff,
                managed["ru.off"],
                installer = LibraryInstallerFilter.RuStore,
                adoption = LibraryAdoptionFilter.ALL,
                autoUpdate = LibraryAutoFilter.OFF
            )
        )
        assertTrue(
            LibraryGrouping.matchesFilter(
                ruNotAccepted,
                null,
                installer = LibraryInstallerFilter.RuStore,
                adoption = LibraryAdoptionFilter.NOT_ACCEPTED,
                autoUpdate = LibraryAutoFilter.ALL
            )
        )
        assertFalse(
            LibraryGrouping.matchesFilter(
                gpNotAccepted,
                null,
                installer = LibraryInstallerFilter.RuStore,
                adoption = LibraryAdoptionFilter.NOT_ACCEPTED,
                autoUpdate = LibraryAutoFilter.ALL
            )
        )
        assertFalse(
            LibraryGrouping.matchesFilter(
                ruNotAccepted,
                null,
                installer = LibraryInstallerFilter.All,
                adoption = LibraryAdoptionFilter.NOT_ACCEPTED,
                autoUpdate = LibraryAutoFilter.ON
            )
        )
    }

    @Test
    fun `LibraryInstallerFilter serializes and restores every variant cleanly`() {
        val variants = listOf(
            LibraryInstallerFilter.All,
            LibraryInstallerFilter.WyStore,
            LibraryInstallerFilter.RuStore,
            LibraryInstallerFilter.GooglePlay,
            LibraryInstallerFilter.GitHub,
            LibraryInstallerFilter.FDroid,
            LibraryInstallerFilter.Store("Galaxy Store"),
            LibraryInstallerFilter.Store("Store: Custom"),
            LibraryInstallerFilter.Manual,
            LibraryInstallerFilter.Preinstalled
        )
        variants.forEach { variant ->
            assertEquals(variant, LibraryInstallerFilter.fromKey(variant.key))
        }
        assertEquals(LibraryInstallerFilter.All, LibraryInstallerFilter.fromKey("store:"))
        assertEquals(LibraryInstallerFilter.All, LibraryInstallerFilter.fromKey("unknown_key"))
    }

    @Test
    fun anEmptyListIsExplainedByWhatEmptiedIt() {
        assertEquals(LibraryGrouping.EmptyReason.SEARCH, LibraryGrouping.emptyReason("sber", LibrarySort.NOT_ADOPTED))
        assertEquals(LibraryGrouping.EmptyReason.ALL_ACCEPTED, LibraryGrouping.emptyReason(" ", LibrarySort.NOT_ADOPTED))
        assertEquals(LibraryGrouping.EmptyReason.FILTER, LibraryGrouping.emptyReason("", LibrarySort.GITHUB))

        assertEquals(
            LibraryGrouping.EmptyReason.SEARCH,
            LibraryGrouping.emptyReason("sber", LibraryInstallerFilter.All, LibraryAdoptionFilter.NOT_ACCEPTED, LibraryAutoFilter.ALL)
        )
        assertEquals(
            LibraryGrouping.EmptyReason.ALL_ACCEPTED,
            LibraryGrouping.emptyReason(" ", LibraryInstallerFilter.All, LibraryAdoptionFilter.NOT_ACCEPTED, LibraryAutoFilter.ALL)
        )
        assertEquals(
            LibraryGrouping.EmptyReason.FILTER,
            LibraryGrouping.emptyReason("", LibraryInstallerFilter.RuStore, LibraryAdoptionFilter.NOT_ACCEPTED, LibraryAutoFilter.ALL)
        )
        assertEquals(
            LibraryGrouping.EmptyReason.FILTER,
            LibraryGrouping.emptyReason("", LibraryInstallerFilter.All, LibraryAdoptionFilter.NOT_ACCEPTED, LibraryAutoFilter.ON)
        )
    }

    @Test
    fun `sortAlphabetically orders Latin and Cyrillic labels by name ignoring case and blank labels`() {
        val mixed = listOf(
            InstalledApp("com.zebra", "zebra", "1", 1, 999L, InstallSource.OTHER, emptySet()),
            InstalledApp("ru.yandex", "Яндекс", "1", 1, 500L, InstallSource.OTHER, emptySet()),
            InstalledApp("com.alpha", "Alpha", "1", 1, 100L, InstallSource.OTHER, emptySet()),
            InstalledApp("ru.avito", "авито", "1", 1, 900L, InstallSource.OTHER, emptySet()),
            InstalledApp("com.beta", "", "1", 1, 800L, InstallSource.OTHER, emptySet()),
            InstalledApp("com.alpha.dup", "alpha", "1", 1, 50L, InstallSource.OTHER, emptySet())
        )
        val sortedRu = LibraryGrouping.sortAlphabetically(mixed, Locale.forLanguageTag("ru-RU"))
        assertEquals(
            listOf("com.alpha", "com.alpha.dup", "com.beta", "com.zebra", "ru.avito", "ru.yandex"),
            sortedRu.map { it.packageName }
        )
    }

    @Test
    fun `sortApps by NAME supports ascending and descending order`() {
        val ru = Locale.forLanguageTag("ru-RU")
        val mixed = listOf(
            InstalledApp("com.zebra", "zebra", "1", 1, 999L, InstallSource.OTHER, emptySet()),
            InstalledApp("ru.yandex", "Яндекс", "1", 1, 500L, InstallSource.OTHER, emptySet()),
            InstalledApp("com.alpha", "Alpha", "1", 1, 100L, InstallSource.OTHER, emptySet()),
            InstalledApp("ru.avito", "авито", "1", 1, 900L, InstallSource.OTHER, emptySet()),
            InstalledApp("com.beta", "", "1", 1, 800L, InstallSource.OTHER, emptySet()),
            InstalledApp("com.alpha.dup", "alpha", "1", 1, 50L, InstallSource.OTHER, emptySet())
        )

        val asc = LibraryGrouping.sortApps(mixed, LibrarySortField.NAME, LibrarySortDirection.ASCENDING, ru)
        assertEquals(
            listOf("com.alpha", "com.alpha.dup", "com.beta", "com.zebra", "ru.avito", "ru.yandex"),
            asc.map { it.packageName }
        )

        val desc = LibraryGrouping.sortApps(mixed, LibrarySortField.NAME, LibrarySortDirection.DESCENDING, ru)
        assertEquals(
            listOf("ru.yandex", "ru.avito", "com.zebra", "com.beta", "com.alpha.dup", "com.alpha"),
            desc.map { it.packageName }
        )
    }

    @Test
    fun `sortApps by LAST_UPDATED keeps unknown timestamps last in both directions with A-Z tie-breaks`() {
        val en = Locale.US
        val sample = listOf(
            InstalledApp("com.zero.b", "Bravo", "1", 1, 0L, InstallSource.OTHER, emptySet()),
            InstalledApp("com.neg.a", "Alpha", "1", 1, -5L, InstallSource.OTHER, emptySet()),
            InstalledApp("com.old", "Old", "1", 1, 1_000L, InstallSource.OTHER, emptySet()),
            InstalledApp("com.tie.b", "Tie B", "1", 1, 2_000L, InstallSource.OTHER, emptySet()),
            InstalledApp("com.tie.a", "Tie A", "1", 1, 2_000L, InstallSource.OTHER, emptySet()),
            InstalledApp("com.new", "New", "1", 1, 3_000L, InstallSource.OTHER, emptySet())
        )

        val desc = LibraryGrouping.sortApps(
            sample,
            LibrarySortField.LAST_UPDATED,
            LibrarySortDirection.DESCENDING,
            en
        )
        assertEquals(
            listOf("com.new", "com.tie.a", "com.tie.b", "com.old", "com.neg.a", "com.zero.b"),
            desc.map { it.packageName }
        )

        val asc = LibraryGrouping.sortApps(
            sample,
            LibrarySortField.LAST_UPDATED,
            LibrarySortDirection.ASCENDING,
            en
        )
        assertEquals(
            listOf("com.old", "com.tie.a", "com.tie.b", "com.new", "com.neg.a", "com.zero.b"),
            asc.map { it.packageName }
        )
    }

    @Test
    fun `toggleSort reverses same field and resets to default direction on field switch`() {
        assertEquals(
            LibrarySortField.NAME to LibrarySortDirection.DESCENDING,
            LibraryGrouping.toggleSort(
                LibrarySortField.NAME,
                LibrarySortDirection.ASCENDING,
                LibrarySortField.NAME
            )
        )
        assertEquals(
            LibrarySortField.NAME to LibrarySortDirection.ASCENDING,
            LibraryGrouping.toggleSort(
                LibrarySortField.NAME,
                LibrarySortDirection.DESCENDING,
                LibrarySortField.NAME
            )
        )
        assertEquals(
            LibrarySortField.LAST_UPDATED to LibrarySortDirection.DESCENDING,
            LibraryGrouping.toggleSort(
                LibrarySortField.NAME,
                LibrarySortDirection.ASCENDING,
                LibrarySortField.LAST_UPDATED
            )
        )
        assertEquals(
            LibrarySortField.LAST_UPDATED to LibrarySortDirection.ASCENDING,
            LibraryGrouping.toggleSort(
                LibrarySortField.LAST_UPDATED,
                LibrarySortDirection.DESCENDING,
                LibrarySortField.LAST_UPDATED
            )
        )
        assertEquals(
            LibrarySortField.NAME to LibrarySortDirection.ASCENDING,
            LibraryGrouping.toggleSort(
                LibrarySortField.LAST_UPDATED,
                LibrarySortDirection.DESCENDING,
                LibrarySortField.NAME
            )
        )
    }

    @Test
    fun `sortManagedApps uses installed timestamps and keeps uninstalled or unknown last`() {
        val en = Locale.US
        val managed = listOf(
            ManagedApp("com.missing.b", "Missing B", emptySet()),
            ManagedApp("com.missing.a", "Missing A", emptySet()),
            ManagedApp("com.old", "Old", emptySet()),
            ManagedApp("com.tie.b", "Tie B", emptySet()),
            ManagedApp("com.tie.a", "Tie A", emptySet()),
            ManagedApp("com.new", "New", emptySet())
        )
        val installedByPackage = mapOf(
            "com.old" to InstalledApp("com.old", "Old", "1", 1, 100L, InstallSource.OTHER, emptySet()),
            "com.tie.b" to InstalledApp("com.tie.b", "Tie B", "1", 1, 200L, InstallSource.OTHER, emptySet()),
            "com.tie.a" to InstalledApp("com.tie.a", "Tie A", "1", 1, 200L, InstallSource.OTHER, emptySet()),
            "com.new" to InstalledApp("com.new", "New", "1", 1, 300L, InstallSource.OTHER, emptySet()),
            "com.missing.b" to InstalledApp("com.missing.b", "Missing B", "1", 1, 0L, InstallSource.OTHER, emptySet())
        )

        val byDateDesc = LibraryGrouping.sortManagedApps(
            managed,
            installedByPackage,
            LibrarySortField.LAST_UPDATED,
            LibrarySortDirection.DESCENDING,
            en
        )
        assertEquals(
            listOf("com.new", "com.tie.a", "com.tie.b", "com.old", "com.missing.a", "com.missing.b"),
            byDateDesc.map { it.packageName }
        )

        val byDateAsc = LibraryGrouping.sortManagedApps(
            managed,
            installedByPackage,
            LibrarySortField.LAST_UPDATED,
            LibrarySortDirection.ASCENDING,
            en
        )
        assertEquals(
            listOf("com.old", "com.tie.a", "com.tie.b", "com.new", "com.missing.a", "com.missing.b"),
            byDateAsc.map { it.packageName }
        )

        val byNameDesc = LibraryGrouping.sortManagedApps(
            managed,
            installedByPackage,
            LibrarySortField.NAME,
            LibrarySortDirection.DESCENDING,
            en
        )
        assertEquals(
            listOf("com.tie.b", "com.tie.a", "com.old", "com.new", "com.missing.b", "com.missing.a"),
            byNameDesc.map { it.packageName }
        )
    }

    @Test
    fun `LibraryDateFormatting formats today as time, same year as day and month, older year with year, and invalid as null`() {
        val tz = TimeZone.getTimeZone("UTC")
        val locale = Locale.US

        fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
            Calendar.getInstance(tz, locale).apply {
                clear()
                set(year, month, day, hour, minute, 0)
            }.timeInMillis

        val now = utcMillis(2026, Calendar.MAY, 15, 18, 30)
        val sameDay = utcMillis(2026, Calendar.MAY, 15, 9, 15)
        val sameYear = utcMillis(2026, Calendar.MARCH, 4, 12, 0)
        val olderYear = utcMillis(2024, Calendar.NOVEMBER, 20, 8, 0)

        assertNull(LibraryDateFormatting.formatCompactDate(0L, now, locale, tz))
        assertNull(LibraryDateFormatting.formatCompactDate(-1_000L, now, locale, tz))

        val expectedToday = DateFormat.getTimeInstance(DateFormat.SHORT, locale).apply {
            calendar.timeZone = tz
        }.format(Date(sameDay))
        assertEquals(expectedToday, LibraryDateFormatting.formatCompactDate(sameDay, now, locale, tz))

        val expectedSameYear = SimpleDateFormat("d MMM", locale).apply {
            timeZone = tz
        }.format(Date(sameYear))
        assertEquals(expectedSameYear, LibraryDateFormatting.formatCompactDate(sameYear, now, locale, tz))

        val expectedOlderYear = SimpleDateFormat("d MMM yyyy", locale).apply {
            timeZone = tz
        }.format(Date(olderYear))
        assertEquals(expectedOlderYear, LibraryDateFormatting.formatCompactDate(olderYear, now, locale, tz))
    }

    @Test
    fun `hasActiveControls detects any non-default filter or sort setting`() {
        assertFalse(
            LibraryGrouping.hasActiveControls(
                installer = LibraryInstallerFilter.All,
                adoption = LibraryAdoptionFilter.ALL,
                autoUpdate = LibraryAutoFilter.ALL,
                sortField = LibrarySortField.NAME,
                sortDirection = LibrarySortDirection.ASCENDING
            )
        )
        assertTrue(
            LibraryGrouping.hasActiveControls(
                installer = LibraryInstallerFilter.RuStore,
                adoption = LibraryAdoptionFilter.ALL,
                autoUpdate = LibraryAutoFilter.ALL,
                sortField = LibrarySortField.NAME,
                sortDirection = LibrarySortDirection.ASCENDING
            )
        )
        assertTrue(
            LibraryGrouping.hasActiveControls(
                installer = LibraryInstallerFilter.All,
                adoption = LibraryAdoptionFilter.ACCEPTED,
                autoUpdate = LibraryAutoFilter.ALL,
                sortField = LibrarySortField.NAME,
                sortDirection = LibrarySortDirection.ASCENDING
            )
        )
        assertTrue(
            LibraryGrouping.hasActiveControls(
                installer = LibraryInstallerFilter.All,
                adoption = LibraryAdoptionFilter.ALL,
                autoUpdate = LibraryAutoFilter.ON,
                sortField = LibrarySortField.NAME,
                sortDirection = LibrarySortDirection.ASCENDING
            )
        )
        assertTrue(
            LibraryGrouping.hasActiveControls(
                installer = LibraryInstallerFilter.All,
                adoption = LibraryAdoptionFilter.ALL,
                autoUpdate = LibraryAutoFilter.ALL,
                sortField = LibrarySortField.LAST_UPDATED,
                sortDirection = LibrarySortDirection.DESCENDING
            )
        )
        assertTrue(
            LibraryGrouping.hasActiveControls(
                installer = LibraryInstallerFilter.All,
                adoption = LibraryAdoptionFilter.ALL,
                autoUpdate = LibraryAutoFilter.ALL,
                sortField = LibrarySortField.NAME,
                sortDirection = LibrarySortDirection.DESCENDING
            )
        )
    }
}
