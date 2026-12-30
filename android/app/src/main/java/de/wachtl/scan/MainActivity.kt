package de.wachtl.scan

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.wachtl.scan.model.ScanState
import de.wachtl.scan.ui.*
import de.wachtl.scan.wifi.Ap
import de.wachtl.scan.wifi.HuntTarget
import de.wachtl.scan.report.PdfReport
import de.wachtl.scan.report.ReportData
import de.wachtl.scan.wifi.WifiAdvisor
import de.wachtl.scan.wifi.WifiScanner
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Hinter der Statusleiste liegt der dunkle Kopf, also helle Systemsymbole;
        // unten liegt die weiße Navigationsleiste, also dunkle. Ohne diese Angabe richtet
        // sich Android nach dem Systemthema und zeichnet weiß auf weiß.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(
                AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT,
            ),
        )
        setContent { WachtlTheme { App() } }
    }
}

/** Die Bereiche der unteren Leiste. Die Reihenfolge bestimmt nur die Anzeige. */
private enum class Tab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Start("Start", IcHome),
    Netz("Netz", IcNetz),
    Wlan("WLAN", IcWlan),
    Plan("Plan", IcPlan),
    Befunde("Befunde", IcShield),
}

private val TABS = Tab.entries.map { it.label to it.icon }

private fun segmentsOf(tab: Tab): List<String> = when (tab) {
    Tab.Netz -> listOf("Geräte", "Topologie")
    Tab.Wlan -> listOf("Verbindung", "Funknetze", "Kanäle", "Optimierung", "Tempo")
    Tab.Befunde -> listOf("Liste", "Zugänge", "Bericht")
    else -> emptyList()
}

