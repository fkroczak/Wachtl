package de.wachtl.scan.speed

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.ServerSocket
import java.net.SocketException
import kotlin.concurrent.thread
import kotlin.random.Random

/**
 * Prüft die Messung gegen einen eigenen HTTP-Server auf 127.0.0.1.
 *
 * Der Server ist mit Absicht winzig und aus einfachen Sockets gebaut: Im Android-Testpfad
 * steht kein HTTP-Server der Laufzeitumgebung zur Verfügung. Er liefert gebremst
 * Zufallsdaten, damit die Messung lange genug läuft, um die Anlaufzeit zu überspringen –
 * sonst wäre jede Zahl auf einer Schleife im Rechner ohne Aussage.
 */
class SpeedTestTest {

    private lateinit var socket: ServerSocket
    private var port = 0
    @Volatile private var running = true

    @Before
    fun start() {
        socket = ServerSocket(0, 10, java.net.InetAddress.getByName("127.0.0.1"))
        port = socket.localPort
        thread(isDaemon = true) {
            while (running) {
                val client = try { socket.accept() } catch (e: SocketException) { break }
                thread(isDaemon = true) {
                    runCatching {
                        client.use { connection ->
                            // Anfragekopf überlesen, bis die Leerzeile kommt
                            val input = connection.getInputStream()
                            val head = StringBuilder()
                            while (!head.endsWith("\r\n\r\n")) {
                                val byte = input.read()
                                if (byte < 0) return@use
                                head.append(byte.toChar())
                            }
                            val out = connection.getOutputStream()
                            out.write(
                                ("HTTP/1.1 200 OK\r\n" +
                                    "Content-Type: application/octet-stream\r\n" +
                                    "Connection: close\r\n\r\n").toByteArray()
                            )
                            val block = ByteArray(128 * 1024).also { Random.nextBytes(it) }
                            // Rund 2,5 Sekunden senden, in kleinen Häppchen
                            repeat(50) {
                                out.write(block)
                                out.flush()
                                Thread.sleep(50)
                            }
                        }
                    }
                }
            }
        }
    }

    @After
    fun stop() {
        running = false
        runCatching { socket.close() }
    }

    @Test
    fun misstDenDurchsatz() = runBlocking {
        val steps = ArrayList<Double>()
        val result = SpeedTest.download("http://127.0.0.1:$port/daten") { steps.add(it) }
        assertNull("Fehler gemeldet: ${result.error}", result.error)
        assertTrue("Keine Bytes gezählt", result.bytes > 0)
        assertTrue("Keine Zeit gemessen", result.millis > 0)
        assertTrue("Durchsatz ist null", result.mbitPerSecond > 0)
        // Die Rechnung muss zu den gezählten Bytes und der gemessenen Zeit passen.
        val expected = result.bytes * 8.0 / (result.millis / 1000.0) / 1_000_000
        assertEquals(expected, result.mbitPerSecond, 0.01)
        assertTrue("Keine Zwischenwerte für die Kurve", result.steps.isNotEmpty())
    }

    @Test
    fun meldetEinenFehlerStattAbzustuerzen() = runBlocking {
        // Port, auf dem nichts lauscht
        val result = SpeedTest.download("http://127.0.0.1:1/nichts")
        assertNotNull("Kein Fehler gemeldet", result.error)
        assertEquals(0.0, result.mbitPerSecond, 0.0001)
    }

    @Test
    fun misstDieAntwortzeit() = runBlocking {
        val latency = SpeedTest.latency("127.0.0.1", ports = listOf(port), count = 5)
        assertEquals(5, latency.attempts)
        assertEquals(0, latency.lossPercent)
        assertNotNull("Kein Mittelwert", latency.median)
        assertTrue("Antwortzeit unplausibel", latency.median!! >= 0)
        assertNotNull("Keine Schwankung berechnet", latency.jitter)
    }

    @Test
    fun zaehltVerlusteWennNiemandAntwortet() = runBlocking {
        val latency = SpeedTest.latency("127.0.0.1", ports = listOf(1), count = 3)
        assertEquals(100, latency.lossPercent)
        assertNull(latency.median)
    }
}
