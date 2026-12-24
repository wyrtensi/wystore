package dev.wystore.data

import org.junit.Assert.assertTrue
import org.junit.Test

class HttpClientsTest {

    @Test
    fun connectionPoolUsesBoundedIdleSocketsAndShortKeepAlive() {
        assertTrue(
            "idle connection pool should stay bounded",
            HttpClients.MAX_IDLE_CONNECTIONS in 2..8
        )
        assertTrue(
            "keep-alive should evict idle sockets faster than OkHttp's 5-minute default",
            HttpClients.KEEP_ALIVE_SECONDS in 30L..180L
        )
    }
}
