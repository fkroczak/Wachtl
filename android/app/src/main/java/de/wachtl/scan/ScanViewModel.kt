package de.wachtl.scan

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.wachtl.scan.model.ScanState
import de.wachtl.scan.scan.LanScanner
import de.wachtl.scan.wifi.Ap
import de.wachtl.scan.wifi.HuntState
import de.wachtl.scan.wifi.HuntTarget
import de.wachtl.scan.wifi.WifiInfoSnapshot
import de.wachtl.scan.wifi.WifiScanner
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Was die Oberfläche über das WLAN weiß. */
data class WifiState(
    val info: WifiInfoSnapshot? = null,
    val aps: List<Ap> = emptyList(),
    val hasPermission: Boolean = false,
)

class ScanViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow<ScanState>(ScanState.Idle)
    val state: StateFlow<ScanState> = _state.asStateFlow()

    private val _wifi = MutableStateFlow(WifiState())
    val wifi: StateFlow<WifiState> = _wifi.asStateFlow()

    private val _hunt = MutableStateFlow(HuntState())
    val hunt: StateFlow<HuntState> = _hunt.asStateFlow()

    private var job: Job? = null
    private var huntJob: Job? = null

    fun subnetLabel(): String =
        LanScanner.ownSubnet(getApplication())?.cidr ?: "kein IPv4-Netz"

    // ------------------------------------------------------------------ LAN
    fun scan() {
        if (job?.isActive == true) return
        val subnet = LanScanner.ownSubnet(getApplication())
        if (subnet == null) {
            _state.value = ScanState.Failed(
                "Das Handy hängt in keinem IPv4-Netz. WLAN verbinden und erneut versuchen."
            )
            return
        }
        job = viewModelScope.launch {
            val started = System.currentTimeMillis()
            _state.value = ScanState.Running(0, 254, 0)
            runCatching {
                LanScanner.scan(subnet) { done, total, found ->
                    _state.value = ScanState.Running(done, total, found)
                }
            }.onSuccess { devices ->
                val secs = ((System.currentTimeMillis() - started) / 1000).toInt()
                _state.value = ScanState.Done(devices, subnet.cidr, secs)
            }.onFailure { e ->
                _state.value = ScanState.Failed(e.message ?: "Scan fehlgeschlagen")
            }
        }
    }

    // ------------------------------------------------------------------ WLAN
    /** Liest den aktuellen Stand, ohne einen neuen Scan anzustoßen. */
    fun refreshWifi() {
        val ctx = getApplication<Application>()
        _wifi.value = WifiState(
            info = WifiInfoSnapshot.read(ctx),
            aps = WifiScanner.lastResults(ctx),
            hasPermission = WifiScanner.hasPermission(ctx),
        )
    }

    /**
     * Stößt einen WLAN-Scan an und liest kurz darauf nach.
     * Android erlaubt im Vordergrund nur etwa vier Scans in zwei Minuten; lehnt das System ab,
     * bleiben die zuletzt bekannten Werte stehen.
     */
    fun scanWifi() {
        viewModelScope.launch {
            WifiScanner.requestScan(getApplication())
            delay(3000)
            refreshWifi()
        }
    }

    // ------------------------------------------------------------------ Orten
    /**
     * Misst die Empfangsstärke eines Access Points fortlaufend.
     *
     * Beim verbundenen AP geht das etwa im Sekundentakt, weil die eigene Verbindung
     * nicht gedrosselt wird. Für jeden anderen AP braucht es einen vollen Scan, und den
     * begrenzt Android – dann steht die Anzeige zeitweise still.
     */
    fun startHunt(target: HuntTarget) {
        huntJob?.cancel()
        _hunt.value = HuntState(target = target)
        huntJob = viewModelScope.launch {
            var misses = 0
            while (true) {
                val ctx = getApplication<Application>()
                val rssi = if (target.connected) {
                    WifiInfoSnapshot.read(ctx)?.rssi
                } else {
                    WifiScanner.requestScan(ctx)
                    WifiScanner.lastResults(ctx)
                        .firstOrNull { it.bssid.equals(target.bssid, ignoreCase = true) }?.rssi
                }
                if (rssi == null) misses++ else misses = 0
                val lost = misses >= 3
                val stale = !target.connected &&
                    (WifiScanner.lastScanAgeMs(ctx) ?: 0L) > 12_000L
                _hunt.update { s ->
                    if (rssi == null) {
                        s.copy(throttled = stale, lost = lost)
                    } else {
                        s.copy(
                            samples = (s.samples + rssi).takeLast(HuntState.WINDOW),
                            best = maxOf(s.best ?: rssi, rssi),
                            throttled = stale,
                            lost = false,
                        )
                    }
                }
                delay(if (target.connected) 1000L else 1500L)
            }
        }
    }

    fun resetHunt() {
        _hunt.update { it.copy(samples = emptyList(), best = null, lost = false) }
    }

    fun stopHunt() {
        huntJob?.cancel()
        huntJob = null
        _hunt.value = HuntState()
    }
}
