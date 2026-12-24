package dev.wystore.updates

import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class InstallCancellationEventsTest {

    @Test
    fun emitsNonBlankCancelledPackagesAndIgnoresBlank() = runBlocking {
        val next = async { InstallCancellationEvents.cancelledPackages.first() }
        // Let the collector subscribe before emitting.
        kotlinx.coroutines.yield()
        InstallCancellationEvents.notifyCancelled("   ")
        InstallCancellationEvents.notifyCancelled("ru.example.app")
        assertEquals("ru.example.app", next.await())
    }
}
