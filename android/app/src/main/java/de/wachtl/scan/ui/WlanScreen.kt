package de.wachtl.scan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.wachtl.scan.model.Severity
import de.wachtl.scan.wifi.*

/** Tab WLAN, Bereich Verbindung: was über die eigene Verbindung messbar ist. */
@Composable
fun VerbindungScreen(info: WifiInfoSnapshot?, aps: List<Ap>, onHunt: () -> Unit) {
    if (info == null) {
        Hint("Kein WLAN verbunden", "Verbinde das Handy mit dem WLAN, das du prüfen willst.")
        return
    }
    val level = SignalLevel.of(info.rssi)
    val own = WifiAdvisor.networks(aps).firstOrNull { it.ssid == info.ssid }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(info.ssid, color = W.Ink, fontSize = 17.sp, fontWeight = FontWeight.Black,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${info.band} · Kanal ${info.channel}", color = W.Muted, fontSize = 13.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${info.rssi} dBm", color = info.signalFg, fontSize = 22.sp, fontWeight = FontWeight.Black)
                    Text(level.label, color = info.signalFg, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(level.hint, color = W.Muted, fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
            PrimaryButton("Diesen Access Point orten", onClick = onHunt)
        }

        SectionTitle("Messwerte")
        ListGroup {
            ListRow("Verbindungsrate", "mit dem Access Point ausgehandelt",
                leading = { IconBox(W.Info, W.InfoBg) { Icon(IcNetz, null, tint = W.Info, modifier = Modifier.size(20.dp)) } },
                trailing = { Text("${info.linkMbps} Mbit/s", color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold) })
            Divider()
            ListRow("Frequenz", "${info.freqMhz} MHz",
                leading = { IconBox(W.Muted, Color(0xFFF1F3F5)) { Icon(IcGlobe, null, tint = W.Muted, modifier = Modifier.size(20.dp)) } })
            if (own != null) {
                Divider()
                ListRow(
                    "Access Points dieser SSID",
                    "${own.apsAbove(WifiAdvisor.OVERLAP_DBM).size} davon hier über ${WifiAdvisor.OVERLAP_DBM} dBm",
                    leading = { IconBox(W.Ok, W.OkBg) { Icon(IcWlan, null, tint = W.Ok, modifier = Modifier.size(20.dp)) } },
                    trailing = { Text("${own.aps.size}", color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold) })
            }
        }

        Card {
            Text("So sind die dBm-Werte zu lesen", color = W.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            listOf(
                "-40 und stärker" to "sehr nah am AP, Leistung vermutlich zu hoch",
                "-41 bis -60" to "sehr gut, volle Datenrate",
                "-61 bis -67" to "gut, trägt auch Sprache – Ziel für den Zellrand",
                "-68 bis -75" to "brauchbar für Daten, knapp für Sprache",
                "-76 bis -85" to "schwach, Abdeckung reicht nicht sicher",
                "schwächer als -85" to "praktisch unbrauchbar",
            ).forEach { (range, text) ->
                Row(Modifier.padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(range, color = W.Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(118.dp))
                    Text(text, color = W.Muted, fontSize = 12.sp, lineHeight = 17.sp)
                }
            }
        }
    }
}

/** Tab WLAN, Bereich Funknetze: AP-Erkennung je SSID. */
@Composable
fun FunknetzeScreen(
    aps: List<Ap>,
    blocker: WifiScanner.Blocker?,
    scanning: Boolean,
    diagnosis: WifiScanner.Diagnosis?,
    cooldownMs: Long,
    ageMs: Long?,
    info: WifiInfoSnapshot?,
    onRequestPermission: () -> Unit,
    onOpenSettings: (WifiScanner.Blocker) -> Unit,
    onHunt: (Ap) -> Unit,
) {
    if (blocker != null) {
        BlockerCard(blocker, onRequestPermission, onOpenSettings)
        return
    }
    if (aps.isEmpty()) {
        EmptyWithDiagnosis(scanning, diagnosis, onRequestPermission)
        return
    }
    val ownSsid = info?.ssid
    // Das verbundene Funkmodul: stärkster AP derselben SSID auf derselben Frequenz.
    val ownBssid = aps.filter { info != null && it.ssid == info.ssid && it.freqMhz == info.freqMhz }
        .maxByOrNull { it.rssi }?.bssid
    val colors = NetColors.of(aps, ownSsid)
    // Das verbundene Netz steht oben, dann nach Stärke.
    val nets = WifiAdvisor.networks(aps).sortedByDescending { it.ssid == ownSsid }
    val deviceCount = aps.map { it.deviceId }.distinct().size
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        if (cooldownMs > 0 && !scanning) {
            item { ThrottleBanner(cooldownMs, ageMs) }
        }
        item {
            SectionTitle("In Reichweite", "${nets.size} Netze · $deviceCount Access Points")
            Spacer(Modifier.height(4.dp))
            Text(
                "Je Band ein Funkmodul; die zwei Bänder eines APs sind ein Gerät. " +
                    "Funkmodul antippen, um es zu orten.",
                color = W.Muted, fontSize = 12.sp, lineHeight = 17.sp,
            )
            Spacer(Modifier.height(4.dp))
        }
        items(nets) { n ->
            val single = n.accessPoints.size == 1 && n.accessPoints.first().radios.size == 1
            Card(
                modifier = if (single) Modifier.clickable { onHunt(n.strongest) } else Modifier
            ) {
                val own = n.ssid == ownSsid
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.width(5.dp).height(20.dp).clip(RoundedCornerShape(3.dp))
                        .background(colors[n.ssid] ?: NetColors.Hidden))
                    Text(n.ssid, color = if (own) NetColors.Own else W.Ink, fontSize = 15.sp,
                        fontWeight = if (own) FontWeight.Black else FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (own) Badge("verbunden", NetColors.Own, W.InfoBg)
                    Text("${n.strongest.rssi} dBm",
                        color = colorFor(n.strongest.rssi), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "${n.accessPoints.size} Access Point${if (n.accessPoints.size == 1) "" else "s"} · " +
                        n.bands.joinToString(", ") { it.label } + " · " + n.strongest.security.label +
                        if (n.strongest.hasFastRoaming) " · 802.11r" else "",
                    color = W.Muted, fontSize = 12.sp,
                )
                // Je physischem AP ein Block, darunter seine Funkmodule (Bänder).
                if (!single) {
                    n.accessPoints.forEach { ap ->
                        Spacer(Modifier.height(10.dp))
                        Text("AP …${ap.label.takeLast(5)}", color = W.Ink, fontSize = 12.sp,
                            fontWeight = FontWeight.Bold)
                        ap.radios.forEach { radio -> RadioRow(radio, radio.bssid == ownBssid) { onHunt(radio) } }
                    }
                }
            }
        }
    }
}

