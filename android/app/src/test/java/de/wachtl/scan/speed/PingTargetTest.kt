package de.wachtl.scan.speed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking

class PingTargetTest {

    @Test
    fun zielOhnePort() = assertEquals("192.168.1.10" to null, SpeedTest.parseTarget("192.168.1.10"))

    @Test
    fun zielMitPort() = assertEquals("nas" to 5001, SpeedTest.parseTarget("nas:5001"))

    @Test
    fun urlWirdAufHostGekuerzt() =
        assertEquals("router.local" to 8443, SpeedTest.parseTarget("https://router.local:8443/login"))

    @Test
    fun ipv6MitUndOhnePort() {
        assertEquals("fe80::1" to null, SpeedTest.parseTarget("fe80::1"))
        assertEquals("fe80::1" to 443, SpeedTest.parseTarget("[fe80::1]:443"))
    }

    @Test
    fun pingtEinenOffenenPort() = runBlocking {
        val server = ServerSocket(0)
        thread(isDaemon = true) { runCatching { while (true) server.accept().close() } }
        val latency = SpeedTest.ping("127.0.0.1:${server.localPort}", count = 3)
        server.close()
        assertEquals(3, latency.samples.size)
        assertTrue(latency.via!!.contains("${server.localPort}"))
    }
}