@Composable
fun App(vm: ScanViewModel = viewModel(), planVm: PlanViewModel = viewModel()) {
    val context = LocalContext.current
    val scan by vm.state.collectAsStateWithLifecycle()
    val wifi by vm.wifi.collectAsStateWithLifecycle()
    val hunt by vm.hunt.collectAsStateWithLifecycle()
    val communities by vm.communities.collectAsStateWithLifecycle()
    val topology by vm.topologyView.collectAsStateWithLifecycle()
    val selectedIp by vm.selectedIp.collectAsStateWithLifecycle()
    val deviceAuth by vm.deviceAuth.collectAsStateWithLifecycle()
    val deviceAuthError by vm.deviceAuthError.collectAsStateWithLifecycle()
    val unifi by vm.unifi.collectAsStateWithLifecycle()
    val easy by vm.easy.collectAsStateWithLifecycle()
    val portFind by vm.portFind.collectAsStateWithLifecycle()
    val v3Users by vm.v3Users.collectAsStateWithLifecycle()
    val extraFindings by vm.extraFindings.collectAsStateWithLifecycle()
    val probeDefaults by vm.probeDefaults.collectAsStateWithLifecycle()
    val speed by vm.speed.collectAsStateWithLifecycle()
    val customUrl by vm.customUrl.collectAsStateWithLifecycle()
    val pingTargets by vm.pingTargets.collectAsStateWithLifecycle()
    val site by vm.site.collectAsStateWithLifecycle()
    val reportNote by vm.reportNote.collectAsStateWithLifecycle()
    var exporting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val note by vm.note.collectAsStateWithLifecycle()
    val plan by planVm.ui.collectAsStateWithLifecycle()

    var tabOrdinal by rememberSaveable { mutableIntStateOf(0) }
    var segment by rememberSaveable { mutableIntStateOf(0) }
    val tab = Tab.entries[tabOrdinal]
    val subnet = remember { vm.subnetLabel() }
    val gateway = remember { vm.gatewayIp() }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        vm.refreshWifi()
        vm.say(
            if (granted.values.any { it }) "Berechtigung erteilt."
            else "Berechtigung abgelehnt – keine Funknetze sichtbar."
        )
    }

    // Bild über die Systemauswahl holen: kein Zugriff auf den Speicher nötig
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> uri?.let { planVm.pickImage(it) } }

    // Speichern über die Systemauswahl: kein Zugriff auf den Speicher nötig.
    val pdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri == null) {
            vm.say("Nicht gespeichert.")
        } else {
            exporting = true
            scope.launch {
                val data = ReportData(
                    site = site,
                    note = reportNote,
                    scan = scan,
                    findings = findingsFrom((scan as? ScanState.Done)?.devices.orEmpty()) + extraFindings,
                    topology = topology,
                    wifiInfo = wifi.info,
                    aps = wifi.aps,
                    advice = WifiAdvisor.advise(wifi.aps, wifi.info?.ssid, wifi.info?.rssi),
                    speed = speed.history,
                    planPoints = plan.plan?.points?.size ?: 0,
                )
                PdfReport.write(context, uri, data)
                    .onSuccess { vm.say("Bericht gespeichert.") }
                    .onFailure { vm.say(it.message ?: "Bericht ließ sich nicht schreiben.") }
                exporting = false
            }
        }
    }

    val askPermission: () -> Unit = {
        permissionLauncher.launch(WifiScanner.requiredPermissions())
    }
    val openSettings: (WifiScanner.Blocker) -> Unit = { blocker ->
        val action = when (blocker) {
            WifiScanner.Blocker.LocationOff -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            WifiScanner.Blocker.WifiOff -> Settings.ACTION_WIFI_SETTINGS
            WifiScanner.Blocker.Permission -> Settings.ACTION_APPLICATION_DETAILS_SETTINGS
        }
        val intent = Intent(action).apply {
            if (blocker == WifiScanner.Blocker.Permission) {
                data = Uri.fromParts("package", context.packageName, null)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
            .onSuccess { vm.say("Einstellungen geöffnet.") }
            .onFailure { vm.say("Einstellungen lassen sich nicht öffnen.") }
    }
    val openUrl: (String) -> Unit = { url ->
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
            .onSuccess { vm.say("Browser geöffnet: $url") }
            .onFailure { vm.say("Kein Browser gefunden für $url") }
    }
    val select: (Int) -> Unit = { next ->
        if (hunt.target != null) vm.stopHunt()
        tabOrdinal = next
        segment = 0
    }
    val goTo: (Tab, Int) -> Unit = { target, seg ->
        if (hunt.target != null) vm.stopHunt()
        tabOrdinal = target.ordinal
        segment = seg
    }
    val huntAp: (Ap) -> Unit = { ap ->
        vm.startHunt(
            HuntTarget(
                bssid = ap.bssid,
                ssid = ap.ssid,
                band = ap.band.label,
                channel = ap.channel,
                connected = false,
            )
        )
    }
    // Der verbundene AP steht nicht mit BSSID in den Verbindungsdaten: der stärkste
    // AP derselben SSID auf derselben Frequenz ist er mit hoher Sicherheit.
    val huntConnected: () -> Unit = huntConnected@{
        val info = wifi.info ?: run {
            vm.say("Das Handy hängt in keinem WLAN.")
            return@huntConnected
        }
        val match = wifi.aps
            .filter { it.ssid == info.ssid && it.freqMhz == info.freqMhz }
            .maxByOrNull { it.rssi }
        vm.startHunt(
            HuntTarget(
                bssid = match?.bssid ?: "",
                ssid = info.ssid,
                band = info.band,
                channel = info.channel,
                connected = true,
            )
        )
    }

    LaunchedEffect(Unit) { vm.refreshWifi() }
    // Nur zuhören, solange der WLAN-Bereich offen ist – ein Empfänger im Hintergrund
    // kostet Strom und bringt nichts.
    LaunchedEffect(tab) {
        if (tab == Tab.Wlan) vm.watchWifi() else vm.stopWatchingWifi()
    }

    val hunting = hunt.target != null && tab == Tab.Wlan
    val devices = (scan as? ScanState.Done)?.devices
    val subtitle = when {
        hunting -> "Empfangsstärke verfolgen"
        tab == Tab.Start || tab == Tab.Netz -> "$subnet · ${devices?.size ?: 0} Geräte"
        tab == Tab.Wlan -> wifi.info?.let { "${it.ssid} · ${it.band} · Kanal ${it.channel}" }
            ?: "nicht im WLAN"
        tab == Tab.Plan -> plan.plan?.let { "${it.points.size} Messpunkte" } ?: "noch kein Grundriss"
        else -> devices?.let { "aus dem Scan von ${it.size} Geräten" } ?: "noch nicht gescannt"
    }
    val selectedDevice = (scan as? ScanState.Done)?.devices?.firstOrNull { it.ip == selectedIp }
    val scanning = scan is ScanState.Running
    val action: Pair<String, () -> Unit>? = when {
        hunting -> "Zurück" to { vm.stopHunt() }
        tab == Tab.Netz && segment == 1 -> "Lesen" to { vm.readTopology() }
        tab == Tab.Netz -> "Scannen" to { vm.scan() }
        tab == Tab.Wlan && segment == 4 -> null
        tab == Tab.Wlan && segment in 1..3 -> "Scannen" to { vm.scanWifi() }
        tab == Tab.Befunde && segment == 2 -> null
        tab == Tab.Befunde -> "Scannen" to { vm.scan() }
        else -> null
    }
    val busy = when {
        hunting -> false
        tab == Tab.Netz && segment == 1 -> topology.reading
        tab == Tab.Netz || tab == Tab.Befunde -> scanning
        tab == Tab.Wlan -> wifi.scanning
        else -> false
    }

    Column(Modifier.fillMaxSize().background(W.Bg)) {
        Header(
            title = if (hunting) "Orten" else tab.label,
            subtitle = subtitle,
            action = action,
            busy = busy,
            segments = if (hunting) emptyList() else segmentsOf(tab),
            selectedSegment = segment,
            onSegment = { segment = it },
        )
        Box(Modifier.weight(1f)) {
            when {
                selectedDevice != null -> DeviceDetailScreen(
                    device = selectedDevice,
                    topology = topology,
                    deviceAuth = deviceAuth[selectedDevice.ip],
                    authError = deviceAuthError[selectedDevice.ip],
                    busy = topology.reading,
                    easy = easy,
                    portFind = portFind[selectedDevice.ip],
                    unifi = unifi.snapshot,
                    onOpenUrl = openUrl,
                    onSetAuth = { vm.setDeviceAuth(selectedDevice.ip, it) },
                    onClearAuth = { vm.clearDeviceCommunity(selectedDevice.ip) },
                    onReadTopology = { vm.readTopology() },
                    onReadEasy = { u, p -> vm.readEasySmart(selectedDevice.ip, u, p) },
                    onFindPort = { vm.findPort(selectedDevice.ip, it) },
                    onClose = { vm.closeDevice() },
                )
                hunting -> HuntScreen(
                    state = hunt,
                    onReset = { vm.resetHunt() },
                    onStop = { vm.stopHunt() },
                    onCalibrate = { vm.startCalibration() },
                    onSweep = { vm.startSweep() },
                )
                tab == Tab.Start -> StartScreen(
                    extraFindings = extraFindings,
                    state = scan,
                    subnet = subnet,
                    onScan = { goTo(Tab.Netz, 0); vm.scan() },
                    onGeraete = { goTo(Tab.Netz, 0) },
                    onZugaenge = { goTo(Tab.Befunde, 1) },
                    onBefunde = { goTo(Tab.Befunde, 0) },
                    onWlan = { goTo(Tab.Wlan, 2) },
                )
                tab == Tab.Netz -> if (segment == 0) GeraeteScreen(scan, openUrl, { vm.openDevice(it) })
                else TopologieScreen(
                scan = scan,
                topology = topology,
                gateway = gateway,
                onRead = { vm.readTopology() },
            )
                tab == Tab.Wlan -> when (segment) {
                    0 -> VerbindungScreen(wifi.info, wifi.aps, huntConnected)
                    1 -> FunknetzeScreen(
                        aps = wifi.aps,
                        blocker = wifi.blocker,
                        scanning = wifi.scanning,
                        diagnosis = wifi.diagnosis,
                        cooldownMs = wifi.scanCooldownMs,
                        ageMs = wifi.ageMs,
                        info = wifi.info,
                        onRequestPermission = askPermission,
                        onOpenSettings = openSettings,
                        onHunt = huntAp,
                    )
                    2 -> SpectrumScreen(
                        aps = wifi.aps,
                        info = wifi.info,
                        blocker = wifi.blocker,
                        onRequestPermission = askPermission,
                        onOpenSettings = openSettings,
                    )
                    3 -> OptimierungScreen(
                        aps = wifi.aps,
                        info = wifi.info,
                        blocker = wifi.blocker,
                        onRequestPermission = askPermission,
                        onOpenSettings = openSettings,
                    )
                    else -> SpeedScreen(
                        state = speed,
                        gateway = gateway,
                        customUrl = customUrl,
                        onCustomUrl = { vm.setCustomUrl(it) },
                        onRun = { vm.runSpeed(it) },
                        pingTargets = pingTargets,
                        onPing = { vm.ping(it) },
                        onForgetPing = { vm.forgetPing(it) },
                    )
                }
                tab == Tab.Plan -> PlanScreen(
                    ui = plan,
                    onPickImage = { imagePicker.launch("image/*") },
                    onTap = { x, y -> planVm.tap(x, y) },
                    onUndo = { planVm.undoTap() },
                    onApplyCorners = { planVm.applyCorners() },
                    onSkipCorners = { planVm.skipCorners() },
                    onApplyScale = { planVm.applyScale(it) },
                    onRemovePoint = { planVm.removeLastPoint() },
                    onMetric = { planVm.setMetric(it) },
                    onSsid = { planVm.setSsid(it) },
                    onReset = { planVm.reset() },
                )
                segment == 0 -> BefundeScreen(scan, extraFindings)
                segment == 2 -> BerichtScreen(
                    extraFindings = extraFindings,
                    scan = scan,
                    topology = topology,
                    aps = wifi.aps,
                    advice = WifiAdvisor.advise(wifi.aps, wifi.info?.ssid, wifi.info?.rssi),
                    speed = speed.history,
                    planPoints = plan.plan?.points?.size ?: 0,
                    site = site,
                    note = reportNote,
                    busy = exporting,
                    onSite = { vm.setSite(it) },
                    onNote = { vm.setReportNote(it) },
                    onExport = { pdfPicker.launch(PdfReport.suggestedName(site)) },
                )
                else -> ZugaengeScreen(
                    state = scan,
                    communities = communities,
                    probeDefaults = probeDefaults,
                    busy = scanning,
                    onAdd = { vm.addCommunity(it) },
                    onRemove = { vm.removeCommunity(it) },
                    onToggleDefaults = { vm.setProbeDefaults(it) },
                    onOpenDevice = { vm.openDevice(it) },
                    onRetry = { vm.scan() },
                    v3Users = v3Users,
                    onAddV3 = { vm.addV3User(it) },
                    onRemoveV3 = { vm.removeV3User(it) },
                    unifi = unifi,
                    gateway = gateway,
                    onReadUnifi = { h, u, p -> vm.readUnifi(h, u, p) },
                    onForgetUnifiPin = { vm.forgetUnifiPin() },
                )
            }
        }
        // Kurze Rückmeldung, dass eine Aktion wirklich ausgeführt wurde.
        AnimatedVisibility(visible = note != null) {
            ActionNote(note.orEmpty())
        }
        TabBar(TABS, tabOrdinal, select)
    }
}
