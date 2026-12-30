package de.wachtl.scan.wifi

/**
 * Androids Grenze für WLAN-Scans im Vordergrund: etwa vier in zwei Minuten.
 *
 * Statt den fünften Scan von Android ablehnen zu lassen und das als Fehler zu zeigen,
 * rechnet die App selbst aus, wann der nächste erlaubt ist. So steht nicht "abgelehnt"
 * auf dem Schirm, sondern wie lange es noch dauert – und die zuletzt gelesene Liste bleibt.
 */
object ScanBudget {

    const val MAX = 4
    const val WINDOW_MS = 120_000L

    /**
     * Wie lange noch gewartet werden muss, bis ein neuer Scan im Budget liegt.
     *
     * @param times Zeitpunkte der bisherigen Scans (elapsedRealtime, Millisekunden)
     * @param now   jetzt (elapsedRealtime)
     * @return 0, wenn sofort erlaubt, sonst die Wartezeit in Millisekunden
     */
    fun waitMs(times: List<Long>, now: Long): Long {
        val recent = times.filter { now - it in 0 until WINDOW_MS }
        if (recent.size < MAX) return 0
        val oldest = recent.min()
        return (WINDOW_MS - (now - oldest)).coerceAtLeast(0)
    }

    /** Behält nur die Zeitpunkte, die noch im Zeitfenster liegen. */
    fun trim(times: List<Long>, now: Long): List<Long> =
        times.filter { now - it in 0 until WINDOW_MS }
}
