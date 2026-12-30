package de.wachtl.scan.wifi

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Liest die WLAN-Scan-Ergebnisse von Android.
 *
 * Android begrenzt aktive Scans im Vordergrund auf vier in zwei Minuten. Die Liste, die das
 * System zuletzt gefüllt hat, lässt sich dagegen jederzeit lesen – darum zuerst lesen und
 * nur bei Bedarf einen neuen Scan anstoßen.
 */
object WifiScanner {

    /** Warum die Liste der Funknetze leer bleibt. */
    enum class Blocker(val title: String, val text: String) {
        Permission(
            "Berechtigung fehlt",
            "Android gibt die Liste der Funknetze und den Namen des verbundenen Netzes nur " +
                "frei, wenn die App auf den Standort zugreifen darf; ab Android 13 kommt die " +
                "Freigabe für Geräte in der Nähe dazu. Die App ermittelt damit keinen " +
                "Aufenthaltsort, sie liest nur, welche Access Points zu hören sind.",
        ),
        LocationOff(
            "Standortdienste sind aus",
            "Auch mit erteilter Berechtigung liefert Android die Liste der Funknetze nur, " +
                "wenn die Standortdienste des Geräts eingeschaltet sind. Das ist eine " +
                "Systemeinstellung, die die App nicht setzen kann.",
        ),
        WifiOff(
            "WLAN ist aus",
            "Schalte das WLAN ein. Ohne eingeschaltetes Funkmodul kann Android nicht scannen.",
        ),
    }

    /**
     * Berechtigungen, die für Scan-Ergebnisse nötig sind.
     *
     * Ab Android 13 reicht NEARBY_WIFI_DEVICES. Davor hängt es am Standort: Beide Stufen
     * werden angefragt, weil das System sonst keine Wahl zwischen genau und ungefähr
     * anbieten kann.
     */
    fun requiredPermissions(): Array<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
    }.toTypedArray()

    /**
     * Ob die Liste der Funknetze gelesen werden darf.
     *
     * Ab Android 10 gibt das System die Liste nur mit der genauen Standortberechtigung
     * heraus; die ungefähre allein genügt dort nicht und liefert eine leere Liste.
     */
    fun hasPermission(context: Context): Boolean =
        granted(context, Manifest.permission.ACCESS_FINE_LOCATION)

    /** Ab Android 13 zusaetzlich noetig, damit das System den Scan ueberhaupt ausfuehrt. */
    fun hasNearby(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            granted(context, Manifest.permission.NEARBY_WIFI_DEVICES)

    /** Ob die Standortdienste des Geräts eingeschaltet sind. */
    fun locationEnabled(context: Context): Boolean {
        val manager = context.getSystemService(LocationManager::class.java) ?: return true
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) manager.isLocationEnabled
            else manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ||
                manager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        }.getOrDefault(true)
    }

    fun wifiEnabled(context: Context): Boolean {
        val wm = context.applicationContext.getSystemService(WifiManager::class.java) ?: return true
        return runCatching { wm.isWifiEnabled }.getOrDefault(true)
    }

    /**
     * Was einem Scan gerade im Weg steht, oder null wenn nichts.
     *
     * Lieber genau sagen, warum nichts kommt, als eine leere Liste zeigen – sonst sucht
     * der Consultant den Fehler im Netz statt in den Einstellungen des Handys.
     */
    fun blocker(context: Context): Blocker? = when {
        !hasPermission(context) || !hasNearby(context) -> Blocker.Permission
        !wifiEnabled(context) -> Blocker.WifiOff
        // Ohne eingeschaltete Standortdienste liefert Android die Liste auch mit erteilter
        // Berechtigung leer.
        !locationEnabled(context) -> Blocker.LocationOff
        else -> null
    }

    /** Was gerade gilt - damit eine leere Liste nicht ohne Erklaerung dasteht. */
    data class Diagnosis(
        val fineLocation: Boolean,
        val nearbyDevices: Boolean,
        val locationServices: Boolean,
        val wifiOn: Boolean,
        val results: Int,
        val ageMs: Long?,
        val ssidReadable: Boolean,
    )

    fun diagnose(context: Context): Diagnosis {
        val results = lastResults(context)
        return Diagnosis(
            fineLocation = granted(context, Manifest.permission.ACCESS_FINE_LOCATION),
            nearbyDevices = hasNearby(context),
            locationServices = locationEnabled(context),
            wifiOn = wifiEnabled(context),
            results = results.size,
            ageMs = lastScanAgeMs(context),
            ssidReadable = results.any { it.ssid.isNotBlank() },
        )
    }

    /** Zuletzt bekannte Umgebung. Leer, wenn die Berechtigung fehlt. */
    fun lastResults(context: Context): List<Ap> = raw(context).map { it.toAp() }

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

    /**
     * Meldet sich, sobald Android neue Scan-Ergebnisse hat.
     *
     * Besser als eine feste Wartezeit: Ein Scan kann zwei Sekunden dauern oder zehn, und
     * wenn Android ihn ablehnt, kommt gar nichts – dann bleibt die Anzeige wenigstens ehrlich.
     */
    fun scanResults(context: Context): Flow<List<Ap>> = callbackFlow {
        val app = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                trySend(lastResults(app))
            }
        }
        val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            app.registerReceiver(receiver, filter)
        }
        trySend(lastResults(app))
        awaitClose { runCatching { app.unregisterReceiver(receiver) } }
    }

    private fun granted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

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
