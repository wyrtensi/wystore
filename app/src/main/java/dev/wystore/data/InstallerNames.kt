package dev.wystore.data

/**
 * Short names for the installers a library row is likely to meet.
 *
 * The labels the stores give themselves are too long for a badge: "Google Play Store" squeezed the
 * version next to it down to "8.…". And Android's own package installer is not a store at all - it
 * is what installs an APK someone opened by hand, so it reads as manual like an app with no
 * installer recorded.
 */
object InstallerNames {

    private val SHORT = mapOf(
        "app.wystore" to "Wy Store",
        "com.android.vending" to "Google Play",
        "ru.vk.store" to "RuStore",
        "com.huawei.appmarket" to "AppGallery",
        "com.sec.android.app.samsungapps" to "Galaxy Store",
        "com.xiaomi.mipicks" to "GetApps",
        "com.xiaomi.market" to "GetApps",
        // Xiaomi's own updater for the apps it ships; its label varies by firmware.
        "com.xiaomi.discover" to "Xiaomi",
        "com.heytap.market" to "App Market",
        "com.oppo.market" to "App Market",
        "com.oplus.market" to "App Market",
        "com.bbk.appstore" to "V-Appstore",
        "com.amazon.venezia" to "Amazon",
        "org.fdroid.fdroid" to "F-Droid",
        "org.fdroid.basic" to "F-Droid",
        "com.looker.droidify" to "Droid-ify",
        "com.machiav3lli.fdroid" to "Neo Store",
        "dev.imranr.obtainium" to "Obtainium",
        "com.aurora.store" to "Aurora Store",
        "ru.nashstore.app" to "NashStore",
        "com.rumarket.app" to "RuMarket"
    )

    private val PACKAGE_INSTALLERS = setOf(
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.android.shell"
    )

    fun short(installerPackageName: String?): String? = installerPackageName?.let(SHORT::get)

    /** Nobody installed it on the user's behalf: an APK opened by hand, adb, or nothing recorded. */
    fun isManual(installerPackageName: String?): Boolean =
        installerPackageName.isNullOrBlank() || installerPackageName in PACKAGE_INSTALLERS

    /**
     * It came with the phone. Xiaomi ships apps outside the system image - the calendar on
     * /product/data-app with no installer, partner apps on /cust with "android" - and both read as
     * installed by hand, which nobody did.
     */
    fun isPreinstalled(installerPackageName: String?, sourceDir: String?): Boolean =
        installerPackageName == SYSTEM ||
            (installerPackageName.isNullOrBlank() && sourceDir != null && !sourceDir.startsWith("/data/"))

    private const val SYSTEM = "android"
}
