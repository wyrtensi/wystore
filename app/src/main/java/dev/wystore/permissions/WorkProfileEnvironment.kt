package dev.wystore.permissions

import android.app.admin.DevicePolicyManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.UserManager

/**
 * Runtime detection of Android Work Profile (managed profile, e.g. Shelter) and App Standby bucket.
 *
 * Inside a managed profile Android maintains separate battery-optimization exemptions and suspends
 * background jobs while the profile is paused. Detecting this lets diagnostics and settings surface
 * the actual constraint instead of leaving stalled background checks unexplained.
 */
object WorkProfileEnvironment {

    fun isManagedProfile(context: Context): Boolean = runCatching {
        val appContext = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val userManager = appContext.getSystemService(UserManager::class.java)
            if (userManager != null) {
                return@runCatching userManager.isManagedProfile
            }
        }
        val dpm = appContext.getSystemService(DevicePolicyManager::class.java)
        dpm?.activeAdmins?.any { admin -> dpm.isProfileOwnerApp(admin.packageName) } == true
    }.getOrDefault(false)

    fun readStandbyBucket(context: Context): Int? = runCatching {
        context.applicationContext
            .getSystemService(UsageStatsManager::class.java)
            ?.appStandbyBucket
    }.getOrNull()
}

data class BackgroundHealthStatus(
    val workProfileRestricted: Boolean,
    val standbyRestricted: Boolean,
    val needsAttention: Boolean
)

/**
 * Pure background-health evaluation combining managed-profile status, battery-optimization
 * exemption, and App Standby bucket.
 */
object BackgroundHealthPolicy {
    const val STANDBY_BUCKET_RARE = UsageStatsManager.STANDBY_BUCKET_RARE
    const val STANDBY_BUCKET_RESTRICTED = UsageStatsManager.STANDBY_BUCKET_RESTRICTED

    fun evaluate(
        isManagedProfile: Boolean,
        batteryOptimizationsIgnored: Boolean,
        standbyBucket: Int?
    ): BackgroundHealthStatus {
        val workProfileRestricted = isManagedProfile && !batteryOptimizationsIgnored
        val standbyRestricted = !batteryOptimizationsIgnored &&
            (standbyBucket == STANDBY_BUCKET_RARE || standbyBucket == STANDBY_BUCKET_RESTRICTED)
        return BackgroundHealthStatus(
            workProfileRestricted = workProfileRestricted,
            standbyRestricted = standbyRestricted,
            needsAttention = workProfileRestricted || standbyRestricted
        )
    }
}
