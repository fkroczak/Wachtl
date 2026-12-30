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
import de.wachtl.scan.model.Severity

/**
 * Startseite mit Zahlen aus dem letzten Scan.
 *
 * Jeder Eintrag bekommt seine Zielseite als eigene Funktion übergeben, nicht als Nummer.
 * Mit Nummern verschiebt ein neuer Tab alle Ziele, und die Einträge führen falsch.
 */
@Composable
fun StartScreen(
    state: ScanState,
    extraFindings: List<de.wachtl.scan.model.Finding> = emptyList(),
    subnet: String,
    onScan: () -> Unit,
    onGeraete: () -> Unit,
    onZugaenge: () -> Unit,
    onBefunde: () -> Unit,
    onWlan: () -> Unit,
) {
    val devices = (state as? ScanState.Done)?.devices
    val infrastructure = devices?.count { it.isInfrastructure }
    val findings = devices?.let { findingsFrom(it) + extraFindings }
    val critical = findings?.count { it.severity == Severity.High }
    val openAccess = devices?.count { it.snmp?.community in listOf("public", "private") }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi(devices?.size?.toString() ?: "–", "Geräte", Modifier.weight(1f), onClick = onGeraete)
            Kpi(infrastructure?.toString() ?: "–", "Netzgeräte", Modifier.weight(1f), onClick = onGeraete)
            Kpi(
                findings?.size?.toString() ?: "–", "Befunde", Modifier.weight(1f),
                color = if ((critical ?: 0) > 0) W.Bad else W.Ink, onClick = onBefunde,
            )
            Kpi(
                openAccess?.toString() ?: "–", "Offen", Modifier.weight(1f),
                color = if ((openAccess ?: 0) > 0) W.Amber else W.Ink, onClick = onZugaenge,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val running = state is ScanState.Running
            PrimaryButton(
                if (running) "Scan läuft …" else "Netz scannen",
                enabled = !running,
                onClick = onScan,
            )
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

        SectionTitle("Zuerst erledigen")
        ListGroup {
            ListRow(
                "SNMP-Zugänge",
                when {
                    devices == null -> "nach dem Scan prüfbar"
                    openAccess != null && openAccess > 0 ->
                        "$openAccess Geräte antworten auf eine Standard-Community"
                    devices.any { it.snmp != null } -> "Zugang vorhanden"
                    else -> "kein Gerät antwortet – eigene Community eintragen"
                },
                leading = {
                    IconBox(W.Warn, W.WarnBg) {
                        Icon(IcKey, null, tint = W.Warn, modifier = Modifier.size(20.dp))
                    }
                },
                onClick = onZugaenge,
            )
            Divider()
            ListRow(
                "Befunde",
                when {
                    findings == null -> "nach dem Scan verfügbar"
                    findings.isEmpty() -> "nichts Auffälliges gefunden"
                    else -> "${findings.size} Befunde, davon ${critical ?: 0} kritisch"
                },
                leading = {
                    IconBox(W.Bad, W.BadBg) {
                        Icon(IcShield, null, tint = W.Bad, modifier = Modifier.size(20.dp))
                    }
                },
                onClick = onBefunde,
            )
            Divider()
            ListRow(
                "WLAN prüfen", "Kanäle, Signal und Empfehlungen",
                leading = {
                    IconBox(W.Info, W.InfoBg) {
                        Icon(IcWlan, null, tint = W.Info, modifier = Modifier.size(20.dp))
                    }
                },
                onClick = onWlan,
            )
        }

        Card {
            Text("Autorisierter Test", color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Diese App prüft nur das Netz, in dem das Handy selbst hängt, und baut dafür " +
                    "normale TCP-Verbindungen auf. Setze sie nur in Netzen ein, für die du " +
                    "beauftragt bist.",
                color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp,
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun Kpi(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    color: Color = W.Ink,
    onClick: (() -> Unit)? = null,
) {
    Card(modifier, onClick = onClick) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = color, fontSize = 22.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(6.dp))
            Text(label, color = W.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1)
        }
    }
}
