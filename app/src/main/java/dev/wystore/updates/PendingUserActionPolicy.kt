package dev.wystore.updates

import android.app.ActivityManager.RunningAppProcessInfo

/**
 * Whether Android will let this process raise the install confirmation right now.
 *
 * The result receiver used to call startActivity unconditionally. That was fine while every
 * install started from a tap, but a download that installs on its own can ask at a moment when
 * the app is nowhere on screen - and a background activity start is refused silently, leaving the
 * queue row stuck in INSTALLING with nothing ever coming back for it.
 *
 * Both [RunningAppProcessInfo.IMPORTANCE_FOREGROUND] (100, focused top activity) and
 * [RunningAppProcessInfo.IMPORTANCE_VISIBLE] (200, visible but unfocused activity such as
 * split-screen or multi-window) have a visible window and are allowed by Android to raise the
 * confirmation dialog.
 *
 * Do NOT replace the exact checks with `importance <= IMPORTANCE_VISIBLE`: on API 28+,
 * [RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE] (125) lies numerically between
 * `IMPORTANCE_FOREGROUND` (100) and `IMPORTANCE_VISIBLE` (200). A foreground service (which is
 * what the download worker runs as) has no visible window and since Android 12 may not start an
 * activity.
 */
object PendingUserActionPolicy {

    fun canConfirmNow(importance: Int): Boolean =
        importance == RunningAppProcessInfo.IMPORTANCE_FOREGROUND ||
            importance == RunningAppProcessInfo.IMPORTANCE_VISIBLE
}
