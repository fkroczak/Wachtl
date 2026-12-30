package de.wachtl.scan.wifi

/** Der Access Point, der gesucht wird. */
data class HuntTarget(
    val bssid: String,
    val ssid: String,
    val band: String,
    val channel: Int,
    /** Der AP, mit dem das Handy verbunden ist: dafür geht die schnelle Messung. */
    val connected: Boolean,
)

/**
 * Laufende Suche.
 *
 * @param samples Messwerte in dBm, der neueste zuletzt
 * @param best stärkster Wert seit dem Zurücksetzen
 * @param throttled Android hat den letzten Scan abgelehnt, die Werte stehen still
 */
data class HuntState(
    val target: HuntTarget? = null,
    val samples: List<Int> = emptyList(),
    val best: Int? = null,
    val throttled: Boolean = false,
    val lost: Boolean = false,
) {
    val current: Int? get() = samples.lastOrNull()

    /**
     * Veränderung in dB: die letzten drei Werte gegen die drei davor. Positiv heißt wärmer.
     * Einzelwerte schwanken um mehrere dB, deshalb der Median statt des letzten Werts.
     */
    val trendDb: Int? get() {
        if (samples.size < 4) return null
        val recent = samples.takeLast(3)
        val before = samples.dropLast(3).takeLast(3)
        if (before.isEmpty()) return null
        return median(recent) - median(before)
    }

    private fun median(values: List<Int>): Int =
        values.sorted()[values.size / 2]

    companion object {
        /** Unter dieser Änderung ist es Rauschen, keine Bewegung. */
        const val NOISE_DB = 3
        /** So viele Messwerte hält die Kurve. */
        const val WINDOW = 60
    }
}
