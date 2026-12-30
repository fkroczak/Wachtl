package de.wachtl.scan.wifi

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat

/**
 * Liest die WLAN-Scan-Ergebnisse von Android.
 *
 * Android begrenzt aktive Scans im Vordergrund auf vier in zwei Minuten. Die Liste, die das
 * System zuletzt gefüllt hat, lässt sich dagegen jederzeit lesen – darum zuerst lesen und
 * nur bei Bedarf einen neuen Scan anstoßen.
 */
object WifiScanner {

    /**
     * Berechtigungen, die für Scan-Ergebnisse nötig sind.
     *
     * Ab Android 13 reicht NEARBY_WIFI_DEVICES. Davor hängt es am Standort: Beide Stufen werden
     * angefragt, weil das System sonst keine Wahl zwischen genau und ungefähr anbieten kann.
     */
    fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        }

    /**
     * Ob die Liste der Funknetze gelesen werden darf.
     *
     * Ab Android 10 gibt das System die Liste nur mit der genauen Standortberechtigung heraus;
     * die ungefähre allein genügt dort nicht und liefert eine leere Liste.
     */
    fun hasPermission(context: Context): Boolean = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
            granted(context, Manifest.permission.NEARBY_WIFI_DEVICES)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
            granted(context, Manifest.permission.ACCESS_FINE_LOCATION)
        else ->
            granted(context, Manifest.permission.ACCESS_FINE_LOCATION) ||
                granted(context, Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    private fun granted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** Zuletzt bekannte Umgebung. Leer, wenn die Berechtigung fehlt. */
    fun lastResults(context: Context): List<Ap> =
        raw(context).map { it.toAp() }

    /**
     * Wie alt der jüngste Messwert ist, in Millisekunden. Bleibt der Wert trotz [requestScan]
     * stehen, drosselt Android die Scans. null, wenn nichts gemessen wurde.
     */
    fun lastScanAgeMs(context: Context): Long? {
        val newest = raw(context).maxOfOrNull { it.timestamp } ?: return null
        return SystemClock.elapsedRealtime() - newest / 1000
    }

    /** Stößt einen neuen Scan an. Android darf das ablehnen; dann bleiben die alten Werte stehen. */
    @Suppress("DEPRECATION", "MissingPermission")
    fun requestScan(context: Context): Boolean {
        if (!hasPermission(context)) return false
        val wm = context.applicationContext.getSystemService(WifiManager::class.java) ?: return false
        return runCatching { wm.startScan() }.getOrDefault(false)
    }

    @Suppress("MissingPermission")
    private fun raw(context: Context): List<ScanResult> {
        if (!hasPermission(context)) return emptyList()
        val wm = context.applicationContext.getSystemService(WifiManager::class.java) ?: return emptyList()
        return runCatching { wm.scanResults }.getOrDefault(emptyList())
    }

    private fun ScanResult.toAp(): Ap {
        val name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) wifiSsid?.toString()?.trim('"').orEmpty()
        else @Suppress("DEPRECATION") SSID.orEmpty()
        return Ap(
            ssid = name,
            bssid = BSSID.orEmpty(),
            freqMhz = frequency,
            rssi = level,
            widthMhz = when (channelWidth) {
                ScanResult.CHANNEL_WIDTH_20MHZ -> 20
                ScanResult.CHANNEL_WIDTH_40MHZ -> 40
                ScanResult.CHANNEL_WIDTH_80MHZ -> 80
                ScanResult.CHANNEL_WIDTH_160MHZ -> 160
                ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
                else -> 20
            },
            capabilities = capabilities.orEmpty(),
        )
    }
}
