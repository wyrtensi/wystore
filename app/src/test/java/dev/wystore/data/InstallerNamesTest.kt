package dev.wystore.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallerNamesTest {

    @Test
    fun `known stores get a name short enough for a badge`() {
        assertEquals("Wy Store", InstallerNames.short("app.wystore"))
        assertEquals("Google Play", InstallerNames.short("com.android.vending"))
        assertEquals("RuStore", InstallerNames.short("ru.vk.store"))
        assertEquals("AppGallery", InstallerNames.short("com.huawei.appmarket"))
        assertEquals("Galaxy Store", InstallerNames.short("com.sec.android.app.samsungapps"))
        assertEquals("GetApps", InstallerNames.short("com.xiaomi.mipicks"))
        assertEquals("GetApps", InstallerNames.short("com.xiaomi.market"))
        assertEquals("Xiaomi", InstallerNames.short("com.xiaomi.discover"))
        assertEquals("App Market", InstallerNames.short("com.heytap.market"))
        assertEquals("App Market", InstallerNames.short("com.oppo.market"))
        assertEquals("App Market", InstallerNames.short("com.oplus.market"))
        assertEquals("V-Appstore", InstallerNames.short("com.bbk.appstore"))
        assertEquals("Amazon", InstallerNames.short("com.amazon.venezia"))
        assertEquals("F-Droid", InstallerNames.short("org.fdroid.fdroid"))
        assertEquals("F-Droid", InstallerNames.short("org.fdroid.basic"))
        assertEquals("Droid-ify", InstallerNames.short("com.looker.droidify"))
        assertEquals("Neo Store", InstallerNames.short("com.machiav3lli.fdroid"))
        assertEquals("Obtainium", InstallerNames.short("dev.imranr.obtainium"))
        assertEquals("Aurora Store", InstallerNames.short("com.aurora.store"))
        assertEquals("NashStore", InstallerNames.short("ru.nashstore.app"))
        assertEquals("RuMarket", InstallerNames.short("com.rumarket.app"))
        assertNull(InstallerNames.short("com.example.store"))
        assertNull(InstallerNames.short(null))
    }

    @Test
    fun `an APK opened by hand reads as manual, a store does not`() {
        assertTrue(InstallerNames.isManual(null))
        assertTrue(InstallerNames.isManual(""))
        assertTrue(InstallerNames.isManual("com.google.android.packageinstaller"))
        assertTrue(InstallerNames.isManual("com.android.shell"))
        assertFalse(InstallerNames.isManual("ru.vk.store"))
        assertFalse(InstallerNames.isManual("com.sec.android.app.samsungapps"))
        assertFalse(InstallerNames.isManual("app.wystore"))
    }

    @Test
    fun `apps that came with the phone are told from apps installed by hand`() {
        assertTrue(InstallerNames.isPreinstalled("android", "/cust/app/customized/partner-com.facebook.katana_91/base.apk"))
        assertTrue(InstallerNames.isPreinstalled(null, "/product/data-app/MiuiCalendarGlobal/MiuiCalendarGlobal.apk"))
        assertFalse(InstallerNames.isPreinstalled(null, "/data/app/~~x==/app.wystore-y==/base.apk"))
        assertFalse(InstallerNames.isPreinstalled("com.google.android.packageinstaller", "/data/app/a/base.apk"))
        assertEquals("Xiaomi", InstallerNames.short("com.xiaomi.discover"))
    }
}
