package de.wachtl.scan.speed

import kotlin.math.abs
import kotlin.math.roundToInt

/** Wogegen gemessen wird. */
enum class SpeedTargetKind(val label: String) {
    Gateway("Gateway"),
    Internet("Internet"),
    Custom("Eigene Datei"),
    Host("Eigenes Ziel"),
}

/** Antwortzeiten einer Strecke. */
data class Latency(
    val samples: List<Int>,
    val lostCount: Int,
    val attempts: Int,
    /** Wie gemessen wurde, etwa "TCP-Port 443" – oder warum nicht. */
    val via: String? = null,
) {
    val median: Int? get() = samples.sorted().getOrNull(samples.size / 2)
    val best: Int? get() = samples.minOrNull()
    val worst: Int? get() = samples.maxOrNull()

    /** Schwankung: mittlerer Abstand aufeinanderfolgender Messwerte, wie bei RFC 3550. */
    val jitter: Int? get() {
        if (samples.size < 2) return null
        val diffs = samples.zipWithNext { a, b -> abs(b - a) }
        return (diffs.sum().toDouble() / diffs.size).roundToInt()
    }

    val lossPercent: Int get() = if (attempts == 0) 0 else lostCount * 100 / attempts
}

/** Ein Durchsatzwert mit dem Verlauf, aus dem er entstanden ist. */
data class Throughput(
    val mbitPerSecond: Double,
    val bytes: Long,
    val millis: Long,
    /** Zwischenwerte je Abschnitt, für die Kurve. */
    val steps: List<Double>,
    val error: String? = null,
)

/**
 * Geschätzte Sprachqualität nach dem vereinfachten E-Modell (ITU-T G.107).
 *
 * Das ist eine Schätzung aus Laufzeit, Schwankung und Verlust, kein gemessener Anruf.
 * Sie sagt, ob eine Telefonanlage über diese Strecke brauchbar läuft – mehr nicht.
 */
object Mos {
    fun of(latency: Latency): Double? {
        val rtt = latency.median ?: return null
        val jitter = latency.jitter ?: 0
        // Einweg-Laufzeit plus Puffer für die Entzerrung der Schwankung
        val effective = rtt / 2.0 + jitter * 2.0 + 10.0
        var r = if (effective < 160) 93.2 - effective / 40.0
        else 93.2 - (effective - 120) / 10.0
        r -= latency.lossPercent * 2.5
        r = r.coerceIn(0.0, 93.2)
        val mos = 1 + 0.035 * r + r * (r - 60) * (100 - r) * 7.0e-6
        return mos.coerceIn(1.0, 4.5)
    }

    fun label(mos: Double): String = when {
        mos >= 4.3 -> "sehr gut"
        mos >= 4.0 -> "gut"
        mos >= 3.6 -> "brauchbar"
        mos >= 3.1 -> "hörbar schlechter"
        else -> "nicht brauchbar"
    }
}

/** Das Ergebnis eines Laufs. */
data class SpeedResult(
    val target: SpeedTargetKind,
    val targetLabel: String,
    val latency: Latency?,
    val dnsMillis: Int?,
    val download: Throughput?,
    val upload: Throughput?,
    val at: Long = System.currentTimeMillis(),
) {
    val mos: Double? get() = latency?.let { Mos.of(it) }
}

/** Was gerade läuft. */
data class SpeedState(
    val running: Boolean = false,
    val step: String? = null,
    val partial: SpeedResult? = null,
    val history: List<SpeedResult> = emptyList(),
    val error: String? = null,
)
