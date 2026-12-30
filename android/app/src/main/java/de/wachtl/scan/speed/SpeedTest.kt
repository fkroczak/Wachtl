package de.wachtl.scan.speed

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import kotlin.random.Random
import kotlin.system.measureTimeMillis

/**
 * Misst Antwortzeit, Schwankung, Verlust und Durchsatz.
 *
 * Android lässt eine App keine ICMP-Pakete senden. Gemessen wird deshalb die Zeit, die ein
 * TCP-Verbindungsaufbau braucht. Das ist etwas mehr als ein Ping, weil der Gegenüber die
 * Verbindung annehmen muss – als Vergleichswert über die Zeit und zwischen Strecken taugt
 * es trotzdem, und die Anzeige nennt es beim Namen.
 */
object SpeedTest {

    /** Vorgabe für den Internet-Durchsatz. Lässt sich in der App ändern. */
    const val DEFAULT_DOWNLOAD = "https://speed.cloudflare.com/__down?bytes=50000000"
    const val DEFAULT_UPLOAD = "https://speed.cloudflare.com/__up"

    private const val CONNECT_TIMEOUT_MS = 2500
    private const val READ_TIMEOUT_MS = 5000

    /** So lange wird höchstens geladen, je Richtung. */
    private const val TRANSFER_MS = 8000L

    /** Die erste Sekunde zählt nicht: Fenstergröße und Funkrate pendeln sich erst ein. */
    private const val WARMUP_MS = 1000L

    /**
     * Antwortzeit über wiederholte TCP-Verbindungen.
     *
     * @param ports Ports, die der Reihe nach versucht werden, bis einer annimmt
     */
    suspend fun latency(
        host: String,
        ports: List<Int> = listOf(443, 80, 22, 53),
        count: Int = 10,
        onStep: (Int) -> Unit = {},
    ): Latency = withContext(Dispatchers.IO) {
        val port = ports.firstOrNull { probe(host, it) }
            ?: return@withContext Latency(emptyList(), count, count)
        val samples = ArrayList<Int>()
        var lost = 0
        repeat(count) { index ->
            onStep(index + 1)
            val start = System.nanoTime()
            val ok = probe(host, port)
            val ms = ((System.nanoTime() - start) / 1_000_000).toInt()
            if (ok) samples.add(ms) else lost++
        }
        Latency(samples, lost, count)
    }

    private fun probe(host: String, port: Int): Boolean = runCatching {
        Socket().use {
            it.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            true
        }
    }.getOrDefault(false)

    /** Wie lange eine Namensauflösung dauert. Langsames DNS fällt im Alltag als Stocken auf. */
    suspend fun dns(names: List<String> = listOf("www.example.com", "www.wikipedia.org")): Int? =
        withContext(Dispatchers.IO) {
            val times = names.mapNotNull { name ->
                runCatching {
                    measureTimeMillis { InetAddress.getAllByName(name) }.toInt()
                }.getOrNull()
            }
            if (times.isEmpty()) null else times.min()
        }

    /** Lädt von [url] und misst den Durchsatz. */
    suspend fun download(url: String, onStep: (Double) -> Unit = {}): Throughput =
        withContext(Dispatchers.IO) {
            runCatching {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                    // Kein Zwischenspeicher: sonst misst man die Festplatte statt die Leitung.
                    useCaches = false
                    setRequestProperty("Cache-Control", "no-store")
                }
                connection.inputStream.use { stream -> measure(stream, onStep) }
            }.getOrElse { e ->
                Throughput(0.0, 0, 0, emptyList(), e.message ?: "Download nicht möglich")
            }
        }

    private fun measure(stream: InputStream, onStep: (Double) -> Unit): Throughput {
        val buffer = ByteArray(64 * 1024)
        val started = System.nanoTime()
        var counted = 0L
        var countingFrom = -1L
        val steps = ArrayList<Double>()
        var lastStep = System.nanoTime()
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            val now = System.nanoTime()
            val elapsed = (now - started) / 1_000_000
            if (elapsed < WARMUP_MS) continue
            if (countingFrom < 0) countingFrom = now
            counted += read
            if (now - lastStep > 500_000_000L) {
                val seconds = (now - countingFrom) / 1_000_000_000.0
                lastStep = now
                // Nur melden, wenn wirklich Zeit vergangen ist: sonst stuende hier eine
                // Division durch null und ein Zwischenwert ohne Aussage.
                if (seconds > 0) {
                    val mbit = counted * 8 / seconds / 1_000_000
                    steps.add(mbit)
                    onStep(mbit)
                }
            }
            if (elapsed > TRANSFER_MS + WARMUP_MS) break
        }
        val millis = if (countingFrom < 0) 0L else (System.nanoTime() - countingFrom) / 1_000_000
        val mbit = if (millis <= 0) 0.0 else counted * 8.0 / (millis / 1000.0) / 1_000_000
        return Throughput(mbit, counted, millis, steps)
    }

    /** Schickt Zufallsdaten an [url] und misst den Durchsatz in die Gegenrichtung. */
    suspend fun upload(url: String, onStep: (Double) -> Unit = {}): Throughput =
        withContext(Dispatchers.IO) {
            runCatching {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "POST"
                    doOutput = true
                    useCaches = false
                    setChunkedStreamingMode(64 * 1024)
                    setRequestProperty("Content-Type", "application/octet-stream")
                }
                val block = ByteArray(64 * 1024).also { Random.nextBytes(it) }
                val started = System.nanoTime()
                var sent = 0L
                var countingFrom = -1L
                val steps = ArrayList<Double>()
                var lastStep = System.nanoTime()
                connection.outputStream.use { out ->
                    while (true) {
                        out.write(block)
                        val now = System.nanoTime()
                        val elapsed = (now - started) / 1_000_000
                        if (elapsed < WARMUP_MS) continue
                        if (countingFrom < 0) countingFrom = now
                        sent += block.size
                        if (now - lastStep > 500_000_000L) {
                            val seconds = (now - countingFrom) / 1_000_000_000.0
                            lastStep = now
                            // Nur melden, wenn wirklich Zeit vergangen ist: sonst stuende hier eine
                            // Division durch null und ein Zwischenwert ohne Aussage.
                            if (seconds > 0) {
                                val mbit = sent * 8 / seconds / 1_000_000
                                steps.add(mbit)
                                onStep(mbit)
                            }
                        }
                        if (elapsed > TRANSFER_MS + WARMUP_MS) break
                    }
                }
                // Antwort abholen, sonst bricht die Gegenstelle die Messung ab.
                runCatching { connection.responseCode }
                val millis = if (countingFrom < 0) 0L
                else (System.nanoTime() - countingFrom) / 1_000_000
                val mbit = if (millis <= 0) 0.0 else sent * 8.0 / (millis / 1000.0) / 1_000_000
                Throughput(mbit, sent, millis, steps)
            }.getOrElse { e ->
                Throughput(0.0, 0, 0, emptyList(), e.message ?: "Upload nicht möglich")
            }
        }
}
