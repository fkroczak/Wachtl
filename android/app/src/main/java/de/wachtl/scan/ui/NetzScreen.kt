package de.wachtl.scan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.wachtl.scan.model.Device
import de.wachtl.scan.model.DeviceKind
import de.wachtl.scan.model.ScanState

/** Dienste, die im Klartext laufen oder nicht ins Netz gehören. */
private val RISKY = setOf(21, 23, 445, 139, 5900, 3306, 5432)

/** Tab Netz, Bereich Geräte. */
@Composable
fun GeraeteScreen(state: ScanState, onOpenUrl: (String) -> Unit, onOpen: (String) -> Unit) {
    when (state) {
        is ScanState.Idle -> Hint(
            "Noch nicht gescannt",
            "Tippe oben auf Scannen. Die App prüft die 254 Adressen deines Netzes.",
        )
        is ScanState.Running -> Column(
            Modifier.fillMaxSize().padding(W.Pad),
            verticalArrangement = Arrangement.spacedBy(W.Gap),
        ) {
            Card {
                Text("Scan läuft", color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Progress(state.done, state.total)
                Spacer(Modifier.height(8.dp))
                Text(
                    "${state.done} von ${state.total} Adressen · ${state.found} Geräte gefunden",
                    color = W.Muted, fontSize = 13.sp,
                )
            }
        }
        is ScanState.Failed -> Hint("Scan nicht möglich", state.reason)
        is ScanState.Done -> DeviceList(state, onOpenUrl, onOpen)
    }
}

@Composable
private fun Progress(done: Int, total: Int) {
    val fraction = if (total == 0) 0f else done / total.toFloat()
    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(W.Bg)) {
        Box(
            Modifier.fillMaxWidth(fraction).fillMaxHeight()
                .clip(RoundedCornerShape(4.dp)).background(W.Blue)
        )
    }
}

@Composable
private fun DeviceList(state: ScanState.Done, onOpenUrl: (String) -> Unit, onOpen: (String) -> Unit) {
    if (state.devices.isEmpty()) {
        Hint("Keine Geräte gefunden", "Im Netz ${state.subnet} hat nichts geantwortet.")
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        item {
            SectionTitle(
                "Gefunden",
                "${state.devices.size} Geräte · ${state.seconds} s",
            )
        }
        items(state.devices) { device -> DeviceCard(device, onOpenUrl, onOpen) }
    }
}

@Composable
private fun DeviceCard(device: Device, onOpenUrl: (String) -> Unit, onOpen: (String) -> Unit) {
    val look = lookOf(device.kind)
    val web = device.ports.filter { it.webUrl(device.ip) != null }
    val other = device.ports.filter { it.webUrl(device.ip) == null }
    Card(modifier = Modifier.clickable { onOpen(device.ip) }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBox(look.fg, look.bg) {
                Icon(look.icon, null, tint = look.fg, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(device.ip, color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(subtitleOf(device), color = W.Muted, fontSize = 13.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (device.kind != DeviceKind.Unknown) {
                Badge(device.kind.label, look.fg, look.bg)
            }
        }

        device.snmp?.let { snmp ->
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(W.Bg).padding(10.dp)
            ) {
                Text(
                    "SNMP antwortet auf \"${snmp.community}\"",
                    color = if (snmp.community in listOf("public", "private")) W.Bad else W.Ink,
                    fontSize = 12.sp, fontWeight = FontWeight.Bold,
                )
                if (snmp.descr.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(snmp.descr, color = W.Muted, fontSize = 12.sp, lineHeight = 17.sp,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        if (web.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                web.forEach { port ->
                    PortChip("${port.port} · ${port.service}", clickable = true) {
                        port.webUrl(device.ip)?.let(onOpenUrl)
                    }
                }
            }
        }
        if (other.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            val risky = other.any { it.port in RISKY }
            Text(
                "Weitere Dienste: " + other.joinToString(" · ") { "${it.port} ${it.service}" },
                color = if (risky) W.Bad else W.Muted,
                fontSize = 12.sp,
            )
        }
        if (web.isEmpty() && other.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Antwortet, aber kein geprüfter Port offen.", color = W.Muted, fontSize = 13.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text("Antippen für Details, MAC und Zugang ›", color = W.Blue, fontSize = 12.sp,
            fontWeight = FontWeight.Bold)
    }
}
