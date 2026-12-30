package de.wachtl.scan.wifi

import android.content.Context
import android.net.wifi.WifiManager
import androidx.compose.ui.graphics.Color
import de.wachtl.scan.ui.W

/** Was sich ohne Standort-Berechtigung über die eigene WLAN-Verbindung sagen lässt. */
data class WifiInfoSnapshot(
    val ssid: String,
    val rssi: Int,
    val linkMbps: Int,
    val freqMhz: Int,
) {
    val band: String get() = when {
        freqMhz >= 5925 -> "6 GHz"
        freqMhz >= 4900 -> "5 GHz"
        else -> "2,4 GHz"
    }

    /** Kanalnummer aus der Frequenz. */
    val channel: Int get() = when {
        freqMhz == 2484 -> 14
        freqMhz in 2412..2472 -> (freqMhz - 2407) / 5
        freqMhz in 5160..5885 -> (freqMhz - 5000) / 5
        freqMhz >= 5955 -> (freqMhz - 5950) / 5
        else -> 0
    }

    val standard: String get() = if (linkMbps >= 400) "WiFi 6 oder neuer" else "WiFi 5 oder älter"

    val signalText: String get() = when {
        rssi >= -60 -> "sehr gut"
        rssi >= -70 -> "gut"
        rssi >= -80 -> "schwach – Abdeckung prüfen"
        else -> "sehr schwach"
    }

    val signalFg: Color get() = when {
        rssi >= -70 -> W.Ok
        rssi >= -80 -> Color(0xFFA8690A)
        else -> W.Bad
    }

    val signalBg: Color get() = when {
        rssi >= -70 -> W.OkBg
        rssi >= -80 -> W.WarnBg
        else -> W.BadBg
    }

    companion object {
        @Suppress("DEPRECATION")
        fun read(context: Context): WifiInfoSnapshot? {
            val wm = context.applicationContext.getSystemService(WifiManager::class.java) ?: return null
            val info = wm.connectionInfo ?: return null
            if (info.networkId == -1 && info.frequency <= 0) return null
            // Ohne Standort-Berechtigung liefert Android hier <unknown ssid>.
            val raw = info.ssid?.trim('"').orEmpty()
            val ssid = if (raw.isBlank() || raw.contains("unknown", true)) "Verbundenes WLAN" else raw
            return WifiInfoSnapshot(ssid, info.rssi, info.linkSpeed, info.frequency)
        }
    }
}
