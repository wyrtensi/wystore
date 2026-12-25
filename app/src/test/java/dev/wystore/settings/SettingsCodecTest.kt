package dev.wystore.settings

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsCodecTest {
    @Test fun layoutDensityPersistsIndependentlyAndUnknownFallsBack() {
        val prefs = mutablePreferencesOf()
        val original = SettingsCodec.read(prefs).copy(uiScale = UiScale.LARGE)
        SettingsCodec.write(prefs, original, original.copy(layoutDensity = LayoutDensity.COMPACT))
        assertEquals(setOf(SettingsCodec.KEY_LAYOUT_DENSITY), prefs.asMap().keys)
        assertEquals(LayoutDensity.COMPACT, SettingsCodec.read(prefs).toStoreSettings().toAppSettings().layoutDensity)
        prefs[SettingsCodec.KEY_LAYOUT_DENSITY] = "FUTURE"
        assertEquals(LayoutDensity.AUTO, SettingsCodec.read(prefs).layoutDensity)
    }


    @Test fun interfaceScaleIsAnIndependentPersistedSetting() {
        val prefs = mutablePreferencesOf()
        val current = SettingsCodec.read(prefs)
        assertEquals(UiScale.MEDIUM, current.uiScale)
        SettingsCodec.write(prefs, current, current.copy(uiScale = UiScale.LARGE))
        assertEquals(setOf(SettingsCodec.KEY_UI_SCALE), prefs.asMap().keys)
        val restored = SettingsCodec.read(prefs)
        assertEquals(UiScale.LARGE, restored.uiScale)
        assertEquals(UiScale.LARGE, restored.toStoreSettings().toAppSettings().uiScale)
    }

    @Test fun uiAndTextScalePercentsPersistDiffOnlyAndPreserveLegacyFallback() {
        val legacyPrefs = mutablePreferencesOf(SettingsCodec.KEY_UI_SCALE to UiScale.LARGE.name)
        val legacy = SettingsCodec.read(legacyPrefs)
        assertEquals(UiScale.LARGE, legacy.uiScale)
        assertEquals(null, legacy.uiScalePercent)
        assertEquals(110, legacy.effectiveUiScalePercent())
        assertEquals(100, legacy.textScalePercent)

        // Saving an unrelated switch must leave the new percentage keys absent.
        SettingsCodec.write(legacyPrefs, legacy, legacy.copy(themeMode = ThemeMode.DARK))
        assertFalse(legacyPrefs.contains(SettingsCodec.KEY_UI_SCALE_PERCENT))
        assertFalse(legacyPrefs.contains(SettingsCodec.KEY_TEXT_SCALE_PERCENT))

        val freshPrefs = mutablePreferencesOf()
        val initial = SettingsCodec.read(freshPrefs)
        SettingsCodec.write(freshPrefs, initial, initial.copy(textScalePercent = 115))
        assertEquals(setOf(SettingsCodec.KEY_TEXT_SCALE_PERCENT), freshPrefs.asMap().keys)
        assertEquals(115, SettingsCodec.read(freshPrefs).textScalePercent)

        val afterText = SettingsCodec.read(freshPrefs)
        SettingsCodec.write(
            freshPrefs,
            afterText,
            afterText.copy(uiScale = UiScale.LARGE, uiScalePercent = 120)
        )
        assertEquals(
            setOf(
                SettingsCodec.KEY_TEXT_SCALE_PERCENT,
                SettingsCodec.KEY_UI_SCALE,
                SettingsCodec.KEY_UI_SCALE_PERCENT
            ),
            freshPrefs.asMap().keys
        )
        val restored = SettingsCodec.read(freshPrefs)
        assertEquals(120, restored.uiScalePercent)
        assertEquals(115, restored.textScalePercent)
        assertEquals(restored, restored.toStoreSettings().toAppSettings())

        // Out-of-range or off-step stored integers normalize cleanly on read.
        freshPrefs[SettingsCodec.KEY_UI_SCALE_PERCENT] = 142
        freshPrefs[SettingsCodec.KEY_TEXT_SCALE_PERCENT] = 73
        val normalized = SettingsCodec.read(freshPrefs)
        assertEquals(120, normalized.uiScalePercent)
        assertEquals(85, normalized.textScalePercent)
    }

    /**
     * The whole point: one switch, one key. Persisting all of them is what froze a phone on the
     * defaults of the day it was first configured.
     */
    @Test
    fun savingOneSwitchWritesOnlyThatSwitch() {
        val prefs = mutablePreferencesOf()
        val current = SettingsCodec.read(prefs)

        SettingsCodec.write(prefs, current, current.copy(themeMode = ThemeMode.DARK))

        assertEquals(setOf(SettingsCodec.KEY_THEME_MODE), prefs.asMap().keys)
        assertEquals(ThemeMode.DARK, SettingsCodec.read(prefs).themeMode)
    }

    @Test
    fun deviceTypeRoundTripsAndDefaultsToAuto() {
        val prefs = mutablePreferencesOf()
        val current = SettingsCodec.read(prefs)
        assertEquals(DeviceType.AUTO, current.deviceType)

        SettingsCodec.write(prefs, current, current.copy(deviceType = DeviceType.TV))

        assertEquals(setOf(SettingsCodec.KEY_DEVICE_TYPE), prefs.asMap().keys)
        assertEquals(DeviceType.TV, SettingsCodec.read(prefs).deviceType)
    }

    @Test
    fun tvCatalogRoundTripsAndDefaultsToTheTvCatalogue() {
        val prefs = mutablePreferencesOf()
        val current = SettingsCodec.read(prefs)
        assertEquals(TvCatalog.TV, current.tvCatalog)

        SettingsCodec.write(prefs, current, current.copy(tvCatalog = TvCatalog.BOTH))

        assertEquals(setOf(SettingsCodec.KEY_TV_CATALOG), prefs.asMap().keys)
        assertEquals(TvCatalog.BOTH, SettingsCodec.read(prefs).tvCatalog)
    }

    @Test
    fun silentRootUninstallIsOffUntilSwitchedOnAndThenKept() {
        val prefs = mutablePreferencesOf()
        val current = SettingsCodec.read(prefs)
        assertEquals(false, current.rootSilentUninstallEnabled)

        SettingsCodec.write(prefs, current, current.copy(rootSilentUninstallEnabled = true))

        assertEquals(setOf(SettingsCodec.KEY_ROOT_SILENT_UNINSTALL), prefs.asMap().keys)
        assertEquals(true, SettingsCodec.read(prefs).rootSilentUninstallEnabled)
        assertEquals(true, SettingsCodec.read(prefs).toStoreSettings().toAppSettings().rootSilentUninstallEnabled)
    }

    /**
     * An untouched switch has no opinion stored, so a default changed in a later version reaches a
     * phone that already has the app - without anything overwriting settings on its owner's behalf.
     */
    @Test
    fun anUntouchedSwitchFollowsTheDefaultAfterAnUpdate() {
        val prefs = mutablePreferencesOf()
        val current = SettingsCodec.read(prefs)
        SettingsCodec.write(prefs, current, current.copy(quietHoursEnabled = true))

        assertFalse(prefs.contains(SettingsCodec.KEY_AUTO_INSTALL_UPDATES))
        assertFalse(prefs.contains(SettingsCodec.KEY_REQUIRES_CHARGING))

        // Reading resolves an absent key against AppSettings, which is where defaults live, so
        // raising one there is all a later version has to do.
        val read = SettingsCodec.read(prefs)
        assertEquals(AppSettings().autoInstallUpdates, read.autoInstallUpdates)
        assertEquals(AppSettings().requiresCharging, read.requiresCharging)
    }

    @Test
    fun aSwitchTheUserTurnedOffStaysOffAndIsRecorded() {
        val prefs = mutablePreferencesOf()
        val current = SettingsCodec.read(prefs)
        assertTrue(current.autoInstallUpdates)

        SettingsCodec.write(prefs, current, current.copy(autoInstallUpdates = false))

        assertTrue(prefs.contains(SettingsCodec.KEY_AUTO_INSTALL_UPDATES))
        assertFalse(SettingsCodec.read(prefs).autoInstallUpdates)
    }

    /** Turning a switch back to the value it started at is still an answer, so it is stored. */
    @Test
    fun turningASwitchBackOnRecordsTheChoice() {
        val prefs = mutablePreferencesOf()
        var current = SettingsCodec.read(prefs)
        SettingsCodec.write(prefs, current, current.copy(autoInstallUpdates = false))

        current = SettingsCodec.read(prefs)
        SettingsCodec.write(prefs, current, current.copy(autoInstallUpdates = true))

        assertEquals(true, prefs[SettingsCodec.KEY_AUTO_INSTALL_UPDATES])
    }

    /**
     * `wifi_only` and `allow_mobile_data` are two names for one choice, held apart. A write that
     * touched only one of them would leave the pair disagreeing; the network choice sets both.
     */
    @Test
    fun choosingTheNetworkSetsBothSidesOfIt() {
        val prefs = mutablePreferencesOf(SettingsCodec.KEY_ALLOW_MOBILE_DATA to true)
        val current = SettingsCodec.read(prefs)
        assertTrue(current.allowMobileData)

        SettingsCodec.write(prefs, current, current.copy(wifiOnly = true, allowMobileData = false))

        val read = SettingsCodec.read(prefs)
        assertTrue(read.wifiOnly)
        assertFalse(read.allowMobileData)
    }

    /** An unreadable enum name must not take the whole record down with it. */
    @Test
    fun anUnknownStoredEnumFallsBackToTheDefault() {
        val prefs = mutablePreferencesOf(SettingsCodec.KEY_LANGUAGE to "KLINGON")

        assertEquals(AppSettings().language, SettingsCodec.read(prefs).language)
    }

    @Test
    fun theAccentRoundTripsAndDefaultsToOrange() {
        val prefs = mutablePreferencesOf()
        val current = SettingsCodec.read(prefs)
        assertEquals(AccentPreset.ORANGE, current.accent)

        SettingsCodec.write(prefs, current, current.copy(accent = AccentPreset.TEAL))

        assertEquals(setOf(SettingsCodec.KEY_ACCENT), prefs.asMap().keys)
        assertEquals(AccentPreset.TEAL, SettingsCodec.read(prefs).accent)
        assertEquals(AccentPreset.TEAL, SettingsCodec.read(prefs).toStoreSettings().toAppSettings().accent)
    }

    @Test
    fun anAccentThisBuildDoesNotKnowReadsAsTheDefault() {
        val prefs = mutablePreferencesOf()
        prefs[SettingsCodec.KEY_ACCENT] = "PLUM"

        assertEquals(AccentPreset.ORANGE, SettingsCodec.read(prefs).accent)
    }

    @Test
    fun seasonalThemeDefaultsToEnabledAndPersistsOnlyWhenChanged() {
        val prefs = mutablePreferencesOf()
        val initial = SettingsCodec.read(prefs)
        assertTrue(initial.seasonalThemeEnabled)
        assertFalse(prefs.contains(SettingsCodec.KEY_SEASONAL_THEME_ENABLED))

        SettingsCodec.write(prefs, initial, initial.copy(seasonalThemeEnabled = false))
        assertEquals(setOf(SettingsCodec.KEY_SEASONAL_THEME_ENABLED), prefs.asMap().keys)
        val disabled = SettingsCodec.read(prefs)
        assertFalse(disabled.seasonalThemeEnabled)
        assertFalse(disabled.toStoreSettings().toAppSettings().seasonalThemeEnabled)

        SettingsCodec.write(prefs, disabled, disabled.copy(seasonalThemeEnabled = true))
        assertEquals(true, prefs[SettingsCodec.KEY_SEASONAL_THEME_ENABLED])
        assertTrue(SettingsCodec.read(prefs).seasonalThemeEnabled)
    }

    @Test
    fun deltaPatchingDefaultsToEnabledAndPersistsOnlyWhenChanged() {
        val prefs = mutablePreferencesOf()
        val initial = SettingsCodec.read(prefs)
        assertTrue(initial.deltaPatchingEnabled)
        assertFalse(prefs.contains(SettingsCodec.KEY_DELTA_PATCHING_ENABLED))

        SettingsCodec.write(prefs, initial, initial.copy(deltaPatchingEnabled = false))
        assertEquals(setOf(SettingsCodec.KEY_DELTA_PATCHING_ENABLED), prefs.asMap().keys)
        val disabled = SettingsCodec.read(prefs)
        assertFalse(disabled.deltaPatchingEnabled)
        assertFalse(disabled.toStoreSettings().toAppSettings().deltaPatchingEnabled)

        SettingsCodec.write(prefs, disabled, disabled.copy(deltaPatchingEnabled = true))
        assertEquals(true, prefs[SettingsCodec.KEY_DELTA_PATCHING_ENABLED])
        assertTrue(SettingsCodec.read(prefs).deltaPatchingEnabled)
    }

    @Test
    fun preferredInstallMethodMigratesLegacyRootFlagAndRoundTrips() {
        val legacyPrefs = mutablePreferencesOf(SettingsCodec.KEY_ROOT_SILENT_INSTALL to true)
        val migrated = SettingsCodec.read(legacyPrefs)
        assertEquals(dev.wystore.updates.PreferredInstallMethod.ROOT, migrated.preferredInstallMethod)
        assertTrue(migrated.rootSilentInstallEnabled)

        val freshPrefs = mutablePreferencesOf()
        val current = SettingsCodec.read(freshPrefs)
        assertEquals(dev.wystore.updates.PreferredInstallMethod.STANDARD, current.preferredInstallMethod)
        SettingsCodec.write(
            freshPrefs,
            current,
            current.copy(preferredInstallMethod = dev.wystore.updates.PreferredInstallMethod.SHIZUKU)
        )
        assertEquals(setOf(SettingsCodec.KEY_PREFERRED_INSTALL_METHOD), freshPrefs.asMap().keys)
        assertEquals(
            dev.wystore.updates.PreferredInstallMethod.SHIZUKU,
            SettingsCodec.read(freshPrefs).preferredInstallMethod
        )
    }

    @Test
    fun fdroidSettingsAndCustomReposRoundTripAndDefaultProperly() {
        val prefs = mutablePreferencesOf()
        val current = SettingsCodec.read(prefs)
        assertTrue(current.fdroidEnabled)
        assertFalse(current.fdroidIzzyEnabled)
        assertEquals(emptyList<dev.wystore.data.fdroid.FDroidRepositoryConfig>(), current.fdroidRepositories)
        assertFalse(current.updateNotificationSoundEnabled)
        assertFalse(current.onboardingCompleted)

        val custom = dev.wystore.data.fdroid.FDroidRepositories.createCustom("https://example.org/fdroid/repo", "Example")
        SettingsCodec.write(
            prefs,
            current,
            current.copy(
                fdroidIzzyEnabled = true,
                fdroidRepositories = listOf(custom),
                updateNotificationSoundEnabled = true,
                onboardingCompleted = true
            )
        )
        val restored = SettingsCodec.read(prefs)
        assertTrue(restored.fdroidIzzyEnabled)
        assertEquals(listOf(custom), restored.fdroidRepositories)
        assertTrue(restored.updateNotificationSoundEnabled)
        assertTrue(restored.onboardingCompleted)
        assertEquals(restored, restored.toStoreSettings().toAppSettings())
    }

    @Test
    fun onboardingMigrationPolicyAutoCompletesExistingAndUpgradedUsersOnly() {
        assertFalse(
            OnboardingMigrationPolicy.shouldAutoComplete(
                hasExplicitFlag = false,
                hasStoredPreferences = false,
                hasExistingUserHistory = false,
                isAppUpgrade = false
            )
        )
        assertFalse(
            OnboardingMigrationPolicy.shouldAutoComplete(
                hasExplicitFlag = false,
                hasStoredPreferences = false,
                hasExistingUserHistory = false
            )
        )
        assertTrue(
            OnboardingMigrationPolicy.shouldAutoComplete(
                hasExplicitFlag = false,
                hasStoredPreferences = false,
                hasExistingUserHistory = false,
                isAppUpgrade = true
            )
        )
        assertTrue(
            OnboardingMigrationPolicy.shouldAutoComplete(
                hasExplicitFlag = false,
                hasStoredPreferences = true,
                hasExistingUserHistory = false
            )
        )
        assertTrue(
            OnboardingMigrationPolicy.shouldAutoComplete(
                hasExplicitFlag = false,
                hasStoredPreferences = false,
                hasExistingUserHistory = true
            )
        )
        assertFalse(
            OnboardingMigrationPolicy.shouldAutoComplete(
                hasExplicitFlag = true,
                hasStoredPreferences = true,
                hasExistingUserHistory = true,
                isAppUpgrade = true
            )
        )
    }

    @Test
    fun onboardingMigrationPolicyRepairsStaleFalseOnUpgradeOrHistoryOnly() {
        assertFalse(
            OnboardingMigrationPolicy.shouldRepairFlag(
                currentCompleted = false,
                hasExistingUserHistory = false,
                isAppUpgrade = false
            )
        )
        assertTrue(
            OnboardingMigrationPolicy.shouldRepairFlag(
                currentCompleted = false,
                hasExistingUserHistory = false,
                isAppUpgrade = true
            )
        )
        assertTrue(
            OnboardingMigrationPolicy.shouldRepairFlag(
                currentCompleted = false,
                hasExistingUserHistory = true,
                isAppUpgrade = false
            )
        )
        assertTrue(
            OnboardingMigrationPolicy.shouldRepairFlag(
                currentCompleted = false,
                hasExistingUserHistory = true,
                isAppUpgrade = true
            )
        )
        assertFalse(
            OnboardingMigrationPolicy.shouldRepairFlag(
                currentCompleted = true,
                hasExistingUserHistory = true,
                isAppUpgrade = true
            )
        )
    }

    @Test
    fun hasExistingUserHistoryExcludesAutomaticRuStoreVersionSyncKeys() {
        assertFalse(
            OnboardingMigrationPolicy.hasExistingUserHistory(
                storedPreferenceKeys = emptySet(),
                hasManagedApps = false,
                hasGithubRepositories = false,
                hasLastUpdateCheck = false
            )
        )
        // Passive RuStore API sync (e.g. Step 4 starter category icons on fresh install) must not
        // look like existing user history or repair onboarding_completed=false to true on restart.
        val onlyRuStoreSync = OnboardingMigrationPolicy.hasExistingUserHistory(
            storedPreferenceKeys = OnboardingMigrationPolicy.AUTOMATIC_RUSTORE_SYNC_KEYS,
            hasManagedApps = false,
            hasGithubRepositories = false,
            hasLastUpdateCheck = false
        )
        assertFalse(onlyRuStoreSync)
        assertFalse(
            OnboardingMigrationPolicy.shouldRepairFlag(
                currentCompleted = false,
                hasExistingUserHistory = onlyRuStoreSync,
                isAppUpgrade = false
            )
        )

        // Real user history (managed apps, saved GitHub repos, update check, or other persisted keys)
        // still counts as existing history.
        assertTrue(
            OnboardingMigrationPolicy.hasExistingUserHistory(
                storedPreferenceKeys = OnboardingMigrationPolicy.AUTOMATIC_RUSTORE_SYNC_KEYS,
                hasManagedApps = true,
                hasGithubRepositories = false,
                hasLastUpdateCheck = false
            )
        )
        assertTrue(
            OnboardingMigrationPolicy.hasExistingUserHistory(
                storedPreferenceKeys = OnboardingMigrationPolicy.AUTOMATIC_RUSTORE_SYNC_KEYS,
                hasManagedApps = false,
                hasGithubRepositories = true,
                hasLastUpdateCheck = false
            )
        )
        assertTrue(
            OnboardingMigrationPolicy.hasExistingUserHistory(
                storedPreferenceKeys = OnboardingMigrationPolicy.AUTOMATIC_RUSTORE_SYNC_KEYS,
                hasManagedApps = false,
                hasGithubRepositories = false,
                hasLastUpdateCheck = true
            )
        )
        assertTrue(
            OnboardingMigrationPolicy.hasExistingUserHistory(
                storedPreferenceKeys = OnboardingMigrationPolicy.AUTOMATIC_RUSTORE_SYNC_KEYS + "source_revision:ru.example.app",
                hasManagedApps = false,
                hasGithubRepositories = false,
                hasLastUpdateCheck = false
            )
        )
    }
}
