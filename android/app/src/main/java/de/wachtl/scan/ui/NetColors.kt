package de.wachtl.scan.ui

import androidx.compose.ui.graphics.Color
import de.wachtl.scan.wifi.Ap

/**
 * Eine Farbe je Funknetz, gleich im Spektrum und in der Liste.
 *
 * Das verbundene Netz ist immer blau, damit man es sofort findet. Fremde Netze bekommen
 * kräftige, gut unterscheidbare Farben – Grau auf Grau ist im Spektrum nicht zu lesen.
 * Die Reihenfolge richtet sich nach der Empfangsstärke, damit die lautesten Nachbarn die
 * deutlichsten Farben bekommen. Versteckte Netze bleiben grau.
 */
object NetColors {

    val Own = Color(0xFF0060E0)
    val Hidden = Color(0xFF8A9099)

    private val PALETTE = listOf(
        Color(0xFFE8590C), // orange
        Color(0xFF0CA678), // grün
        Color(0xFF9C36B5), // violett
        Color(0xFFD6336C), // pink
        Color(0xFF1098AD), // türkis
        Color(0xFFF59F00), // gelb
        Color(0xFF5C940D), // oliv
        Color(0xFF7048E8), // indigo
        Color(0xFFC92A2A), // rot
        Color(0xFF087F5B), // tannengrün
    )

    /** SSID → Farbe für alle Netze in [aps]. */
    fun of(aps: List<Ap>, ownSsid: String?): Map<String, Color> {
        val order = aps.filter { !it.isHidden && it.ssid != ownSsid }
            .groupBy { it.ssid }
            .mapValues { (_, list) -> list.maxOf { it.rssi } }
            .entries.sortedByDescending { it.value }
            .map { it.key }
        val out = HashMap<String, Color>()
        order.forEachIndexed { i, ssid -> out[ssid] = PALETTE[i % PALETTE.size] }
        if (ownSsid != null) out[ownSsid] = Own
        out[""] = Hidden
        return out
    }
}
