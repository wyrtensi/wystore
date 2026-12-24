package dev.wystore.updates

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Process-local stream of packages whose installation confirmation dialog was cancelled by the user.
 *
 * Session installs report cancellation to [InstallResultReceiver], abandoned dialogs are released
 * by [AwaitingInstallRelease], and legacy intent installs settle through [LegacyInstallHandover].
 * Emitting here lets [dev.wystore.StoreViewModel] stop an active install batch on the first cancel
 * instead of cascading through every remaining confirmation dialog.
 */
object InstallCancellationEvents {
    private val _cancelledPackages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val cancelledPackages: SharedFlow<String> = _cancelledPackages.asSharedFlow()

    fun notifyCancelled(packageName: String) {
        if (packageName.isBlank()) return
        _cancelledPackages.tryEmit(packageName)
    }
}
