package de.wachtl.scan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.wachtl.scan.model.Device
import de.wachtl.scan.model.DeviceKind
import de.wachtl.scan.model.TopologyState
import de.wachtl.scan.EasyState
import de.wachtl.scan.PortFindState
import de.wachtl.scan.scan.SnmpAuth
import de.wachtl.scan.unifi.Unifi

private val DEFAULT_COMMUNITIES = listOf("public", "private")
private val RISKY = setOf(21, 23, 445, 139, 5900, 3306, 5432)

/**
 * Das Gerät im Detail: alles, was die App über eine Adresse weiß, auf einem Schirm.
 *
 * Hier steht auch die MAC-Adresse – die liest Android seit Version 10 nicht mehr selbst aus,
 * sie stammt aus der ARP-Tabelle des Gateways (nur nach einem Topologie-Lauf). Und hier wird
 * die Zugangs-Community dieses einen Geräts eingetragen, um seine Ports zu lesen.
 */
@Composable
fun DeviceDetailScreen(
    device: Device,
    topology: TopologyState,
    deviceAuth: SnmpAuth?,
    authError: String?,
    busy: Boolean,
    easy: Map<String, EasyState>,
    portFind: PortFindState?,
    unifi: Unifi.Snapshot?,
    onOpenUrl: (String) -> Unit,
    onSetAuth: (SnmpAuth) -> Unit,
    onClearAuth: () -> Unit,
    onReadTopology: () -> Unit,
    onReadEasy: (String, String) -> Unit,
    onFindPort: (String) -> Unit,
    onClose: () -> Unit,
) {
    val look = lookOf(device.kind)
    val mac = topology.macOf(device.ip)
    val attachment = topology.attachmentOf(mac)
    val readSwitch = topology.switches.firstOrNull { it.ip == device.ip }
    var entry by remember(device.ip) { mutableStateOf((deviceAuth as? SnmpAuth.V2c)?.community.orEmpty()) }
    val hasWeb = device.ports.any { it.port == 80 }
    val accessTabs = buildList { add("Community"); add("SNMPv3"); if (hasWeb) add("Weboberfläche") }
    val suggestWeb = hasWeb && device.snmp == null &&
        (device.vendor?.contains("TP-Link", ignoreCase = true) == true || easy.containsKey(device.ip))
    var accessTab by remember(device.ip) {
        mutableStateOf(when { deviceAuth is SnmpAuth.V3 -> 1; suggestWeb -> 2; else -> 0 })
    }
    val uClient = unifi?.clientByIp(device.ip)
    val easySwitches = easy.values.mapNotNull { it.snapshot }.filter { it.ip != device.ip }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        Row(
            Modifier.fillMaxWidth().then(pressable { onClose() }.first).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(IcBack, null, tint = W.Blue, modifier = Modifier.size(20.dp))
            Text("Zurück zur Liste", color = W.Blue, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }

        // Kopf
        Card {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconBox(look.fg, look.bg) {
                    Icon(look.icon, null, tint = look.fg, modifier = Modifier.size(22.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(device.displayName, color = W.Ink, fontSize = 17.sp, fontWeight = FontWeight.Black)
                    Text(device.ip, color = W.Muted, fontSize = 13.sp)
                }
                if (device.kind != DeviceKind.Unknown) Badge(device.kind.label, look.fg, look.bg)
            }
        }

        // Steckbrief
        SectionTitle("Steckbrief")
        ListGroup {
            KeyValue("Adresse", device.ip)
            Divider()
            KeyValue(
                "MAC-Adresse",
                mac ?: "unbekannt",
                hint = if (mac == null)
                    "Android liest sie seit Version 10 nicht aus. Nach einem Topologie-Lauf " +
                        "stammt sie aus der ARP-Tabelle des Gateways – dafür muss das Gateway " +
                        "auf SNMP antworten."
                else null,
            )
            device.name?.let {
                Divider(); KeyValue("Name (DNS)", it)
            }
            device.vendor?.let {
                Divider(); KeyValue("Hersteller", it)
            }
            Divider()
            KeyValue("Eingestuft als", "${device.kind.label} (${device.kindSource.label})")
            if (attachment != null) {
                Divider()
                val vlan = attachment.port.pvid?.let { " · VLAN $it" }.orEmpty()
                KeyValue(
                    "Angeschlossen an",
                    "${attachment.switchName} · ${attachment.port.label}$vlan",
                    hint = if (attachment.port.macs.isEmpty()) null else "Am Switch an diesem Port gelernt.",
                )
            }
            if (attachment == null && uClient != null && !uClient.wired) {
                Divider()
                val ap = unifi.deviceByMac(uClient.apMac)?.name ?: uClient.apMac ?: "Access Point"
                KeyValue(
                    "Verbunden über",
                    "WLAN · $ap" + (uClient.essid?.let { " · $it" } ?: "") + (uClient.vlan?.let { " · VLAN $it" } ?: ""),
                    hint = "Laut UniFi-Controller.",
                )
            }
            portFind?.result?.port?.let { port ->
                Divider()
                val sw = easy[portFind.switchIp]?.snapshot
                val pvid = sw?.ports?.getOrNull(port - 1)?.pvid?.let { " · VLAN $it" }.orEmpty()
                KeyValue(
                    "Erreichbar über",
                    "${sw?.info?.model ?: portFind.switchIp} · Port $port$pvid",
                    hint = "Per Portsuche gemessen; hängt dort ein weiterer Switch, ist es der Weg dorthin.",
                )
            }
        }

        // Dienste
        val web = device.ports.filter { it.webUrl(device.ip) != null }
        val other = device.ports.filter { it.webUrl(device.ip) == null }
        SectionTitle("Offene Dienste", "${device.ports.size}")
        if (device.ports.isEmpty()) {
            Card { Text("Antwortet, aber kein geprüfter Port offen.", color = W.Muted, fontSize = 13.sp) }
        } else {
            Card {
                if (web.isNotEmpty()) {
                    Text("Weboberfläche – antippen öffnet den Browser", color = W.Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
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
                    if (web.isNotEmpty()) Spacer(Modifier.height(10.dp))
                    val risky = other.any { it.port in RISKY }
                    Text(
                        "Weitere Dienste: " + other.joinToString(" · ") { "${it.port} ${it.service}" },
                        color = if (risky) W.Bad else W.Muted, fontSize = 12.sp, lineHeight = 17.sp,
                    )
                }
            }
        }

        // SNMP
        device.snmp?.let { snmp ->
            SectionTitle("SNMP")
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Antwortet auf", color = W.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Badge(
                        snmp.community,
                        if (snmp.community in DEFAULT_COMMUNITIES) W.Bad else W.Ok,
                        if (snmp.community in DEFAULT_COMMUNITIES) W.BadBg else W.OkBg,
                    )
                }
                if (snmp.descr.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(snmp.descr, color = W.Muted, fontSize = 12.sp, lineHeight = 17.sp)
                }
            }
        }

        // Ports des Switches, falls gelesen
        if (device.isInfrastructure) {
            SectionTitle("Ports und VLANs")
            if (readSwitch != null) {
                Card {
                    Text(
                        "${readSwitch.activePorts.size} von ${readSwitch.ports.size} Ports belegt",
                        color = W.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    )
                    readSwitch.activePorts.take(24).forEach { port ->
                        Spacer(Modifier.height(8.dp))
                        val attached = port.neighbours.firstOrNull()?.let { "LLDP: ${it.label}" }
                            ?: port.macs.mapNotNull { topology.macToIp[it] }.firstOrNull()?.let { "→ $it" }
                            ?: "${port.macs.size} Adressen"
                        val vlan = buildList {
                            port.pvid?.let { add("VLAN $it") }
                            if (port.taggedVlans.isNotEmpty()) add("getaggt " + port.taggedVlans.joinToString("/"))
                        }.joinToString(", ")
                        Text(port.label, color = W.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(
                            listOfNotNull(
                                port.speedMbit?.let { if (it >= 1000) "${it / 1000} GBit/s" else "$it MBit/s" },
                                vlan.takeIf { it.isNotBlank() },
                                if (port.isUplink) "Uplink" else null,
                                attached,
                            ).joinToString(" · "),
                            color = W.Muted, fontSize = 12.sp, lineHeight = 17.sp,
                        )
                    }
                    readSwitch.gaps.forEach {
                        Spacer(Modifier.height(6.dp))
                        Text("Lücke: $it", color = W.Amber, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                }
            } else {
                Card {
                    Text(
                        if (device.snmp != null)
                            "Noch nicht gelesen. Der Knopf unten fragt Schnittstellen, " +
                                "VLANs, Adresstabelle und LLDP-Nachbarn ab."
                        else
                            "Dieses Gerät antwortet noch nicht auf SNMP. Unten die Lese-Community " +
                                "eintragen, dann lassen sich die Ports lesen.",
                        color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp,
                    )
                    if (device.snmp != null) {
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton(if (busy) "Wird gelesen …" else "Ports lesen",
                            enabled = !busy, onClick = onReadTopology)
                    }
                }
            }
        }

        // Portsuche an Easy-Smart-Switches
        if (attachment == null && easySwitches.isNotEmpty()) {
            PortFindCard(device.ip, easySwitches, portFind, onFindPort)
        }

        // Zugang dieses Geräts
        SectionTitle("Zugang dieses Geräts", deviceAuth?.label)
        ChipRow(accessTabs, accessTab.coerceAtMost(accessTabs.lastIndex)) { accessTab = it }
        when (accessTab.coerceAtMost(accessTabs.lastIndex)) {
            0 -> Card {
                Text(
                    "Eine eigene SNMP-Lese-Community nur für dieses Gerät. Damit liest die App " +
                        "seine Ports, auch wenn es auf die allgemeinen Communities nicht antwortet. " +
                        "Nur im Speicher, nicht abgelegt.",
                    color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = entry,
                    onValueChange = { entry = it.trim() },
                    singleLine = true,
                    label = { Text("Lese-Community für ${device.ip}") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                PrimaryButton(
                    if (busy) "Prüfe …" else "Übernehmen und prüfen",
                    enabled = entry.isNotBlank() && !busy,
                ) { onSetAuth(SnmpAuth.V2c(entry)) }
            }
            1 -> Card {
                Text(
                    "Benutzer, Authentifizierung und Verschlüsselung, wie am Gerät eingerichtet. " +
                        "Stimmt etwas nicht, sagt das Gerät, was: Benutzer unbekannt, Passwort falsch " +
                        "oder Verschlüsselung verlangt.",
                    color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp,
                )
                Spacer(Modifier.height(10.dp))
                V3Form("Übernehmen und prüfen", busy, deviceAuth as? SnmpAuth.V3) { onSetAuth(it) }
            }
            else -> EasySmartCard(device.ip, easy[device.ip], onReadEasy)
        }
        if (accessTab < 2) {
            authError?.let {
                Card {
                    Text("Prüfung fehlgeschlagen", color = W.Bad, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(it, color = W.Ink, fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
            if (deviceAuth != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Eingetragen: ${deviceAuth.label}", color = W.Muted, fontSize = 12.sp,
                        modifier = Modifier.weight(1f))
                    TextAction("entfernen", W.Bad) { onClearAuth(); entry = "" }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun KeyValue(key: String, value: String, hint: String? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(key, color = W.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(value, color = W.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        if (hint != null) {
            Spacer(Modifier.height(3.dp))
            Text(hint, color = W.Muted, fontSize = 11.sp, lineHeight = 16.sp)
        }
    }
}
