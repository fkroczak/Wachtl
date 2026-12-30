package de.wachtl.scan

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.wachtl.scan.model.DeviceKind
import de.wachtl.scan.model.ScanState
import de.wachtl.scan.model.TopologyState
import de.wachtl.scan.scan.LanScanner
import de.wachtl.scan.scan.Snmp
import de.wachtl.scan.scan.TopologyReader
import de.wachtl.scan.wifi.Ap
import de.wachtl.scan.wifi.Heading
import de.wachtl.scan.wifi.HuntMode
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
    /** Warum keine Funknetze zu sehen sind, oder null wenn nichts im Weg steht. */
    val blocker: WifiScanner.Blocker? = null,
    /** Wie alt der jüngste Messwert ist. */
    val ageMs: Long? = null,
    /** Was gerade gilt – wird gezeigt, wenn die Liste leer bleibt. */
    val diagnosis: WifiScanner.Diagnosis? = null,
    val scanning: Boolean = false,
)

class ScanViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow<ScanState>(ScanState.Idle)
    val state: StateFlow<ScanState> = _state.asStateFlow()

    private val _wifi = MutableStateFlow(WifiState())
    val wifi: StateFlow<WifiState> = _wifi.asStateFlow()

    private val _hunt = MutableStateFlow(HuntState())
    val hunt: StateFlow<HuntState> = _hunt.asStateFlow()

    /** SNMP-Communities, mit denen der Scan es versucht. Nur im Speicher, nie abgelegt. */
    private val _communities = MutableStateFlow(Snmp.DEFAULT_COMMUNITIES)
    val communities: StateFlow<List<String>> = _communities.asStateFlow()

    /** Kurze Rückmeldung, dass eine Aktion ausgeführt wurde. */
    private val _note = MutableStateFlow<String?>(null)
    val note: StateFlow<String?> = _note.asStateFlow()

    private val _topology = MutableStateFlow(TopologyState())
    val topology: StateFlow<TopologyState> = _topology.asStateFlow()

    private var job: Job? = null
    private var topologyJob: Job? = null
    private var huntJob: Job? = null
    private var headingJob: Job? = null
    private var wifiJob: Job? = null

    /** Läuft gerade ein Scan oder eine SNMP-Prüfung? */
    val busy: Boolean get() = job?.isActive == true

    fun subnetLabel(): String =
        LanScanner.ownSubnet(getApplication())?.cidr ?: "kein IPv4-Netz"

    fun gatewayIp(): String? = LanScanner.ownSubnet(getApplication())?.gateway

    fun say(text: String) {
        _note.value = text
        viewModelScope.launch {
            delay(2500)
            if (_note.value == text) _note.value = null
        }
    }

    // ------------------------------------------------------------------ LAN
    fun scan() {
        if (job?.isActive == true) {
            say("Der Scan läuft schon.")
            return
        }
        val subnet = LanScanner.ownSubnet(getApplication())
        if (subnet == null) {
            _state.value = ScanState.Failed(
                "Das Handy hängt in keinem IPv4-Netz. WLAN verbinden und erneut versuchen."
            )
            say("Kein Netz – Scan nicht möglich.")
            return
        }
        say("Scan gestartet.")
        job = viewModelScope.launch {
            val started = System.currentTimeMillis()
            _state.value = ScanState.Running(0, 254, 0)
            runCatching {
                LanScanner.scan(subnet, _communities.value) { done, total, found ->
                    _state.value = ScanState.Running(done, total, found)
                }
            }.onSuccess { devices ->
                val secs = ((System.currentTimeMillis() - started) / 1000).toInt()
                _state.value = ScanState.Done(devices, subnet.cidr, secs)
                // Eine alte Topologie passt nicht mehr zu einem neuen Scan.
                _topology.value = TopologyState()
                say("Scan fertig: ${devices.size} Geräte.")
            }.onFailure { e ->
                _state.value = ScanState.Failed(e.message ?: "Scan fehlgeschlagen")
                say("Scan fehlgeschlagen.")
            }
        }
    }

    // ------------------------------------------------------------------ Topologie
    /**
     * Liest Ports, VLANs und Nachbarn der Geräte, die auf SNMP antworten.
     *
     * Das läuft bewusst nicht beim Netz-Scan mit: Ein Durchlauf über Schnittstellen,
     * Adresstabelle, VLANs und LLDP dauert je Gerät einige Sekunden, und oft will man nur
     * schnell wissen, was im Netz hängt.
     */
    fun readTopology() {
        if (topologyJob?.isActive == true) return
        val done = _state.value as? ScanState.Done ?: run {
            say("Erst das Netz scannen.")
            return
        }
        val switches = done.devices.filter { it.snmp != null && it.isInfrastructure }
        if (switches.isEmpty()) {
            _topology.value = TopologyState(
                error = "Kein Gerät antwortet auf SNMP. Ohne SNMP gibt kein Switch seine Ports preis."
            )
            say("Kein Gerät antwortet auf SNMP.")
            return
        }
        topologyJob = viewModelScope.launch {
            _topology.value = TopologyState(reading = true, progress = "beginnt …")
            runCatching {
                // Die ARP-Tabelle des Gateways macht aus den gelernten MAC-Adressen IPs.
                val gateway = done.devices.firstOrNull {
                    it.kind == DeviceKind.Gateway && it.snmp != null
                }
                val macToIp = gateway?.let { device ->
                    _topology.update { it.copy(progress = "ARP-Tabelle des Gateways") }
                    TopologyReader.arpTable(device.ip, device.snmp!!.community)
                }.orEmpty()

                val read = switches.mapIndexed { index, device ->
                    TopologyReader.read(device, device.snmp!!.community) { step ->
                        _topology.update {
                            it.copy(
                                progress = "${device.displayName} " +
                                    "(${index + 1} von ${switches.size}): $step"
                            )
                        }
                    }
                }
                read to macToIp
            }.onSuccess { (read, macToIp) ->
                _topology.value = TopologyState(
                    switches = read,
                    macToIp = macToIp,
                    readAt = System.currentTimeMillis(),
                )
                val ports = read.sumOf { it.activePorts.size }
                say("Gelesen: ${read.size} Geräte, $ports aktive Ports.")
            }.onFailure { e ->
                _topology.value = TopologyState(
                    error = e.message ?: "Die Topologie ließ sich nicht lesen."
                )
                say("Topologie nicht lesbar.")
            }
        }
    }

    // ------------------------------------------------------------------ Zugänge
    fun addCommunity(value: String) {
        val clean = value.trim()
        if (clean.isBlank() || clean in _communities.value) {
            say("Diese Community steht schon in der Liste.")
            return
        }
        _communities.update { it + clean }
        say("Community übernommen.")
        scan()
    }

    fun removeCommunity(value: String) {
        if (value in Snmp.DEFAULT_COMMUNITIES) return
        _communities.update { it - value }
        say("Community entfernt.")
    }

    // ------------------------------------------------------------------ WLAN
    /** Liest den aktuellen Stand, ohne einen neuen Scan anzustoßen. */
    fun refreshWifi() {
        val ctx = getApplication<Application>()
        _wifi.update {
            it.copy(
                info = WifiInfoSnapshot.read(ctx),
                aps = WifiScanner.lastResults(ctx),
                hasPermission = WifiScanner.hasPermission(ctx),
                blocker = WifiScanner.blocker(ctx),
                ageMs = WifiScanner.lastScanAgeMs(ctx),
                diagnosis = WifiScanner.diagnose(ctx),
            )
        }
    }

    /**
     * Hört zu, solange der Bildschirm offen ist: Android meldet selbst, wenn neue
     * Scan-Ergebnisse vorliegen. Eine feste Wartezeit würde mal zu früh, mal zu spät lesen.
     */
    fun watchWifi() {
        if (wifiJob?.isActive == true) return
        wifiJob = viewModelScope.launch {
            WifiScanner.scanResults(getApplication()).collect { aps ->
                val ctx = getApplication<Application>()
                _wifi.update {
                    it.copy(
                        aps = aps,
                        info = WifiInfoSnapshot.read(ctx),
                        hasPermission = WifiScanner.hasPermission(ctx),
                        blocker = WifiScanner.blocker(ctx),
                        ageMs = WifiScanner.lastScanAgeMs(ctx),
                        diagnosis = WifiScanner.diagnose(ctx),
                        scanning = false,
                    )
                }
            }
        }
    }

    fun stopWatchingWifi() {
        wifiJob?.cancel()
        wifiJob = null
    }

    /**
     * Stößt einen WLAN-Scan an.
     *
     * Android erlaubt im Vordergrund nur etwa vier Scans in zwei Minuten. Lehnt das System
     * ab, bleiben die zuletzt bekannten Werte stehen – das sagt die Anzeige dann auch.
     */
    fun scanWifi() {
        val ctx = getApplication<Application>()
        val blocker = WifiScanner.blocker(ctx)
        if (blocker != null) {
            refreshWifi()
            say(blocker.title)
            return
        }
        val accepted = WifiScanner.requestScan(ctx)
        _wifi.update { it.copy(scanning = accepted) }
        say(if (accepted) "Scan angestoßen." else "Android hat den Scan abgelehnt.")
        viewModelScope.launch {
            delay(8000)
            _wifi.update { it.copy(scanning = false) }
            refreshWifi()
        }
    }

    // ------------------------------------------------------------------ Orten
    /** Startet die Suche nach einem Access Point. */
    fun startHunt(target: HuntTarget) {
        val ctx = getApplication<Application>()
        huntJob?.cancel()
        _hunt.value = HuntState(target = target, hasCompass = Heading.available(ctx))
        startHeading()
        huntJob = viewModelScope.launch { track(target) }
        say("Suche nach ${target.label} gestartet.")
    }

    /**
     * Nullmessung: misst, wie stark der Wert allein durch Hand und Körper schwankt.
     *
     * Ohne diesen Wert ist jede Trendanzeige Glückssache – die Handhaltung verschiebt die
     * Empfangsstärke um mehrere dB, und das ist oft mehr als der Unterschied, den ein
     * paar Schritte ausmachen.
     */
    fun startCalibration() {
        val target = _hunt.value.target ?: return
        huntJob?.cancel()
        say("Nullmessung läuft – bitte stillhalten.")
        huntJob = viewModelScope.launch {
            _hunt.update {
                it.copy(mode = HuntMode.Calibrate, calibrationSamples = 0)
            }
            val values = mutableListOf<Int>()
            var tries = 0
            while (values.size < HuntState.CALIBRATION_SAMPLES && tries < 40) {
                tries++
                read(target)?.let { values.add(it) }
                _hunt.update { it.copy(calibrationSamples = values.size) }
                delay(if (target.connected) 1000L else 1500L)
            }
            val spread = if (values.size >= 4) values.max() - values.min() else null
            _hunt.update {
                it.copy(
                    noiseDb = spread,
                    mode = HuntMode.Track,
                    samples = emptyList(),
                    best = null,
                )
            }
            say(
                if (spread != null) "Nullmessung fertig: ±$spread dB."
                else "Nullmessung nicht möglich – zu wenige Messwerte."
            )
            track(target)
        }
    }

    /**
     * Richtungssuche: nimmt bei einer Drehung auf der Stelle je Blickrichtung den besten
     * Wert auf. Der eigene Körper schirmt das Signal ab, deshalb zeigt die stärkste
     * Richtung zum Access Point.
     */
    fun startSweep() {
        val target = _hunt.value.target ?: return
        if (!_hunt.value.hasCompass) {
            say("Dieses Gerät hat keinen Lagesensor.")
            return
        }
        huntJob?.cancel()
        startHeading()
        say("Dreh dich langsam einmal im Kreis.")
        huntJob = viewModelScope.launch {
            _hunt.update {
                it.copy(mode = HuntMode.Sweep, sweep = emptyMap(), bearing = null)
            }
            val started = System.currentTimeMillis()
            while (true) {
                val rssi = read(target)
                val heading = _hunt.value.heading
                if (rssi != null && heading != null) {
                    _hunt.update { s ->
                        val sector = HuntState.sectorOf(heading)
                        val best = maxOf(s.sweep[sector] ?: rssi, rssi)
                        s.copy(sweep = s.sweep + (sector to best))
                    }
                }
                val covered = _hunt.value.sweep.size
                val tooLong = System.currentTimeMillis() - started > 120_000
                if (covered >= HuntState.SECTORS * 3 / 4 || tooLong) break
                delay(if (target.connected) 500L else 1500L)
            }
            val bearing = HuntState.bearingFrom(_hunt.value.sweep)
            _hunt.update { it.copy(bearing = bearing, mode = HuntMode.Track) }
            say(
                when {
                    bearing == null -> "Zu wenige Richtungen erfasst."
                    _hunt.value.bearingIsClear -> "Richtung gefunden."
                    else -> "Richtung unsicher – der Unterschied ist zu klein."
                }
            )
            track(target)
        }
    }

    fun resetHunt() {
        _hunt.update {
            it.copy(
                samples = emptyList(), best = null, lost = false,
                sweep = emptyMap(), bearing = null, mode = HuntMode.Track,
            )
        }
        val target = _hunt.value.target ?: return
        huntJob?.cancel()
        huntJob = viewModelScope.launch { track(target) }
        say("Zurückgesetzt.")
    }

    fun stopHunt() {
        huntJob?.cancel()
        huntJob = null
        headingJob?.cancel()
        headingJob = null
        _hunt.value = HuntState()
    }

    private fun startHeading() {
        if (headingJob?.isActive == true) return
        headingJob = viewModelScope.launch {
            Heading.flow(getApplication()).collect { degrees ->
                _hunt.update { it.copy(heading = degrees) }
            }
        }
    }

    /** Misst fortlaufend weiter, bis die Suche beendet wird. */
    private suspend fun track(target: HuntTarget) {
        var misses = 0
        while (true) {
            val ctx = getApplication<Application>()
            val rssi = read(target)
            if (rssi == null) misses++ else misses = 0
            val stale = !target.connected &&
                (WifiScanner.lastScanAgeMs(ctx) ?: 0L) > 12_000L
            _hunt.update { s ->
                if (rssi == null) {
                    s.copy(throttled = stale, lost = misses >= 3)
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

    /** Ein Messwert für das gesuchte Ziel, oder null wenn es gerade nicht zu hören ist. */
    private fun read(target: HuntTarget): Int? {
        val ctx = getApplication<Application>()
        return if (target.connected) {
            WifiInfoSnapshot.read(ctx)?.rssi
        } else {
            WifiScanner.requestScan(ctx)
            WifiScanner.lastResults(ctx)
                .firstOrNull { it.bssid.equals(target.bssid, ignoreCase = true) }?.rssi
        }
    }
}
