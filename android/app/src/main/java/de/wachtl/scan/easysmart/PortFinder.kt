package de.wachtl.scan.easysmart

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Findet den Switch-Port eines Geräts ohne MAC-Tabelle – über die Paketzähler.
 *
 * Ein Switch schickt ein Paket an eine ihm bekannte Adresse nur aus dem einen Port, an dem
 * sie hängt. Die App liest die gesendeten Pakete je Port, misst eine Weile die Grundlast,
 * schickt dann einen kurzen Schwall kleiner UDP-Pakete an das Gerät und liest erneut. Der
 * Port, dessen Zähler um ungefähr so viele Pakete über die Grundlast steigt, ist der Weg
 * zum Gerät.
 *
 * Das ist eine Messung, kein Nachschlagen: Hängt hinter dem Port ein weiterer Switch oder
 * liegt das Gerät in einem anderen Netz (dann läuft der Schwall über den Router), zeigt
 * sie den Port, über den es erreichbar ist. Das sagt das Ergebnis dazu.
 */
object PortFinder {

    data class Result(
        /** Gefundener Port oder null, wenn kein Port eindeutig hervorsticht. */
        val port: Int?,
        val sent: Int,
        /** Zuwachs über die Grundlast je Port (Index 0 = Port 1). */
        val excess: List<Long>,
        val note: String,
    )

    private const val BURST = 1500
    private const val PAYLOAD = 64

    suspend fun locate(targetIp: String, readTx: suspend () -> List<Long>): Result {
        // Vorher einmal ansprechen: Dann ist die ARP-Auflösung erledigt und der Switch
        // hat die Adresse des Geräts aus dessen Antwort gelernt.
        withContext(Dispatchers.IO) {
            runCatching { Socket().use { it.connect(InetSocketAddress(targetIp, 80), 600) } }
            runCatching { InetAddress.getByName(targetIp).isReachable(600) }
        }
        delay(300)

        val t0 = System.nanoTime()
        val c0 = readTx()
        delay(1500)
        val c1 = readTx()
        val t1 = System.nanoTime()
        sendBurst(targetIp)
        val c2 = readTx()
        val t2 = System.nanoTime()
        return evaluate(c0, c1, c2, (t1 - t0) / 1e9, (t2 - t1) / 1e9, BURST)
    }

    /** Die Auswertung, ohne Netz testbar. */
    internal fun evaluate(
        c0: List<Long>, c1: List<Long>, c2: List<Long>,
        baselineSeconds: Double, burstSeconds: Double, sent: Int,
    ): Result {
        val n = minOf(c0.size, c1.size, c2.size)
        if (n == 0) return Result(null, sent, emptyList(), "Die Paketzähler ließen sich nicht lesen.")
        val excess = (0 until n).map { i ->
            val base = (c1[i] - c0[i]).coerceAtLeast(0)
            val rate = if (baselineSeconds > 0) base / baselineSeconds else 0.0
            val during = (c2[i] - c1[i]).coerceAtLeast(0)
            (during - rate * burstSeconds).toLong()
        }
        val order = excess.indices.sortedByDescending { excess[it] }
        val best = order.first()
        val second = order.getOrNull(1)?.let { excess[it] } ?: 0L
        val clear = excess[best] >= sent * 0.4 && excess[best] >= 3 * second.coerceAtLeast(1)
        val note = when {
            clear -> "Port ${best + 1}: +${excess[best]} Pakete über der Grundlast bei $sent gesendeten. " +
                "Hängt dort ein weiterer Switch oder ein Access Point, ist es der Weg zum Gerät."
            excess[best] < sent * 0.1 ->
                "Kein Port hat den Schwall weitergegeben. Das Gerät hängt nicht hinter diesem Switch, " +
                    "liegt in einem anderen Netz oder hat nicht geantwortet."
            else -> "Nicht eindeutig: Port ${best + 1} +${excess[best]}, nächster +$second. " +
                "Bei viel Verkehr im Netz einfach noch einmal suchen."
        }
        return Result(if (clear) best + 1 else null, sent, excess, note)
    }

    private suspend fun sendBurst(targetIp: String) = withContext(Dispatchers.IO) {
        val address = InetAddress.getByName(targetIp)
        val data = ByteArray(PAYLOAD)
        DatagramSocket().use { socket ->
            repeat(BURST) { i ->
                // Port 9 ist "discard": Das Gerät verwirft die Pakete, beim Switch zählen sie.
                runCatching { socket.send(DatagramPacket(data, data.size, address, 9)) }
                if (i % 100 == 99) Thread.sleep(20)
            }
        }
        // Zähler laufen im Switch etwas nach.
        Thread.sleep(800)
    }
}
