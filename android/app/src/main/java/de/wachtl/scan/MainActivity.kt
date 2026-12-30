package de.wachtl.scan

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import de.wachtl.scan.wifi.WifiScanner

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { App() }
    }
}

private val TABS = listOf(
    "Start" to IcHome,
    "Netz" to IcNetz,
    "WLAN" to IcWlan,
    "Plan" to IcPlan,
    "Befunde" to IcShield,
)

private const val TAB_PLAN = 3
private const val TAB_BEFUNDE = 4

private val SEGMENTS = mapOf(
    1 to listOf("Geräte", "Topologie"),
    2 to listOf("Verbindung", "Funknetze", "Optimierung"),
    TAB_BEFUNDE to listOf("Liste", "Zugänge"),
)

@Composable
fun App(vm: ScanViewModel = viewModel(), planVm: PlanViewModel = viewModel()) {
    val context = LocalContext.current
    val scan by vm.state.collectAsStateWithLifecycle()
    val wifi by vm.wifi.collectAsStateWithLifecycle()
    val hunt by vm.hunt.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var segment by rememberSaveable { mutableIntStateOf(0) }
    val subnet = remember { vm.subnetLabel() }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { vm.refreshWifi() }

    val plan by planVm.ui.collectAsStateWithLifecycle()

    // Bild über die Systemauswahl holen: kein Zugriff auf den Speicher nötig
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> uri?.let { planVm.pickImage(it) } }

    val askPermission: () -> Unit = { permissionLauncher.launch(WifiScanner.requiredPermissions()) }
    val openUrl: (String) -> Unit = { url ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }
    val select: (Int) -> Unit = { next ->
        if (hunt.target != null) vm.stopHunt()
        tab = next
        segment = 0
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
        val info = wifi.info ?: return@huntConnected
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

    val hunting = hunt.target != null && tab == 2
    val devices = (scan as? ScanState.Done)?.devices
    val subtitle = when {
        hunting -> "Empfangsstärke verfolgen"
        tab == 0 || tab == 1 -> "$subnet · ${devices?.size ?: 0} Geräte"
        tab == 2 -> wifi.info?.let { "${it.ssid} · ${it.band} · Kanal ${it.channel}" } ?: "nicht im WLAN"
        tab == TAB_PLAN -> plan.plan?.let { "${it.points.size} Messpunkte" } ?: "noch kein Grundriss"
        else -> "aus dem letzten Scan"
    }
    val action: Pair<String, () -> Unit>? = when {
        hunting -> "Zurück" to { vm.stopHunt() }
        tab == 1 -> "Scannen" to { vm.scan() }
        tab == 2 && segment > 0 -> "Scannen" to { vm.scanWifi() }
        else -> null
    }

    Column(Modifier.fillMaxSize().background(W.Bg).safeDrawingPadding()) {
        Header(
            title = if (hunting) "Orten" else TABS[tab].first,
            subtitle = subtitle,
            action = action,
            segments = if (hunting) emptyList() else SEGMENTS[tab].orEmpty(),
            selectedSegment = segment,
            onSegment = { segment = it },
        )
        Box(Modifier.weight(1f)) {
            when {
                hunting -> HuntScreen(hunt, onReset = { vm.resetHunt() }, onStop = { vm.stopHunt() })
                tab == 0 -> StartScreen(scan, subnet, onScan = { select(1); vm.scan() }, goTo = select)
                tab == 1 -> if (segment == 0) GeraeteScreen(scan, openUrl) else TopologieScreen()
                tab == 2 -> when (segment) {
                    0 -> VerbindungScreen(wifi.info, wifi.aps, huntConnected)
                    1 -> FunknetzeScreen(wifi.aps, wifi.hasPermission, askPermission, huntAp)
                    else -> OptimierungScreen(wifi.aps, wifi.info, wifi.hasPermission, askPermission)
                }
                tab == TAB_PLAN -> PlanScreen(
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
                else -> BefundeScreen(scan)
            }
        }
        TabBar(TABS, tab, select)
    }
}
