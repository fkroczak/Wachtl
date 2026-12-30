package de.wachtl.scan.ui

import androidx.compose.foundation.background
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
import de.wachtl.scan.model.SwitchPort
import de.wachtl.scan.model.SwitchTopology
import de.wachtl.scan.model.TopologyState

/** Feste Farben je VLAN, damit dasselbe VLAN überall gleich aussieht. */
private val VLAN_COLORS = listOf(
    W.Info to W.InfoBg,
    W.Ok to W.OkBg,
    W.Amber to W.WarnBg,
    Color(0xFF6B3FA0) to Color(0xFFF0EAF8),
    Color(0xFF0F6E78) to Color(0xFFE2F2F4),
    Color(0xFF8A5700) to W.WarnBg,
)

private fun vlanColor(vlan: Int): Pair<Color, Color> =
    VLAN_COLORS[Math.floorMod(vlan, VLAN_COLORS.size)]

/**
 * Tab Netz, Bereich Topologie.
 *
 * Ohne gelesene Topologie steht hier, was die App aus dem Scan weiß. Nach dem Lesen über
 * SNMP stehen die Ports der Switches da, mit VLAN, Geschwindigkeit und dem, was daran hängt.
 */
@Composable
fun TopologieScreen(
    scan: ScanState,
    topology: TopologyState,
    gateway: String?,
    onRead: () -> Unit,
) {
    val devices = (scan as? ScanState.Done)?.devices
    if (devices.isNullOrEmpty()) {
        Hint("Noch kein Baum", "Scanne zuerst das Netz. Der Baum entsteht aus dem Ergebnis.")
        return
    }
    val byIp = devices.associateBy { it.ip }
    val candidates = devices.filter { it.snmp != null && it.isInfrastructure }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(W.Pad),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { ReadCard(topology, candidates.size, onRead) }

        if (topology.switches.isEmpty()) {
            item { OverviewFromScan(devices, gateway) }
            return@LazyColumn
        }

        topology.switches.forEach { sw ->
            item { SwitchCard(sw) }
            items(sw.ports.filter { it.up }) { port ->
                PortRow(port, sw, topology, byIp)
            }
            val down = sw.ports.count { !it.up }
            if (down > 0) {
                item {
                    Text(
                        "$down weitere Ports sind nicht belegt.",
                        color = W.Muted, fontSize = 12.sp,
                        modifier = Modifier.padding(start = 14.dp, top = 2.dp, bottom = 6.dp),
                    )
                }
            }
            if (sw.gaps.isNotEmpty()) {
                item { GapsCard(sw) }
            }
        }
    }
}

@Composable
private fun ReadCard(topology: TopologyState, candidates: Int, onRead: () -> Unit) {
    Card {
        Text("Ports und VLANs lesen", color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            when {
                topology.reading -> topology.progress ?: "liest …"
                topology.error != null -> topology.error
                topology.switches.isNotEmpty() ->
                    "${topology.switches.size} Geräte gelesen, " +
                        "${topology.macToIp.size} Adressen aus der ARP-Tabelle des Gateways."
                candidates == 0 ->
                    "Kein Gerät antwortet auf SNMP. Ohne SNMP lässt sich nicht sagen, welches " +
                        "Gerät an welchem Port hängt – trage unter Befunde › Zugänge die " +
                        "richtige Community ein."
                else ->
                    "$candidates Geräte antworten auf SNMP. Die App liest ihre Schnittstellen, " +
                        "die Bridge-Adresstabelle, die VLANs und die LLDP-Nachbarn. " +
                        "Das dauert je Gerät einige Sekunden."
            },
            color = if (topology.error != null) W.Bad else W.Muted,
            fontSize = 13.sp, lineHeight = 19.sp,
        )
        if (candidates > 0) {
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                when {
                    topology.reading -> "liest …"
                    topology.switches.isEmpty() -> "Topologie lesen"
                    else -> "Erneut lesen"
                },
                enabled = !topology.reading,
                onClick = onRead,
            )
        }
    }
}

/** Vor dem SNMP-Lauf: was allein aus dem Scan bekannt ist. */
@Composable
private fun OverviewFromScan(devices: List<Device>, gateway: String?) {
    val gatewayDevice = devices.firstOrNull { it.kind == DeviceKind.Gateway }
    val infrastructure = devices.filter { it.isInfrastructure && it.ip != gatewayDevice?.ip }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TreeRow(0, IcGlobe, W.Info, W.InfoBg, "Internet · WAN", "über das Gateway")
        if (gatewayDevice != null) {
            TreeRow(
                1, IcGlobe, W.Info, W.InfoBg,
                "${gatewayDevice.displayName} · ${gatewayDevice.ip}",
                listOfNotNull("Gateway laut Routing-Tabelle", gatewayDevice.vendor)
                    .joinToString(" · "),
            )
        } else {
            TreeRow(
                1, IcGlobe, W.Muted, Color(0xFFF1F3F5),
                gateway?.let { "Gateway · $it" } ?: "Gateway unbekannt",
                if (gateway != null) "antwortet nicht auf den Scan"
                else "keine Standardroute gefunden",
            )
        }
        infrastructure.forEach { device ->
            val look = lookOf(device.kind)
            TreeRow(
                2, look.icon, look.fg, look.bg,
                "${device.displayName} · ${device.ip}",
                listOfNotNull(device.kind.label, device.vendor,
                    "erkannt über ${device.kindSource.label}").joinToString(" · "),
            )
        }
    }
}

