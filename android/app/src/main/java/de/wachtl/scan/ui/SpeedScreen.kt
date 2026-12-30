package de.wachtl.scan.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.wachtl.scan.speed.Mos
import de.wachtl.scan.speed.SpeedResult
import de.wachtl.scan.speed.SpeedState
import de.wachtl.scan.speed.SpeedTargetKind
import de.wachtl.scan.speed.Throughput
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TIME = SimpleDateFormat("HH:mm", Locale.GERMANY)

/**
 * Tab WLAN, Bereich Tempo.
 *
 * Drei Ziele, weil die Antwort auf "das Netz ist langsam" davon abhängt, wo gemessen wird:
 * Hängt es am Funk, am Hausnetz oder an der Leitung nach draußen?
 */
@Composable
fun SpeedScreen(
    state: SpeedState,
    gateway: String?,
    customUrl: String,
    onCustomUrl: (String) -> Unit,
    onRun: (SpeedTargetKind) -> Unit,
    pingTargets: List<String>,
    onPing: (String) -> Unit,
    onForgetPing: (String) -> Unit,
) {
    var url by remember(customUrl) { mutableStateOf(customUrl) }
    var host by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        if (state.running) {
            Card {
                Text("Messung läuft", color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(state.step ?: "…", color = W.Muted, fontSize = 13.sp)
                state.partial?.let {
                    Spacer(Modifier.height(10.dp))
                    ResultBody(it)
                }
            }
        }

        SectionTitle("Wogegen messen")
        ListGroup {
            TargetRow(
                "Gateway",
                gateway?.let { "$it · Antwortzeit und Schwankung im Hausnetz" }
                    ?: "keine Standardroute gefunden",
                enabled = gateway != null && !state.running,
            ) { onRun(SpeedTargetKind.Gateway) }
            Divider()
            TargetRow(
                "Internet",
                "Antwortzeit, Namensauflösung, Download und Upload",
                enabled = !state.running,
            ) { onRun(SpeedTargetKind.Internet) }
            Divider()
            TargetRow(
                "Eigene Datei",
                if (url.isBlank()) "erst eine Adresse eintragen"
                else "Download von $url",
                enabled = url.isNotBlank() && !state.running,
            ) { onRun(SpeedTargetKind.Custom) }
        }

        Card {
            Text("Eigene Ziele anpingen", color = W.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Name oder Adresse, optional mit Port: drucker.local, 192.168.1.10, " +
                    "nas:5001. Ohne Port sucht die App selbst einen offenen Dienst.",
                color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp,
            )
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it.trim() },
                    singleLine = true,
                    label = { Text("Ziel") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go,
                    ),
                    keyboardActions = KeyboardActions(onGo = {
                        if (host.isNotBlank() && !state.running) onPing(host)
                    }),
                    modifier = Modifier.fillMaxWidth(),
                )
                PrimaryButton("Pingen", enabled = host.isNotBlank() && !state.running) { onPing(host) }
            }
            if (pingTargets.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("Zuletzt", color = W.Muted, fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
                pingTargets.forEach { t ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(t, color = W.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f))
                        TextAction("erneut", enabled = !state.running) { onPing(t) }
                        TextAction("entfernen", W.Bad) { onForgetPing(t) }
                    }
                }
            }
        }

        Card {
            Text("Eigene Testdatei", color = W.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Eine große Datei im Kundennetz, etwa auf dem NAS oder auf dem " +
                    "Wachtl-Server. Damit misst du das Hausnetz, ohne dass Daten nach " +
                    "draußen gehen – und siehst, ob das WLAN oder die Leitung bremst.",
                color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = url,
                onValueChange = { url = it.trim(); onCustomUrl(url) },
                singleLine = true,
                label = { Text("http://… oder https://…") },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (state.error != null) {
            Card { Text(state.error, color = W.Bad, fontSize = 13.sp, lineHeight = 19.sp) }
        }

        if (state.history.isNotEmpty()) {
            SectionTitle("Messungen", "${state.history.size}")
            state.history.forEach { result -> ResultCard(result) }
        }

        Card {
            Text("Wie gemessen wird", color = W.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Android lässt eine App keine ICMP-Pakete senden. Die Antwortzeit ist " +
                    "deshalb die Dauer eines TCP-Verbindungsaufbaus – etwas mehr als ein " +
                    "Ping, als Vergleichswert aber brauchbar. Die Sprachqualität ist eine " +
                    "Schätzung nach dem vereinfachten E-Modell aus Laufzeit, Schwankung und " +
                    "Verlust, kein gemessener Anruf. Die erste Sekunde jeder Übertragung " +
                    "zählt nicht mit, weil sich Fenstergröße und Funkrate erst einpendeln.",
                color = W.Muted, fontSize = 12.sp, lineHeight = 18.sp,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Der Internet-Test lädt Zufallsdaten von speed.cloudflare.com. Dabei " +
                    "verlässt nichts aus dem Kundennetz das Gerät außer der Verbindung " +
                    "selbst. Wer das nicht möchte, nimmt eine eigene Testdatei.",
                color = W.Muted, fontSize = 12.sp, lineHeight = 18.sp,
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun TargetRow(title: String, subtitle: String, enabled: Boolean, onClick: () -> Unit) {
    ListRow(
        title, subtitle,
        leading = {
            IconBox(if (enabled) W.Blue else W.Muted, if (enabled) W.InfoBg else W.Bg) {
                androidx.compose.material3.Icon(
                    IcGlobe, null,
                    tint = if (enabled) W.Blue else W.Muted,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
        trailing = { Badge(if (enabled) "messen" else "–", if (enabled) W.Blue else W.Muted,
            if (enabled) W.InfoBg else W.Bg) },
        onClick = if (enabled) onClick else null,
    )
}

@Composable
private fun ResultCard(result: SpeedResult) {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(result.targetLabel, color = W.Ink, fontSize = 15.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(TIME.format(Date(result.at)), color = W.Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(10.dp))
        ResultBody(result)
    }
}

@Composable
private fun ResultBody(result: SpeedResult) {
    result.download?.let { ThroughputBlock("Download", it) }
    result.upload?.let {
        Spacer(Modifier.height(10.dp))
        ThroughputBlock("Upload", it)
    }
    result.latency?.let { latency ->
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric("${latency.median ?: "–"}", "ms Antwort", Modifier.weight(1f))
            Metric("${latency.jitter ?: "–"}", "ms Schwankung", Modifier.weight(1f))
            Metric(
                "${latency.lossPercent}", "% Verlust", Modifier.weight(1f),
                if (latency.lossPercent > 0) W.Bad else W.Ink,
            )
        }
        latency.best?.let { best ->
            Spacer(Modifier.height(6.dp))
            Text(
                "bester $best ms · schlechtester ${latency.worst} ms · " +
                    "${latency.samples.size} von ${latency.attempts} Versuchen" +
                    (latency.via?.let { " · über $it" } ?: ""),
                color = W.Muted, fontSize = 11.sp,
            )
        } ?: latency.via?.let {
            Spacer(Modifier.height(6.dp))
            Text("keine Antwort · $it", color = W.Bad, fontSize = 11.sp)
        }
    }
    result.mos?.let { mos ->
        Spacer(Modifier.height(8.dp))
        val color = when {
            mos >= 4.0 -> W.Ok
            mos >= 3.6 -> W.Amber
            else -> W.Bad
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Sprachqualität", color = W.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Badge("%.1f · %s".format(mos, Mos.label(mos)), color,
                if (mos >= 4.0) W.OkBg else if (mos >= 3.6) W.WarnBg else W.BadBg)
        }
    }
    result.dnsMillis?.let {
        Spacer(Modifier.height(6.dp))
        Text("Namensauflösung $it ms", color = W.Muted, fontSize = 12.sp)
    }
}

@Composable
private fun ThroughputBlock(label: String, value: Throughput) {
    if (value.error != null) {
        Text("$label: ${value.error}", color = W.Bad, fontSize = 13.sp, lineHeight = 18.sp)
        return
    }
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("%.1f".format(value.mbitPerSecond), color = W.Ink, fontSize = 30.sp,
            fontWeight = FontWeight.Black)
        Text("MBit/s $label", color = W.Muted, fontSize = 13.sp,
            fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 5.dp))
    }
    if (value.steps.size >= 2) {
        Spacer(Modifier.height(6.dp))
        Bars(value.steps)
    }
    Spacer(Modifier.height(4.dp))
    Text(
        "%.1f MB in %.1f s".format(value.bytes / 1_000_000.0, value.millis / 1000.0),
        color = W.Muted, fontSize = 11.sp,
    )
}

/** Der Verlauf einer Übertragung: ein Strich je halbe Sekunde. */
@Composable
private fun Bars(steps: List<Double>) {
    val max = steps.max().coerceAtLeast(0.1)
    Canvas(Modifier.fillMaxWidth().height(40.dp)) {
        val gap = 3f
        val width = (size.width - gap * (steps.size - 1)) / steps.size
        steps.forEachIndexed { index, value ->
            val height = (value / max * size.height).toFloat().coerceAtLeast(2f)
            drawLine(
                color = W.Blue,
                start = Offset(index * (width + gap) + width / 2, size.height),
                end = Offset(index * (width + gap) + width / 2, size.height - height),
                strokeWidth = width.coerceAtMost(14f),
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun Metric(value: String, label: String, modifier: Modifier = Modifier, color: Color = W.Ink) {
    Column(
        modifier.clip(RoundedCornerShape(10.dp)).background(W.Bg).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, color = color, fontSize = 18.sp, fontWeight = FontWeight.Black)
        Text(label, color = W.Muted, fontSize = 11.sp, maxLines = 1)
    }
}
