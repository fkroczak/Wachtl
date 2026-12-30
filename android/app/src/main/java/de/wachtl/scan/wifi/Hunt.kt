package de.wachtl.scan.wifi

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Der Access Point, der gesucht wird. */
data class HuntTarget(
    val bssid: String,
    val ssid: String,
    val band: String,
    val channel: Int,
    /** Der AP, mit dem das Handy verbunden ist: dafür geht die schnelle Messung. */
    val connected: Boolean,
) {
    val label: String get() = ssid.ifBlank { "verstecktes Netz" }

    val detail: String get() = buildString {
        if (bssid.isNotBlank()) append("…").append(bssid.takeLast(8)).append(" · ")
        append(band)
        if (channel > 0) append(" · Kanal ").append(channel)
    }
}

/** Was in welchem Schritt der Suche gerade läuft. */
enum class HuntMode { Track, Calibrate, Sweep }

/**
 * Laufende Suche.
 *
 * @param samples Messwerte in dBm, der neueste zuletzt
 * @param best stärkster Wert seit dem Zurücksetzen
 * @param noiseDb gemessene eigene Streuung aus der Nullmessung
 * @param sweep bester Messwert je 15-Grad-Sektor der Rundumdrehung
 * @param heading aktuelle Blickrichtung in Grad
 * @param bearing gefundene Richtung zum Access Point in Grad
 */
data class HuntState(
    val target: HuntTarget? = null,
    val mode: HuntMode = HuntMode.Track,
    val samples: List<Int> = emptyList(),
    val best: Int? = null,
    val throttled: Boolean = false,
    val lost: Boolean = false,
    val noiseDb: Int? = null,
    val calibrationSamples: Int = 0,
    val sweep: Map<Int, Int> = emptyMap(),
    val heading: Float? = null,
    val bearing: Float? = null,
    val hasCompass: Boolean = true,
) {
    val current: Int? get() = samples.lastOrNull()

    /**
     * Ab wie viel dB eine Änderung als echte Bewegung gilt.
     *
     * Hand und Körper allein verschieben den Wert um mehrere dB. Deshalb kommt die
     * Schwelle aus der Nullmessung und nicht aus einer festen Zahl; ohne Nullmessung
     * gilt ein vorsichtiger Standardwert.
     */
    val thresholdDb: Int get() = (noiseDb ?: DEFAULT_NOISE_DB).coerceIn(3, 12)

    /** Veränderung in dB: Median der letzten drei Werte gegen den der drei davor. */
    val trendDb: Int? get() {
        if (samples.size < 4) return null
        val recent = samples.takeLast(3)
        val before = samples.dropLast(3).takeLast(3)
        if (before.isEmpty()) return null
        return median(recent) - median(before)
    }

    /** Streuung der letzten Messwerte – zeigt, wie unruhig die Lage gerade ist. */
    val spreadDb: Int? get() {
        val window = samples.takeLast(10)
        if (window.size < 4) return null
        return window.max() - window.min()
    }

    /** Wie viel von der Rundumdrehung schon abgedeckt ist, 0 bis 1. */
    val sweepCoverage: Float get() = sweep.size / SECTORS.toFloat()

    /** Unterschied zwischen bester und schlechtester Richtung. Darunter ist nichts erkennbar. */
    val sweepDepth: Int? get() =
        if (sweep.size < SECTORS / 2) null else sweep.values.max() - sweep.values.min()

    /** Die Richtung gilt erst als gefunden, wenn sie deutlicher ist als die eigene Streuung. */
    val bearingIsClear: Boolean get() {
        val depth = sweepDepth ?: return false
        return depth >= thresholdDb + 2
    }

    private fun median(values: List<Int>): Int = values.sorted()[values.size / 2]

    companion object {
        /** Ohne Nullmessung: Hand und Körper verschieben den Wert typisch um diesen Betrag. */
        const val DEFAULT_NOISE_DB = 6

        /** So viele Messwerte hält die Kurve. */
        const val WINDOW = 60

        /** Die Rundumdrehung wird in so viele Sektoren geteilt, also je 15 Grad. */
        const val SECTORS = 24

        /** So viele Messwerte braucht die Nullmessung. */
        const val CALIBRATION_SAMPLES = 10

        fun sectorOf(heading: Float): Int =
            (((heading % 360f) + 360f) % 360f / (360f / SECTORS)).toInt().coerceIn(0, SECTORS - 1)

        fun sectorCenter(sector: Int): Float = sector * (360f / SECTORS) + (360f / SECTORS) / 2f

        /**
         * Richtung aus der Rundumdrehung: Mittel über alle Sektoren, die nahe am Höchstwert
         * liegen. Gemittelt wird über Sinus und Kosinus, damit der Übergang von 359 auf 0 Grad
         * nicht in die Mitte zeigt.
         */
        fun bearingFrom(sweep: Map<Int, Int>, withinDb: Int = 3): Float? {
            if (sweep.size < SECTORS / 2) return null
            val best = sweep.values.max()
            val chosen = sweep.filterValues { it >= best - withinDb }
            if (chosen.isEmpty()) return null
            var x = 0.0
            var y = 0.0
            chosen.forEach { (sector, rssi) ->
                val weight = (rssi - (sweep.values.min() - 1)).toDouble()
                val radians = Math.toRadians(sectorCenter(sector).toDouble())
                x += cos(radians) * weight
                y += sin(radians) * weight
            }
            if (abs(x) < 1e-6 && abs(y) < 1e-6) return null
            return ((Math.toDegrees(kotlin.math.atan2(y, x)).toFloat() + 360f) % 360f)
        }
    }
}
