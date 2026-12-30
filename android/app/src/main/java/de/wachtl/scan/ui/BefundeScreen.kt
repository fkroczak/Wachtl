package de.wachtl.scan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import de.wachtl.scan.model.Finding
import de.wachtl.scan.model.ScanState
import de.wachtl.scan.model.Severity
import de.wachtl.scan.UnifiState
import de.wachtl.scan.scan.SnmpAuth

/** Standard-Communities. Wer sie stehen lässt, gibt die Konfiguration seines Netzes preis. */
private val DEFAULT_COMMUNITIES = listOf("public", "private")

/** Befunde, soweit sie sich aus dem Scan ergeben. */
fun findingsFrom(devices: List<Device>): List<Finding> = buildList {
    devices.filter { it.snmp?.community in DEFAULT_COMMUNITIES }.forEach { d ->
        add(
            Finding(
                "SNMP mit Standard-Community (${d.ip})",
                "${d.displayName} antwortet auf \"${d.snmp?.community}\". Damit liest jeder im " +
                    "Netz Ports, VLANs, Nachbarn und Seriennummern aus. Eigene Community " +
                    "setzen, den Zugriff auf die Verwaltungsadressen beschränken und, wo " +
                    "möglich, auf SNMPv3 mit Authentifizierung wechseln.",
                Severity.High,
            )
        )
    }
    devices.filter { d -> d.ports.any { it.port == 23 } }.forEach { d ->
        add(
            Finding(
                "Telnet offen (${d.ip})",
                "Port 23 überträgt Benutzer und Passwort im Klartext. Telnet abschalten, " +
                    "SSH nutzen.",
                Severity.High,
            )
        )
    }
    devices.filter { d -> d.ports.any { it.port == 21 } }.forEach { d ->
        add(
            Finding(
                "FTP offen (${d.ip})",
                "Port 21 ist unverschlüsselt. Auf SFTP oder FTPS umstellen.",
                Severity.Medium,
            )
        )
    }
    devices.filter { d -> d.ports.any { it.port == 3389 } }.forEach { d ->
        add(
            Finding(
                "Fernwartung erreichbar (${d.ip})",
                "RDP ist im Netz offen. Zugriff auf bekannte Quellen begrenzen und " +
                    "Mehrfaktor-Anmeldung einrichten.",
                Severity.Medium,
            )
        )
    }
    devices.filter { d -> d.ports.any { it.port == 5900 } }.forEach { d ->
        add(
            Finding(
                "VNC erreichbar (${d.ip})",
                "VNC ist oft ohne Verschlüsselung und mit schwachem Passwort eingerichtet. " +
                    "Über einen Tunnel führen oder abschalten.",
                Severity.Medium,
            )
        )
    }
    devices.filter { d -> d.ports.any { it.port == 3306 || it.port == 5432 } }.forEach { d ->
        add(
            Finding(
                "Datenbank im Netz erreichbar (${d.ip})",
                "Eine Datenbank sollte nur für ihre Anwendung erreichbar sein, nicht für das " +
                    "ganze Netz.",
                Severity.Medium,
            )
        )
    }
    devices.filter { d -> d.ports.any { it.port == 445 || it.port == 139 } }.forEach { d ->
        add(
            Finding(
                "Dateifreigabe erreichbar (${d.ip})",
                "SMB ist im Netz offen. Freigaben und Zugriffsrechte prüfen.",
                Severity.Low,
            )
        )
    }
}

