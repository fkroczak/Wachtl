package de.wachtl.scan.ui

import androidx.compose.foundation.background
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.wachtl.scan.model.Device
import de.wachtl.scan.model.Finding
import de.wachtl.scan.model.ScanState
import de.wachtl.scan.model.Severity

/** Befunde, soweit sie sich aus dem Scan ergeben. */
fun findingsFrom(devices: List<Device>): List<Finding> = buildList {
    devices.filter { d -> d.ports.any { it.port == 23 } }.forEach { d ->
        add(Finding("Telnet offen (${d.ip})",
            "Port 23 überträgt Benutzer und Passwort im Klartext. Telnet abschalten, SSH nutzen.",
            Severity.High))
    }
    devices.filter { d -> d.ports.any { it.port == 21 } }.forEach { d ->
        add(Finding("FTP offen (${d.ip})",
            "Port 21 ist unverschlüsselt. Auf SFTP oder FTPS umstellen.", Severity.Medium))
    }
    devices.filter { d -> d.ports.any { it.port == 445 || it.port == 139 } }.forEach { d ->
        add(Finding("Dateifreigabe erreichbar (${d.ip})",
            "SMB ist im Netz offen. Freigaben und Zugriffsrechte prüfen.", Severity.Low))
    }
}

@Composable
fun BefundeScreen(state: ScanState) {
    val devices = (state as? ScanState.Done)?.devices.orEmpty()
    val findings = findingsFrom(devices)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        if (devices.isEmpty()) {
            Hint("Noch keine Befunde", "Scanne zuerst das Netz, dann wertet die App die offenen Dienste aus.")
            return
        }
        SectionTitle("Aus dem Scan", "${findings.size} Befunde")
        if (findings.isEmpty()) {
            Card { Text("Keine auffälligen Dienste gefunden.", color = W.Ink, fontSize = 14.sp) }
        }
        findings.forEach { f ->
            val (fg, bg, label) = when (f.severity) {
                Severity.High -> Triple(W.Bad, W.BadBg, "Hoch")
                Severity.Medium -> Triple(Color(0xFFA8690A), W.WarnBg, "Mittel")
                Severity.Low -> Triple(W.Muted, Color(0xFFF1F3F5), "Niedrig")
            }
            Card {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(f.title, color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Badge(label, fg, bg)
                }
                Spacer(Modifier.height(6.dp))
                Text(f.text, color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp)
            }
        }
        SectionTitle("Zugänge")
        ListGroup {
            ListRow("SNMP-Zugänge", "Für Ports, VLANs und den Netzbaum",
                leading = { IconBox(W.Warn, W.WarnBg) { Icon(IcKey, null, tint = W.Warn, modifier = Modifier.size(20.dp)) } },
                trailing = { Badge("Folgt", W.Muted, Color(0xFFF1F3F5)) })
            Divider()
            ListRow("PDF-Bericht", "Scan, WLAN und Befunde als Dokument",
                leading = { IconBox(W.Info, W.InfoBg) { Icon(IcDoc, null, tint = W.Info, modifier = Modifier.size(20.dp)) } },
                trailing = { Badge("Folgt", W.Muted, Color(0xFFF1F3F5)) })
        }
    }
}
