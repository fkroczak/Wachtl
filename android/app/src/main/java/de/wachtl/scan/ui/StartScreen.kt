package de.wachtl.scan.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.wachtl.scan.model.ScanState

@Composable
fun StartScreen(state: ScanState, subnet: String, onScan: () -> Unit, goTo: (Int) -> Unit) {
    val devices = (state as? ScanState.Done)?.devices
    val switches = devices?.count { it.isSwitch }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi(devices?.size?.toString() ?: "–", "Geräte", Modifier.weight(1f))
            Kpi(switches?.toString() ?: "–", "Switches", Modifier.weight(1f))
            Kpi("6", "Befunde", Modifier.weight(1f), W.Bad)
            Kpi("3", "Zugänge", Modifier.weight(1f), Color(0xFFA8690A))
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val running = state is ScanState.Running
            PrimaryButton(if (running) "Scan läuft …" else "Netz scannen", enabled = !running, onClick = onScan)
            Text(
                when (state) {
                    is ScanState.Running -> "${state.done} von ${state.total} Adressen · ${state.found} gefunden"
                    is ScanState.Done -> "${state.subnet} · ${state.seconds} s · ${state.devices.size} Geräte"
                    is ScanState.Failed -> state.reason
                    ScanState.Idle -> "Netz $subnet · noch nicht gescannt"
                },
                color = if (state is ScanState.Failed) W.Bad else W.Muted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        SectionTitle("Zuerst erledigen", "3 offen")
        ListGroup {
            ListRow(
                "Switch-Zugänge fehlen", "Login für Ports und VLANs",
                leading = { IconBox(W.Warn, W.WarnBg) { Icon(IcKey, null, tint = W.Warn, modifier = Modifier.size(20.dp)) } },
                onClick = { goTo(3) },
            )
            Divider()
            ListRow(
                "Kritische Befunde", "Telnet offen · Standard-Passwort",
                leading = { IconBox(W.Bad, W.BadBg) { Icon(IcShield, null, tint = W.Bad, modifier = Modifier.size(20.dp)) } },
                onClick = { goTo(3) },
            )
            Divider()
            ListRow(
                "WLAN prüfen", "Kanäle und Signal messen",
                leading = { IconBox(W.Info, W.InfoBg) { Icon(IcWlan, null, tint = W.Info, modifier = Modifier.size(20.dp)) } },
                onClick = { goTo(2) },
            )
        }

        Card {
            Text("Autorisierter Test", color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Diese App prüft nur das Netz, in dem das Handy selbst hängt, und baut dafür " +
                    "normale TCP-Verbindungen auf. Setze sie nur in Netzen ein, für die du beauftragt bist.",
                color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp,
            )
        }
    }
}

@Composable
private fun Kpi(value: String, label: String, modifier: Modifier = Modifier, color: Color = W.Ink) {
    Card(modifier) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = color, fontSize = 22.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(6.dp))
            Text(label, color = W.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