@Composable
private fun SwitchCard(sw: SwitchTopology) {
    Spacer(Modifier.height(4.dp))
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBox(W.Ok, W.OkBg) {
                Icon(IcSwitch, null, tint = W.Ok, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(sw.name, color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(sw.ip, sw.vendor).joinToString(" · "),
                    color = W.Muted, fontSize = 12.sp,
                )
            }
            Badge("${sw.activePorts.size}/${sw.ports.size}", W.Ok, W.OkBg)
        }
        val vlans = sw.usedVlans
        if (vlans.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                vlans.forEach { vlan ->
                    val (fg, bg) = vlanColor(vlan)
                    val name = sw.vlans[vlan]
                    Badge(if (name.isNullOrBlank()) "VLAN $vlan" else "$vlan · $name", fg, bg)
                }
            }
        }
    }
}

@Composable
private fun PortRow(
    port: SwitchPort,
    sw: SwitchTopology,
    topology: TopologyState,
    byIp: Map<String, Device>,
) {
    // Was hängt dran: zuerst LLDP, das ist eine Auskunft des Nachbarn selbst.
    val neighbour = port.neighbours.firstOrNull()
    val attached = port.macs.mapNotNull { mac ->
        topology.macToIp[mac]?.let { ip -> byIp[ip]?.displayName ?: ip }
    }.distinct()

    Row(Modifier.fillMaxWidth().padding(start = 14.dp)) {
        Card {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val look = when {
                    neighbour != null -> lookOf(neighbour.kind)
                    port.isUplink -> lookOf(DeviceKind.Switch)
                    else -> lookOf(DeviceKind.Unknown)
                }
                IconBox(look.fg, look.bg, size = 30) {
                    Icon(look.icon, null, tint = look.fg, modifier = Modifier.size(16.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(port.label, color = W.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        buildList {
                            port.speedMbit?.let {
                                add(if (it >= 1000) "${it / 1000} GBit/s" else "$it MBit/s")
                            }
                            if (port.alias != null && port.alias != port.name) add(port.name)
                            if (port.macs.isNotEmpty()) add("${port.macs.size} Adressen")
                        }.joinToString(" · ").ifBlank { "aktiv" },
                        color = W.Muted, fontSize = 12.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (port.isUplink) Badge("Uplink", W.Info, W.InfoBg)
            }

            val chips = buildList {
                port.pvid?.let { add(it to true) }
                port.taggedVlans.forEach { add(it to false) }
            }
            if (chips.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    chips.forEach { (vlan, untagged) ->
                        val (fg, bg) = vlanColor(vlan)
                        Badge(if (untagged) "VLAN $vlan" else "$vlan getaggt", fg, bg)
                    }
                }
            }

            if (neighbour != null) {
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(W.Bg).padding(10.dp)
                ) {
                    Text("LLDP: ${neighbour.label}", color = W.Ink, fontSize = 12.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val detail = listOf(neighbour.portDesc, neighbour.portId)
                        .firstOrNull { it.isNotBlank() }
                    if (detail != null) {
                        Text("an dessen Port $detail", color = W.Muted, fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (port.neighbours.size > 1) {
                        Text("und ${port.neighbours.size - 1} weitere", color = W.Muted, fontSize = 11.sp)
                    }
                }
            }

            if (attached.isNotEmpty() && neighbour == null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    attached.take(3).joinToString(" · ") +
                        if (attached.size > 3) " und ${attached.size - 3} weitere" else "",
                    color = W.Muted, fontSize = 12.sp, lineHeight = 17.sp,
                )
            } else if (port.macs.isNotEmpty() && attached.isEmpty() && neighbour == null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "${port.macs.size} gelernte Adressen, keine davon in der ARP-Tabelle des " +
                        "Gateways – das Gerät ist dann in einem anderen VLAN oder gerade still.",
                    color = W.Muted, fontSize = 11.sp, lineHeight = 16.sp,
                )
            }
        }
    }
}

@Composable
private fun GapsCard(sw: SwitchTopology) {
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, bottom = 6.dp)) {
        Card {
            Text("Was ${sw.name} nicht herausgibt", color = W.Ink, fontSize = 13.sp,
                fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            sw.gaps.forEach { gap ->
                Text("· $gap", color = W.Muted, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
    }
}

@Composable
internal fun TreeRow(
    depth: Int,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    fg: Color,
    bg: Color,
    title: String,
    subtitle: String,
) {
    Row(Modifier.fillMaxWidth().padding(start = (depth * 14).dp)) {
        Card {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconBox(fg, bg) { Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp)) }
                Column(Modifier.weight(1f)) {
                    Text(title, color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(subtitle, color = W.Muted, fontSize = 12.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