/** Tab Befunde, Bereich Liste. */
@Composable
fun BefundeScreen(state: ScanState, extraFindings: List<Finding> = emptyList()) {
    val devices = (state as? ScanState.Done)?.devices
    if (devices.isNullOrEmpty()) {
        Hint(
            "Noch keine Befunde",
            "Scanne zuerst das Netz. Die Befunde entstehen aus den offenen Diensten und aus " +
                "dem, was SNMP preisgibt.",
        )
        return
    }
    val findings = findingsFrom(devices) + extraFindings

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        SectionTitle(
            "Aus dem Scan",
            "${findings.size} Befunde",
            metaColor = if (findings.any { it.severity == Severity.High }) W.Bad else W.Muted,
        )
        if (findings.isEmpty()) {
            Card {
                Text("Keine auffälligen Dienste gefunden.", color = W.Ink, fontSize = 14.sp,
                    fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Geprüft wurden die offenen Ports der ${devices.size} gefundenen Geräte " +
                        "und die SNMP-Standard-Communities.",
                    color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp,
                )
            }
        }
        findings.forEach { finding ->
            val (fg, bg, label) = when (finding.severity) {
                Severity.High -> Triple(W.Bad, W.BadBg, "Hoch")
                Severity.Medium -> Triple(W.Amber, W.WarnBg, "Mittel")
                Severity.Low -> Triple(W.Muted, Color(0xFFF1F3F5), "Niedrig")
            }
            Card {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(finding.title, color = W.Ink, fontSize = 15.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Badge(label, fg, bg)
                }
                Spacer(Modifier.height(6.dp))
                Text(finding.text, color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp)
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/**
 * Tab Befunde, Bereich Zugänge.
 *
 * Hier werden die SNMP-Communities gepflegt, mit denen der Scan es versucht. Ohne passende
 * Community bleibt der Netzbaum leer, weil die Geräte nichts über sich preisgeben.
 */
@Composable
fun ZugaengeScreen(
    state: ScanState,
    communities: List<String>,
    probeDefaults: Boolean,
    busy: Boolean,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
    onToggleDefaults: (Boolean) -> Unit,
    onOpenDevice: (String) -> Unit,
    onRetry: () -> Unit,
    v3Users: List<SnmpAuth.V3> = emptyList(),
    onAddV3: (SnmpAuth.V3) -> Unit = {},
    onRemoveV3: (String) -> Unit = {},
    unifi: UnifiState = UnifiState(),
    gateway: String? = null,
    onReadUnifi: (String, String, String) -> Unit = { _, _, _ -> },
    onForgetUnifiPin: () -> Unit = {},
) {
    val devices = (state as? ScanState.Done)?.devices.orEmpty()
    val answering = devices.filter { it.snmp != null }
    var entry by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        Card {
            Text("SNMP-Zugänge", color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Der Scan fragt jedes Gerät, das nach Infrastruktur aussieht, mit diesen " +
                    "Communities. Antwortet eines, liest die App Name, Beschreibung und " +
                    "Hersteller aus – darauf baut die Einstufung und der Netzbaum auf. " +
                    "Lesezugriff genügt.",
                color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp,
            )
        }

        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Standard-Communities durchprobieren", color = W.Ink, fontSize = 14.sp,
                        fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "Probiert zusätzlich gängige Werkseinstellungen wie cisco, admin oder " +
                            "manager. Langsamer, und ein Treffer ist selbst ein Befund.",
                        color = W.Muted, fontSize = 12.sp, lineHeight = 17.sp,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    if (probeDefaults) "an" else "aus",
                    color = if (probeDefaults) W.Ok else W.Muted,
                    fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = pressable { onToggleDefaults(!probeDefaults) }.first
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                        .background(if (probeDefaults) W.OkBg else Color(0xFFF1F3F5))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        SectionTitle("Wird versucht", "${communities.size}")
        ListGroup {
            communities.forEachIndexed { i, community ->
                if (i > 0) Divider()
                ListRow(
                    community,
                    if (community in DEFAULT_COMMUNITIES) "Standard – sollte im Netz nicht gelten"
                    else "eigene Angabe",
                    leading = {
                        IconBox(
                            if (community in DEFAULT_COMMUNITIES) W.Amber else W.Ok,
                            if (community in DEFAULT_COMMUNITIES) W.WarnBg else W.OkBg,
                        ) {
                            Icon(IcKey, null,
                                tint = if (community in DEFAULT_COMMUNITIES) W.Amber else W.Ok,
                                modifier = Modifier.size(20.dp))
                        }
                    },
                    trailing = {
                        if (community !in DEFAULT_COMMUNITIES) {
                            Text("entfernen", color = W.Bad, fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = pressable { onRemove(community) }.first
                                    .padding(horizontal = 4.dp, vertical = 8.dp))
                        }
                    },
                )
            }
        }

        Card {
            Text("Community hinzufügen", color = W.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = entry,
                onValueChange = { entry = it.trim() },
                singleLine = true,
                label = { Text("z. B. die Lese-Community des Kunden") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            PrimaryButton("Hinzufügen und erneut prüfen", enabled = entry.isNotBlank() && !busy) {
                onAdd(entry)
                entry = ""
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Die Angabe bleibt nur in dieser Sitzung im Speicher und wird nicht auf dem " +
                    "Gerät abgelegt.",
                color = W.Muted, fontSize = 12.sp, lineHeight = 17.sp,
            )
        }

        SectionTitle("Antwortet", "${answering.size} von ${devices.size}")
        if (devices.isEmpty()) {
            Card { Text("Noch nicht gescannt.", color = W.Muted, fontSize = 13.sp) }
        } else if (answering.isEmpty()) {
            Card {
                Text("Kein Gerät antwortet", color = W.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Das kann zwei Gründe haben: SNMP ist abgeschaltet, oder es gilt eine " +
                        "andere Community. Bei UniFi ist SNMP im Netzwerk-Controller unter " +
                        "Einstellungen › System abzuschalten oder zu setzen, bei Huawei " +
                        "über \"snmp-agent community read\".",
                    color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp,
                )
            }
        } else {
            ListGroup {
                answering.forEachIndexed { i, device ->
                    if (i > 0) Divider()
                    val look = lookOf(device.kind)
                    ListRow(
                        "${device.displayName} · ${device.ip}",
                        device.snmp?.descr?.takeIf { it.isNotBlank() } ?: device.kind.label,
                        leading = {
                            IconBox(look.fg, look.bg) {
                                Icon(look.icon, null, tint = look.fg, modifier = Modifier.size(20.dp))
                            }
                        },
                        trailing = {
                            Badge(
                                device.snmp?.community.orEmpty(),
                                if (device.snmp?.community in DEFAULT_COMMUNITIES) W.Bad else W.Ok,
                                if (device.snmp?.community in DEFAULT_COMMUNITIES) W.BadBg else W.OkBg,
                            )
                        },
                        onClick = { onOpenDevice(device.ip) },
                    )
                }
            }
        }

        SecondaryButton(
            if (busy) "Prüfung läuft …" else "Erneut prüfen",
            enabled = devices.isNotEmpty() && !busy,
            onClick = onRetry,
        )
        Spacer(Modifier.height(4.dp))

        SectionTitle("SNMPv3-Benutzer", if (v3Users.isEmpty()) null else "${v3Users.size}")
        Card {
            Text(
                "Abgesicherte Switches (Huawei, HPE/Aruba, Cisco) sprechen oft nur noch v3. Diese " +
                    "Benutzer probiert der nächste Scan bei jedem Gerät, das nach Infrastruktur aussieht " +
                    "und auf keine Community antwortet. Für ein einzelnes Gerät geht das auch in seinen Details.",
                color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp,
            )
            v3Users.forEach { u ->
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(u.label, color = W.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f))
                    TextAction("entfernen", W.Bad) { onRemoveV3(u.user) }
                }
            }
            Spacer(Modifier.height(10.dp))
            V3Form("Benutzer hinzufügen", busy = false) { onAddV3(it) }
        }

        SectionTitle("UniFi")
        UnifiCard(unifi, gateway, onReadUnifi, onForgetUnifiPin)
    }
}
