package de.wachtl.scan.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.wachtl.scan.wifi.HuntState
import de.wachtl.scan.wifi.SignalLevel

/**
 * Einen Access Point orten. Aus dBm lässt sich keine Entfernung rechnen, deshalb arbeitet
 * der Bildschirm mit der Veränderung beim Gehen: wärmer oder kälter.
 */
@Composable
fun HuntScreen(state: HuntState, onReset: () -> Unit, onStop: () -> Unit) {
    val target = state.target ?: return
    val now = state.current

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        Card {
            Text(target.ssid.ifBlank { "verstecktes Netz" }, color = W.Ink, fontSize = 15.sp,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("…${target.bssid.takeLast(8)} · ${target.band} · Kanal ${target.channel}",
                color = W.Muted, fontSize = 12.sp)
        }

        // große Anzeige mit Richtungshinweis
        Card {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    now?.let { "$it" } ?: "–",
                    color = now?.let { colorForHunt(it) } ?: W.Muted,
                    fontSize = 56.sp, fontWeight = FontWeight.Black,
                )
                Text("dBm", color = W.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                val trend = state.trendDb
                val (label, fg, bg) = when {
                    state.lost -> Triple("nicht mehr zu hören", W.Bad, W.BadBg)
                    trend == null -> Triple("misst …", W.Muted, Color(0xFFF1F3F5))
                    trend >= HuntState.NOISE_DB -> Triple("wärmer  +$trend dB", W.Ok, W.OkBg)
                    trend <= -HuntState.NOISE_DB -> Triple("kälter  $trend dB", W.Bad, W.BadBg)
                    else -> Triple("gleich", W.Muted, Color(0xFFF1F3F5))
                }
                Badge(label, fg, bg)
            }
        }

        if (state.samples.size >= 2) {
            Card {
                Text("Verlauf", color = W.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Sparkline(state.samples)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text("-100 dBm", color = W.Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    Text("-20 dBm", color = W.Muted, fontSize = 11.sp, textAlign = TextAlign.End)
                }
            }
        }

        ListGroup {
            ListRow(
                "Stärkster Punkt bisher",
                state.best?.let { SignalLevel.of(it).label } ?: "noch nichts gemessen",
                trailing = {
                    Text(state.best?.let { "$it dBm" } ?: "–", color = W.Ink,
                        fontSize = 15.sp, fontWeight = FontWeight.Bold)
                },
            )
            Divider()
            ListRow(
                "Messwerte",
                if (target.connected) "etwa einer je Sekunde"
                else "je Scan, von Android begrenzt",
                trailing = { Text("${state.samples.size}", color = W.Ink, fontSize = 15.sp,
                    fontWeight = FontWeight.Bold) },
            )
        }

        if (state.throttled) {
            Card {
                Text("Android drosselt die Scans", color = W.Ink, fontSize = 14.sp,
                    fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Für fremde Access Points erlaubt Android nur vier Scans in zwei Minuten, " +
                        "die Anzeige steht dann still. Schneller messen geht nur, wenn du in den " +
                        "Entwickleroptionen des Handys die WLAN-Scan-Drosselung abschaltest. " +
                        "Beim verbundenen Access Point gilt die Grenze nicht.",
                    color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp,
                )
            }
        }

        Card {
            Text("So findest du den Access Point", color = W.Ink, fontSize = 14.sp,
                fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            listOf(
                "Aus dBm lässt sich keine Entfernung rechnen. Wände, Metall und Decken " +
                    "verfälschen den Wert um 20 dB und mehr – es zählt nur wärmer oder kälter.",
                "Langsam gehen und bei jedem Halt zwei, drei Sekunden warten, bis sich der " +
                    "Wert beruhigt hat.",
                "Für die Richtung einmal um die eigene Achse drehen: Dein Körper schirmt ab, " +
                    "der stärkste Wert zeigt grob zum Access Point.",
                "Am stärksten Punkt nach oben suchen – APs hängen meist über der " +
                    "Zwischendecke oder an der Wand dicht unter der Decke.",
            ).forEachIndexed { i, text ->
                Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${i + 1}.", color = W.Blue, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(text, color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { PrimaryButton("Zurücksetzen", onClick = onReset) }
            Box(Modifier.weight(1f)) { PrimaryButton("Beenden", onClick = onStop) }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** Kurve der letzten Messwerte, -100 bis -20 dBm von unten nach oben. */
@Composable
private fun Sparkline(samples: List<Int>) {
    Canvas(Modifier.fillMaxWidth().height(90.dp)) {
        val lo = -100f
        val hi = -20f
        val w = size.width
        val h = size.height
        // Hilfslinie bei -67 dBm, dem Zielwert für den Zellrand
        val edgeY = h - ((-67f - lo) / (hi - lo)) * h
        drawLine(Color(0xFFE4E7EB), Offset(0f, edgeY), Offset(w, edgeY), strokeWidth = 2f)

        if (samples.size < 2) return@Canvas
        val stepX = w / (samples.size - 1).toFloat()
        val path = Path()
        samples.forEachIndexed { i, value ->
            val clamped = value.coerceIn(lo.toInt(), hi.toInt()).toFloat()
            val x = i * stepX
            val y = h - ((clamped - lo) / (hi - lo)) * h
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, Color(0xFF0060E0), style = Stroke(width = 5f, cap = StrokeCap.Round))
    }
}

private fun colorForHunt(rssi: Int): Color = when (SignalLevel.of(rssi)) {
    SignalLevel.TooStrong, SignalLevel.Excellent, SignalLevel.Good -> W.Ok
    SignalLevel.Usable -> Color(0xFFA8690A)
    else -> W.Bad
}
