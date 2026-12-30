package de.wachtl.scan

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.wachtl.scan.model.DeviceKind
import de.wachtl.scan.model.ScanState
import de.wachtl.scan.model.SnmpInfo
import de.wachtl.scan.model.TopologyState
import de.wachtl.scan.scan.Classify
import de.wachtl.scan.scan.LanScanner
import de.wachtl.scan.scan.Snmp
import de.wachtl.scan.scan.TopologyReader
import de.wachtl.scan.speed.SpeedResult
import de.wachtl.scan.speed.SpeedState
import de.wachtl.scan.speed.SpeedTargetKind
import de.wachtl.scan.speed.SpeedTest
import de.wachtl.scan.wifi.Ap
import de.wachtl.scan.wifi.Heading
import de.wachtl.scan.wifi.HuntMode
import de.wachtl.scan.wifi.HuntState
import de.wachtl.scan.wifi.HuntTarget
import de.wachtl.scan.wifi.WifiInfoSnapshot
import de.wachtl.scan.wifi.ScanBudget
import de.wachtl.scan.wifi.WifiScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    /** Wie lange Androids Drosselung den nächsten Scan noch sperrt, in Millisekunden. */
    val scanCooldownMs: Long = 0,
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

    /** Welches Gerät gerade im Detail offen ist (IP), oder null. */
    private val _selectedIp = MutableStateFlow<String?>(null)
    val selectedIp: StateFlow<String?> = _selectedIp.asStateFlow()

    /** Eigene SNMP-Community je Gerät (IP → Community). Nur im Speicher. */
    private val _deviceCommunities = MutableStateFlow<Map<String, String>>(emptyMap())
    val deviceCommunities: StateFlow<Map<String, String>> = _deviceCommunities.asStateFlow()

    /** Ob der Scan zusätzlich die gängigen Standard-Communities durchprobiert. */
    private val _probeDefaults = MutableStateFlow(false)
    val probeDefaults: StateFlow<Boolean> = _probeDefaults.asStateFlow()

    private val _speed = MutableStateFlow(SpeedState())
    val speed: StateFlow<SpeedState> = _speed.asStateFlow()

    /** Adresse einer eigenen Testdatei, etwa auf dem NAS. Nur im Speicher. */
    private val _customUrl = MutableStateFlow("")
    val customUrl: StateFlow<String> = _customUrl.asStateFlow()

    /** Kopfdaten des Berichts. */
    private val _site = MutableStateFlow("")
    val site: StateFlow<String> = _site.asStateFlow()
    private val _reportNote = MutableStateFlow("")
    val reportNote: StateFlow<String> = _reportNote.asStateFlow()

    private var job: Job? = null
    private var topologyJob: Job? = null
    private var speedJob: Job? = null
    private var huntJob: Job? = null
    private var headingJob: Job? = null
    private var wifiJob: Job? = null
    private var tickerJob: Job? = null

    /** Zeitpunkte der angestoßenen WLAN-Scans, für Androids Vier-in-zwei-Minuten-Grenze. */
    private var scanTimes = emptyList<Long>()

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
        val tryCommunities = communitiesForScan()
        job = viewModelScope.launch {
            val started = System.currentTimeMillis()
            _state.value = ScanState.Running(0, 254, 0)
            runCatching {
                LanScanner.scan(subnet, tryCommunities) { done, total, found ->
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

    // ------------------------------------------------------------------ Bericht
    fun setSite(value: String) { _site.value = value }

    fun setReportNote(value: String) { _reportNote.value = value }

    // ------------------------------------------------------------------ Geschwindigkeit
    fun setCustomUrl(value: String) { _customUrl.value = value }

    private val _pingTargets = MutableStateFlow<List<String>>(emptyList())
    /** Zuletzt angepingte eigene Ziele, neuestes zuerst; nur für diese Sitzung. */
    val pingTargets: StateFlow<List<String>> = _pingTargets.asStateFlow()

    fun forgetPing(target: String) { _pingTargets.update { it - target } }

    /** Pingt ein eigenes Ziel (Name, IP oder host:port) zehnmal. */
    fun ping(raw: String) {
        val target = raw.trim()
        if (target.isBlank() || speedJob?.isActive == true) return
        _pingTargets.update { (listOf(target) + (it - target)).take(8) }
        speedJob = viewModelScope.launch {
            _speed.update { it.copy(running = true, step = "Ping $target", error = null, partial = null) }
            say("Ping $target gestartet")
            runCatching {
                SpeedTest.ping(target) { n ->
                    _speed.update { it.copy(step = "Ping $target ($n von 10)") }
                }
            }.onSuccess { latency ->
                val result = SpeedResult(SpeedTargetKind.Host, "Ping $target", latency, null, null, null)
                _speed.update {
                    it.copy(running = false, step = null, history = (listOf(result) + it.history).take(10))
                }
                say(if (latency.samples.isEmpty()) "$target antwortet nicht" else "Ping fertig: ${latency.median} ms")
            }.onFailure { e ->
                _speed.update { it.copy(running = false, step = null, error = e.message ?: "Ping fehlgeschlagen") }
                say("Ping fehlgeschlagen.")
            }
        }
    }

    /**
     * Misst gegen das gewählte Ziel.
     *
     * Die Reihenfolge ist Absicht: erst Antwortzeit und Schwankung, dann der Durchsatz. Ein
     * laufender Download verfälscht die Antwortzeit, also wird sie vorher gemessen.
     */
    fun runSpeed(target: SpeedTargetKind) {
        if (speedJob?.isActive == true) return
        val gateway = gatewayIp()
        if (target == SpeedTargetKind.Gateway && gateway == null) {
            _speed.update { it.copy(error = "Keine Standardroute gefunden.") }
            return
        }
        if (target == SpeedTargetKind.Custom && _customUrl.value.isBlank()) {
            _speed.update { it.copy(error = "Erst eine Adresse für die Testdatei eintragen.") }
            return
        }
        speedJob = viewModelScope.launch {
            _speed.update { it.copy(running = true, step = "beginnt …", error = null, partial = null) }
            runCatching {
                when (target) {
                    SpeedTargetKind.Gateway -> {
                        _speed.update { it.copy(step = "Antwortzeit zum Gateway") }
                        val latency = SpeedTest.latency(gateway!!) { n ->
                            _speed.update { it.copy(step = "Antwortzeit zum Gateway ($n von 10)") }
                        }
                        SpeedResult(target, "Gateway $gateway", latency, null, null, null)
                    }
                    SpeedTargetKind.Internet -> {
                        _speed.update { it.copy(step = "Antwortzeit ins Internet") }
                        val latency = SpeedTest.latency("one.one.one.one") { n ->
                            _speed.update { it.copy(step = "Antwortzeit ins Internet ($n von 10)") }
                        }
                        _speed.update { it.copy(step = "Namensauflösung") }
                        val dns = SpeedTest.dns()
                        _speed.update { it.copy(step = "Download") }
                        val down = SpeedTest.download(SpeedTest.DEFAULT_DOWNLOAD) { mbit ->
                            _speed.update { it.copy(step = "Download %.1f MBit/s".format(mbit)) }
                        }
                        _speed.update { it.copy(step = "Upload") }
                        val up = SpeedTest.upload(SpeedTest.DEFAULT_UPLOAD) { mbit ->
                            _speed.update { it.copy(step = "Upload %.1f MBit/s".format(mbit)) }
                        }
                        SpeedResult(target, "Internet", latency, dns, down, up)
                    }
                    SpeedTargetKind.Custom -> {
                        val url = _customUrl.value
                        val host = runCatching { java.net.URL(url).host }.getOrNull()
                        _speed.update { it.copy(step = "Antwortzeit") }
                        val latency = host?.let { SpeedTest.latency(it) }
                        _speed.update { it.copy(step = "Download") }
                        val down = SpeedTest.download(url) { mbit ->
                            _speed.update { it.copy(step = "Download %.1f MBit/s".format(mbit)) }
                        }
                        SpeedResult(target, host ?: "Eigene Datei", latency, null, down, null)
                    }
                    SpeedTargetKind.Host -> error("Eigene Ziele laufen über ping()")
                }
            }.onSuccess { result ->
                _speed.update {
                    it.copy(
                        running = false, step = null, partial = null,
                        history = (listOf(result) + it.history).take(10),
                    )
                }
                say("Messung fertig.")
            }.onFailure { e ->
                _speed.update {
                    it.copy(running = false, step = null, error = e.message ?: "Messung fehlgeschlagen")
                }
                say("Messung fehlgeschlagen.")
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
    /** Die Community, mit der ein Gerät gelesen wird: eigene zuerst, sonst die vom Scan. */
    private fun communityFor(device: de.wachtl.scan.model.Device): String =
        _deviceCommunities.value[device.ip] ?: device.snmp?.community ?: "public"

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
                    TopologyReader.arpTable(device.ip, communityFor(device))
                }.orEmpty()

                val read = switches.mapIndexed { index, device ->
                    TopologyReader.read(device, communityFor(device)) { step ->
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
    /** Alle Communities, die ein Scan versucht: eingetragene, Geräte-eigene, optional Standard. */
    private fun communitiesForScan(): List<String> {
        val base = _communities.value + _deviceCommunities.value.values
        val withDefaults = if (_probeDefaults.value) base + Snmp.COMMON_COMMUNITIES else base
        return withDefaults.distinct()
    }

    fun setProbeDefaults(on: Boolean) {
        _probeDefaults.value = on
        say(if (on) "Standard-Communities werden mitprobiert." else "Nur eingetragene Communities.")
    }

    fun openDevice(ip: String) { _selectedIp.value = ip }
    fun closeDevice() { _selectedIp.value = null }

    /**
     * Trägt für ein einzelnes Gerät eine Community ein und prüft sie sofort.
     *
     * Dafür ist der Weg über die globale Liste zu grob: Ein Switch mit eigener Lese-Community
     * soll gezielt damit angesprochen werden, ohne jedes andere Gerät damit zu behelligen.
     */
    fun setDeviceCommunity(ip: String, communityRaw: String) {
        val community = communityRaw.trim()
        if (community.isBlank()) return
        _deviceCommunities.update { it + (ip to community) }
        say("Prüfe $ip …")
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) { Snmp.query(ip, listOf(community)) }
            if (info == null) {
                say("$ip antwortet nicht auf diese Angabe.")
                return@launch
            }
            val gateway = gatewayIp()
            _state.update { st ->
                if (st !is ScanState.Done) st
                else st.copy(devices = st.devices.map { d ->
                    if (d.ip != ip) d else {
                        val (kind, source) = Classify.kind(d.ip, gateway, d.name, d.ports, info)
                        d.copy(
                            kind = kind,
                            kindSource = source,
                            vendor = Classify.vendor(d.name, info) ?: d.vendor,
                            snmp = SnmpInfo(info.community, info.name, info.descr, info.vendor),
                        )
                    }
                })
            }
            say("$ip antwortet jetzt auf SNMP.")
        }
    }

    fun clearDeviceCommunity(ip: String) {
        _deviceCommunities.update { it - ip }
        say("Geräte-Community entfernt.")
    }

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
        startTicker()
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
        tickerJob?.cancel()
        tickerJob = null
    }

    /** Hält Alter des Messwerts und Countdown der Drosselung sekündlich aktuell. */
    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = viewModelScope.launch {
            while (true) {
                delay(1000)
                val ctx = getApplication<Application>()
                val now = SystemClock.elapsedRealtime()
                _wifi.update {
                    it.copy(
                        ageMs = WifiScanner.lastScanAgeMs(ctx),
                        scanCooldownMs = ScanBudget.waitMs(scanTimes, now),
                    )
                }
            }
        }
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
        val now = SystemClock.elapsedRealtime()
        val wait = ScanBudget.waitMs(scanTimes, now)
        if (wait > 0) {
            // Nicht Android ablehnen lassen und als Fehler zeigen, sondern sagen, wann es
            // wieder geht. Die zuletzt gelesene Liste bleibt stehen.
            _wifi.update { it.copy(scanCooldownMs = wait) }
            say("Android drosselt WLAN-Scans – nächster in ${(wait + 999) / 1000} s.")
            return
        }
        scanTimes = ScanBudget.trim(scanTimes + now, now)
        val accepted = WifiScanner.requestScan(ctx)
        _wifi.update {
            it.copy(scanning = accepted, scanCooldownMs = ScanBudget.waitMs(scanTimes, now))
        }
        say(
            if (accepted) "Scan läuft …"
            else "Android nimmt den Scan gerade nicht an – zeige die letzte Messung."
        )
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
