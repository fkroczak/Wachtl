package de.wachtl.scan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.wachtl.scan.model.Device
import de.wachtl.scan.model.ScanState

@Composable
fun GeraeteScreen(state: ScanState, onOpenUrl: (String) -> Unit) {
    when (state) {
        ScanState.Idle -> Hint("Noch nicht gescannt.", "Tippe oben auf Scannen, um das Netz zu durchsuchen.")
        is ScanState.Failed -> Hint("Scan nicht möglich", state.reason)
        is ScanState.Running -> Hint(
            "Scan läuft …",
            "${state.done} von ${state.total} Adressen geprüft · ${state.found} Geräte gefunden",
        )
        is ScanState.Done ->
            if (state.devices.isEmpty()) {
                Hint("Keine Geräte gefunden", "Im Netz ${state.subnet} hat nichts geantwortet.")
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(W.Pad),
                    verticalArrangement = Arrangement.spacedBy(W.Gap),
                ) {
                    item {
                        SectionTitle("Gefunden", "${state.devices.size} Geräte in ${state.seconds} s")
                    }
                    items(state.devices) { d -> DeviceCard(d, onOpenUrl) }
                }
            }
    }
}

@Composable
private fun DeviceCard(d: Device, onOpenUrl: (String) -> Unit) {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (d.isSwitch) {
                IconBox(W.Ok, W.OkBg, 40) { Icon(IcSwitch, null, tint = W.Ok, modifier = Modifier.size(20.dp)) }
            } else {
                IconBox(W.Muted, Color(0xFFF1F3F5), 40) { Icon(IcHelp, null, tint = W.Muted, modifier = Modifier.size(20.dp)) }
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(d.ip, color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    if (d.isSwitch) Badge("Switch", W.Ok, W.OkBg)
                }
                Text(
                    d.name ?: "kein Name (kein PTR-Eintrag)",
                    color = W.Muted, fontSize = 13.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (d.ports.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            FlowPorts(d, onOpenUrl)
        } else {
            Spacer(Modifier.height(8.dp))
            Text("Antwortet, aber kein geprüfter Port offen.", color = W.Muted, fontSize = 12.sp)
        }
    }
}

/** Ports umbrechend, Web-Ports antippbar. */
@Composable
private fun FlowPorts(d: Device, onOpenUrl: (String) -> Unit) {
    val web = d.ports.filter { it.webUrl(d.ip) != null }
    val other = d.ports.filter { it.webUrl(d.ip) == null }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        web.chunked(3).forEach { rowPorts ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowPorts.forEach { p ->
                    PortChip("${p.port} · ${p.service}", clickable = true) {
                        p.webUrl(d.ip)?.let(onOpenUrl)
                    }
                }
            }
        }
        if (other.isNotEmpty()) {
            Text(
                "Weitere Dienste: " + other.joinToString(" · ") { "${it.port} ${it.service}" },
                color = if (other.any { it.port == 23 }) W.Bad else W.Muted,
                fontSize = 12.sp,
                fontWeight = if (other.any { it.port == 23 }) FontWeight.Bold else FontWeight.Normal,
            )
        }
    }
}

@Composable
fun TopologieScreen() {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        DemoNote("Der Baum entsteht, sobald SNMP-Zugänge hinterlegt sind.")
        Node(IcGlobe, W.Info, W.InfoBg, "Internet · WAN", "online", 0)
        Node(null, W.Info, W.InfoBg, "Gateway · .1", "DHCP · 4 VLANs", 1, text = "GW")
        Node(IcSwitch, W.Ok, W.OkBg, "sw-core · .2", "28 Ports · P25 ⇄ P1 · 10G", 2)
        Node(IcSwitch, W.Ok, W.OkBg, "sw-acc-1 · .3", "P8 ⇄ P3 · 1G · 18/24 belegt", 3)
        Node(IcPhone, W.Muted, Color(0xFFF1F3F5), "PC-Empfang · .51", "Port 4 · 1G · VLAN 10", 4)
        Column(Modifier.padding(start = (3 * 18).dp)) {
            Card(Modifier.border(1.dp, Color(0xFFE0922F), RoundedCornerShape(W.Radius))) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconBox(W.Warn, W.WarnBg) { Icon(IcKey, null, tint = W.Warn, modifier = Modifier.size(20.dp)) }
                    Column(Modifier.weight(1f)) {
                        Text("sw-acc-2 · .4", color = W.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("Zugang fehlt", color = W.Warn, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun Node(
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    fg: Color, bg: Color, title: String, sub: String, depth: Int, text: String? = null,
) {
    Row(Modifier.fillMaxWidth().padding(start = (depth * 18).dp)) {
        Card {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconBox(fg, bg, text = text) {
                    if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(title, color = W.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(sub, color = W.Muted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun Hint(title: String, text: String) {
    Column(
        Modifier.fillMaxSize().padding(W.Pad * 2),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, color = W.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(text, color = W.Muted, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 20.sp)
    }
}