/** Eine Zeile für ein Funkmodul (ein Band) eines Access Points, antippbar zum Orten. */
@Composable
private fun RadioRow(radio: Ap, connected: Boolean, onHunt: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onHunt() }.heightIn(min = W.Touch)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(radio.band.label, color = if (connected) NetColors.Own else W.Muted, fontSize = 12.sp,
            fontWeight = if (connected) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.width(60.dp))
        Text(
            "Kanal ${radio.channel} · ${radio.widthMhz} MHz" + if (connected) " · verbunden" else "",
            color = if (connected) NetColors.Own else W.Muted, fontSize = 12.sp,
            fontWeight = if (connected) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.weight(1f))
        Text("${radio.rssi} dBm", color = colorFor(radio.rssi), fontSize = 12.sp,
            fontWeight = FontWeight.Bold)
        Text("orten ›", color = W.Blue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * Hinweis auf Androids Scan-Drosselung statt einer Fehlermeldung.
 *
 * Android erlaubt im Vordergrund nur etwa vier Scans in zwei Minuten. Statt "abgelehnt" zu
 * zeigen, steht hier, wann der nächste geht und wie alt die angezeigte Liste ist.
 */
@Composable
private fun ThrottleBanner(cooldownMs: Long, ageMs: Long?) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.WarnBg).padding(12.dp)
    ) {
        Column {
            Text("Android drosselt WLAN-Scans", color = Color(0xFFA8690A), fontSize = 13.sp,
                fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(3.dp))
            Text(
                "Nächster Scan in ${(cooldownMs + 999) / 1000} s. " +
                    (ageMs?.let { "Angezeigt: Stand von vor ${it / 1000} s. " } ?: "") +
                    "Das System lässt im Vordergrund nur etwa vier Scans in zwei Minuten zu; " +
                    "dauerhaft schneller geht es nur mit abgeschalteter WLAN-Scan-Drosselung in " +
                    "den Entwickleroptionen.",
                color = W.Muted, fontSize = 12.sp, lineHeight = 17.sp,
            )
        }
    }
}

/** Tab WLAN, Bereich Optimierung: Empfehlungen aus den Messwerten. */
@Composable
fun OptimierungScreen(
    aps: List<Ap>,
    info: WifiInfoSnapshot?,
    blocker: WifiScanner.Blocker?,
    onRequestPermission: () -> Unit,
    onOpenSettings: (WifiScanner.Blocker) -> Unit,
) {
    if (blocker != null) {
        BlockerCard(blocker, onRequestPermission, onOpenSettings)
        return
    }
    val advice = WifiAdvisor.advise(aps, info?.ssid, info?.rssi)
    if (aps.isEmpty()) {
        Hint("Noch nichts gemessen", "Erst im Bereich Funknetze scannen, dann wertet die App die Lage aus.")
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        item {
            Card {
                Text(
                    if (advice.isEmpty()) "Keine Auffälligkeiten an diesem Punkt"
                    else "${advice.size} Empfehlung${if (advice.size == 1) "" else "en"}",
                    color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                Text(WifiAdvisor.coverageNote(), color = W.Muted, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
        items(advice) { a -> AdviceCard(a) }
    }
}

@Composable
private fun AdviceCard(a: Advice) {
    val (fg, bg, label) = when (a.severity) {
        Severity.High -> Triple(W.Bad, W.BadBg, "Wichtig")
        Severity.Medium -> Triple(Color(0xFFA8690A), W.WarnBg, "Mittel")
        Severity.Low -> Triple(W.Muted, Color(0xFFF1F3F5), "Hinweis")
    }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(a.title, color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Badge(label, fg, bg)
        }
        Spacer(Modifier.height(8.dp))
        Labelled("Gemessen", a.evidence)
        Spacer(Modifier.height(6.dp))
        Labelled("Empfehlung", a.action)
        if (a.unifi != null || a.huawei != null) {
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFEEF0F3)))
            Spacer(Modifier.height(10.dp))
            a.unifi?.let { Labelled("UniFi", it) }
            if (a.unifi != null && a.huawei != null) Spacer(Modifier.height(6.dp))
            a.huawei?.let { Labelled("Huawei", it) }
        }
    }
}

