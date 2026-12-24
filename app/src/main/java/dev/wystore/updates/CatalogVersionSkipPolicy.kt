package dev.wystore.updates

import android.content.Context

/**
 * Decides whether an update check should skip an app whose catalog version already proved to be a
 * downgrade or identical to what is installed.
 *
 * Some catalogs advertise a higher versionCode in metadata than the APK they actually serve. Each
 * check would otherwise download the whole archive, fail verification with DOWNGRADE, discard it,
 * and download it all over again on the next check. Remembering the exact (catalogVersionCode,
 * installedVersionCode) pair skips repeat downloads while automatically resuming checks the moment
 * either the catalog publishes a newer version or the installed app changes.
 */
object CatalogVersionSkipPolicy {

    fun shouldSkip(
        recordedCatalogVersionCode: Long?,
        recordedInstalledVersionCode: Long?,
        catalogVersionCode: Long,
        installedVersionCode: Long
    ): Boolean =
        catalogVersionCode > 0L &&
            recordedCatalogVersionCode != null &&
            recordedInstalledVersionCode != null &&
            recordedCatalogVersionCode == catalogVersionCode &&
            recordedInstalledVersionCode == installedVersionCode
}

/** SharedPreferences-backed record of catalog versions that failed verification as downgrades. */
class CatalogVersionSkipStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun record(
        packageName: String,
        source: String,
        catalogVersionCode: Long,
        installedVersionCode: Long
    ) {
        if (packageName.isBlank() || source.isBlank() || catalogVersionCode <= 0L) return
        prefs.edit()
            .putString(key(packageName, source), "$catalogVersionCode:$installedVersionCode")
            .commit()
    }

    fun shouldSkip(
        packageName: String,
        source: String,
        catalogVersionCode: Long,
        installedVersionCode: Long
    ): Boolean {
        if (packageName.isBlank() || source.isBlank()) return false
        val raw = prefs.getString(key(packageName, source), null) ?: return false
        val parts = raw.split(':')
        if (parts.size != 2) return false
        val recordedCatalog = parts[0].toLongOrNull() ?: return false
        val recordedInstalled = parts[1].toLongOrNull() ?: return false
        return CatalogVersionSkipPolicy.shouldSkip(
            recordedCatalogVersionCode = recordedCatalog,
            recordedInstalledVersionCode = recordedInstalled,
            catalogVersionCode = catalogVersionCode,
            installedVersionCode = installedVersionCode
        )
    }

    fun clear(packageName: String, source: String) {
        if (packageName.isBlank() || source.isBlank()) return
        prefs.edit().remove(key(packageName, source)).commit()
    }

    private fun key(packageName: String, source: String): String = "$source:$packageName"

    private companion object {
        const val PREFS_NAME = "wystore_catalog_version_skip"
    }
}
