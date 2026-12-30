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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.wachtl.scan.model.ScanState
import de.wachtl.scan.ui.*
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
    "Befunde" to IcShield,
)

private val SEGMENTS = mapOf(
    1 to listOf("Geräte", "Topologie"),
    2 to listOf("Verbindung", "Funknetze", "Optimierung"),
    3 to listOf("Liste", "Zugänge"),
)

@Composable
fun App(vm: ScanViewModel = viewModel()) {
    val context = LocalContext.current
    val scan by vm.state.collectAsStateWithLifecycle()
    val wifi by vm.wifi.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var segment by rememberSaveable { mutableIntStateOf(0) }
    val subnet = remember { vm.subnetLabel() }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { vm.refreshWifi() }

    val askPermission: () -> Unit = { permissionLauncher.launch(WifiScanner.requiredPermissions()) }
    val openUrl: (String) -> Unit = { url ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }
    val select: (Int) -> Unit = { next -> tab = next; segment = 0 }

    LaunchedEffect(Unit) { vm.refreshWifi() }

    val devices = (scan as? ScanState.Done)?.devices
    val subtitle = when (tab) {
        0, 1 -> "$subnet · ${devices?.size ?: 0} Geräte"
        2 -> wifi.info?.let { "${it.ssid} · ${it.band} · Kanal ${it.channel}" } ?: "nicht im WLAN"
        else -> "aus dem letzten Scan"
    }
    val action: Pair<String, () -> Unit>? = when {
        tab == 1 -> "Scannen" to { vm.scan() }
        tab == 2 && segment > 0 -> "Scannen" to { vm.scanWifi() }
        else -> null
    }

    Column(Modifier.fillMaxSize().background(W.Bg).safeDrawingPadding()) {
        Header(
            title = TABS[tab].first,
            subtitle = subtitle,
            action = action,
            segments = SEGMENTS[tab].orEmpty(),
            selectedSegment = segment,
            onSegment = { segment = it },
        )
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> StartScreen(scan, subnet, onScan = { select(1); vm.scan() }, goTo = select)
                1 -> if (segment == 0) GeraeteScreen(scan, openUrl) else TopologieScreen()
                2 -> when (segment) {
                    0 -> VerbindungScreen(wifi.info, wifi.aps)
                    1 -> FunknetzeScreen(wifi.aps, wifi.hasPermission, askPermission)
                    else -> OptimierungScreen(wifi.aps, wifi.info, wifi.hasPermission, askPermission)
                }
                else -> BefundeScreen(scan)
            }
        }
        TabBar(TABS, tab, select)
    }
}