@Composable
private fun Labelled(label: String, text: String) {
    Column {
        Text(label.uppercase(), color = W.Muted, fontSize = 11.sp,
            fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
        Spacer(Modifier.height(2.dp))
        Text(text, color = W.Ink, fontSize = 13.sp, lineHeight = 19.sp)
    }
}

/**
 * Leere Liste, aber mit Zahlen statt Vermutungen.
 *
 * Wenn ein Gerät trotz erteilter Berechtigung nichts liefert, hilft nur zu sehen, was das
 * System tatsächlich meldet: welche Freigaben gelten, ob die Standortdienste laufen, wie viele
 * Einträge im Zwischenspeicher stehen und wie alt der jüngste ist.
 */
@Composable
private fun EmptyWithDiagnosis(
    scanning: Boolean,
    diagnosis: WifiScanner.Diagnosis?,
    onRequestPermission: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        Card {
            Text(
                if (scanning) "Scan läuft" else "Noch keine Funknetze",
                color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                if (scanning) "Android misst gerade. Das dauert einige Sekunden."
                else "Tippe oben auf Scannen. Kommt danach nichts, lehnt Android den Scan ab: " +
                    "Es erlaubt im Vordergrund nur etwa vier Scans in zwei Minuten. Dauerhaft " +
                    "schneller geht es nur, wenn in den Entwickleroptionen des Handys die " +
                    "WLAN-Scan-Drosselung abgeschaltet wird.",
                color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp,
            )
        }
        if (diagnosis != null) {
            SectionTitle("Was das System meldet")
            ListGroup {
                DiagnosisRow("Standort-Berechtigung", diagnosis.fineLocation,
                    "nötig für Netznamen und Liste")
                Divider()
                DiagnosisRow("Geräte in der Nähe", diagnosis.nearbyDevices,
                    "ab Android 13 nötig")
                Divider()
                DiagnosisRow("Standortdienste", diagnosis.locationServices,
                    "Systemschalter, nicht die App")
                Divider()
                DiagnosisRow("WLAN eingeschaltet", diagnosis.wifiOn, null)
                Divider()
                ListRow(
                    "Einträge im Zwischenspeicher",
                    diagnosis.ageMs?.let { "jüngster vor ${it / 1000} s" }
                        ?: "noch nichts gemessen",
                    trailing = {
                        Text("${diagnosis.results}", color = W.Ink, fontSize = 15.sp,
                            fontWeight = FontWeight.Bold)
                    },
                )
            }
            if (!diagnosis.fineLocation || !diagnosis.nearbyDevices) {
                PrimaryButton("Berechtigungen erteilen", onClick = onRequestPermission)
            }
        }
    }
}

@Composable
private fun DiagnosisRow(label: String, ok: Boolean, note: String?) {
    ListRow(
        label,
        note,
        trailing = {
            Badge(
                if (ok) "ja" else "nein",
                if (ok) W.Ok else W.Bad,
                if (ok) W.OkBg else W.BadBg,
            )
        },
    )
}

/**
 * Sagt genau, warum keine Funknetze zu sehen sind, und führt zur passenden Einstellung.
 *
 * Eine leere Liste ohne Erklärung ist die schlechteste Auskunft: Dann sucht man den Fehler
 * im Netz, obwohl ein Schalter im Handy zu ist.
 */
@Composable
internal fun BlockerCard(
    blocker: WifiScanner.Blocker,
    onRequest: () -> Unit,
    onOpenSettings: (WifiScanner.Blocker) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        Card {
            Text(blocker.title, color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(blocker.text, color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp)
            Spacer(Modifier.height(12.dp))
            when (blocker) {
                WifiScanner.Blocker.Permission ->
                    PrimaryButton("Berechtigung erteilen", onClick = onRequest)
                WifiScanner.Blocker.LocationOff ->
                    PrimaryButton("Standorteinstellungen öffnen") { onOpenSettings(blocker) }
                WifiScanner.Blocker.WifiOff ->
                    PrimaryButton("WLAN-Einstellungen öffnen") { onOpenSettings(blocker) }
            }
        }
    }
}

private fun colorFor(rssi: Int): Color = when (SignalLevel.of(rssi)) {
    SignalLevel.TooStrong, SignalLevel.Excellent, SignalLevel.Good -> W.Ok
    SignalLevel.Usable -> Color(0xFFA8690A)
    else -> W.Bad
}
