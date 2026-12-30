package de.wachtl.scan.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.wachtl.scan.model.ScanState
import de.wachtl.scan.model.Severity
import de.wachtl.scan.model.TopologyState
import de.wachtl.scan.speed.SpeedResult
import de.wachtl.scan.wifi.Advice
import de.wachtl.scan.wifi.Ap

/**
 * Tab Befunde, Bereich Bericht.
 *
 * Zeigt vorab, was im PDF landen wird. Was fehlt, steht ausgegraut da – so sieht man vor
 * dem Kundentermin, was noch zu messen ist, statt es hinterher im Bericht zu vermissen.
 */
@Composable
fun BerichtScreen(
    scan: ScanState,
    topology: TopologyState,
    aps: List<Ap>,
    advice: List<Advice>,
    speed: List<SpeedResult>,
    planPoints: Int,
    site: String,
    note: String,
    busy: Boolean,
    onSite: (String) -> Unit,
    onNote: (String) -> Unit,
    onExport: () -> Unit,
    extraFindings: List<de.wachtl.scan.model.Finding> = emptyList(),
) {
    val devices = (scan as? ScanState.Done)?.devices.orEmpty()
    val findings = findingsFrom(devices) + extraFindings

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        Card {
            Text("PDF-Bericht", color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Der Bericht entsteht auf dem Gerät; es gehen keine Daten nach draußen. " +
                    "Gespeichert wird über die Dateiauswahl des Systems, deshalb braucht " +
                    "die App keinen Zugriff auf den Speicher.",
                color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = site,
                onValueChange = onSite,
                singleLine = true,
                label = { Text("Kunde oder Standort") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = note,
                onValueChange = onNote,
                label = { Text("Bemerkung, erscheint auf der ersten Seite") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        SectionTitle("Was in den Bericht kommt")
        ListGroup {
            Part("Geräte und offene Dienste", devices.size, "noch nicht gescannt")
            Divider()
            Part(
                "Befunde", findings.size, "nichts gefunden",
                critical = findings.count { it.severity == Severity.High },
            )
            Divider()
            Part("Ports und VLANs", topology.switches.size, "Topologie noch nicht gelesen")
            Divider()
            Part("Funknetze", aps.map { it.ssid }.distinct().size, "WLAN noch nicht gescannt")
            Divider()
            Part("WLAN-Empfehlungen", advice.size, "keine Auffälligkeit")
            Divider()
            Part("Geschwindigkeit", speed.size, "noch nicht gemessen")
            Divider()
            Part("Messpunkte auf dem Grundriss", planPoints, "kein Grundriss aufgenommen")
        }

        PrimaryButton(
            if (busy) "Bericht wird erzeugt …" else "Als PDF speichern",
            enabled = !busy && devices.isNotEmpty(),
            onClick = onExport,
        )
        if (devices.isEmpty()) {
            Text(
                "Scanne zuerst das Netz – ohne Geräteliste hat der Bericht keinen Inhalt.",
                color = W.Muted, fontSize = 12.sp,
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun Part(label: String, count: Int, emptyHint: String, critical: Int = 0) {
    val has = count > 0
    ListRow(
        label,
        if (has) {
            if (critical > 0) "$count, davon $critical kritisch" else "$count"
        } else emptyHint,
        leading = {
            IconBox(
                if (has) W.Ok else W.Muted,
                if (has) W.OkBg else Color(0xFFF1F3F5),
            ) {
                Icon(
                    if (has) IcDoc else IcHelp, null,
                    tint = if (has) W.Ok else W.Muted,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        trailing = {
            Badge(
                if (has) "dabei" else "fehlt",
                if (has) W.Ok else W.Muted,
                if (has) W.OkBg else Color(0xFFF1F3F5),
            )
        },
    )
}
