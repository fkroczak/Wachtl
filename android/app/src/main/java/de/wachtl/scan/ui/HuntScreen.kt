package de.wachtl.scan.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.wachtl.scan.wifi.HuntMode
import de.wachtl.scan.wifi.HuntState
import de.wachtl.scan.wifi.SignalLevel
import kotlin.math.cos
import kotlin.math.sin

/**
 * Einen Access Point orten.
 *
 * Aus dBm lässt sich keine Entfernung rechnen, deshalb arbeitet der Bildschirm mit zwei
 * Dingen, die wirklich messbar sind: der Veränderung beim Gehen und der Richtung, die aus
 * der Abschirmung durch den eigenen Körper folgt.
 */
@Composable
fun HuntScreen(
    state: HuntState,
    onReset: () -> Unit,
    onStop: () -> Unit,
    onCalibrate: () -> Unit,
    onSweep: () -> Unit,
) {
    val target = state.target ?: return
    val now = state.current

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        Card {
            Text(target.label, color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(target.detail, color = W.Muted, fontSize = 12.sp)
        }

        when (state.mode) {
            HuntMode.Calibrate -> CalibrationCard(state)
            HuntMode.Sweep -> SweepCard(state)
            HuntMode.Track -> TrackCard(state, now)
        }

        if (state.mode == HuntMode.Track && state.bearing != null) {
            DirectionCard(state)
        }

        if (state.samples.size >= 2) {
            Card {
                Text("Verlauf", color = W.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Senkrecht -100 bis -20 dBm, graue Linie bei -67 dBm. Die Farbe folgt dem Wert.",
                    color = W.Muted, fontSize = 11.sp, lineHeight = 15.sp,
                )
                Spacer(Modifier.height(10.dp))
                Sparkline(state.samples)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text("älter", color = W.Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    Text("jetzt", color = W.Muted, fontSize = 11.sp, textAlign = TextAlign.End)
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
                "Eigene Streuung",
                if (state.noiseDb != null) "aus der Nullmessung"
                else "geschätzt – Nullmessung noch nicht gemacht",
                trailing = {
                    Text("±${state.thresholdDb} dB", color = W.Ink,
                        fontSize = 15.sp, fontWeight = FontWeight.Bold)
                },
            )
            Divider()
            ListRow(
                "Messwerte",
                if (target.connected) "etwa einer je Sekunde"
                else "je Scan, von Android begrenzt",
                trailing = {
                    Text("${state.samples.size}", color = W.Ink, fontSize = 15.sp,
                        fontWeight = FontWeight.Bold)
                },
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
                "Erst die Nullmessung: Halte das Handy so, wie du es beim Suchen hältst, " +
                    "und steh still. Daraus kommt die Schwelle, ab der eine Änderung zählt – " +
                    "allein die Hand verschiebt den Wert um mehrere dB.",
                "Dann die Richtung: Dreh dich langsam einmal im Kreis. Dein Körper schirmt " +
                    "ab, der stärkste Wert zeigt zum Access Point.",
                "Dem Pfeil folgen, langsam gehen und bei jedem Halt zwei, drei Sekunden " +
                    "warten, bis sich der Wert beruhigt hat.",
                "Am stärksten Punkt nach oben suchen – Access Points hängen meist über der " +
                    "Zwischendecke oder an der Wand dicht unter der Decke.",
            ).forEachIndexed { i, text ->
                Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${i + 1}.", color = W.Blue, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(text, color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
        }

        if (state.mode == HuntMode.Track) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) {
                    PrimaryButton(
                        if (state.noiseDb == null) "Nullmessung" else "Nullmessung neu",
                        onClick = onCalibrate,
                    )
                }
                Box(Modifier.weight(1f)) {
                    PrimaryButton(
                        if (state.bearing == null) "Richtung suchen" else "Richtung neu",
                        enabled = state.hasCompass,
                        onClick = onSweep,
                    )
                }
            }
            if (!state.hasCompass) {
                Text(
                    "Dieses Gerät hat keinen Lagesensor, deshalb ist keine Richtung bestimmbar.",
                    color = W.Muted, fontSize = 12.sp,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { SecondaryButton("Zurücksetzen", onClick = onReset) }
                Box(Modifier.weight(1f)) { SecondaryButton("Beenden", onClick = onStop) }
            }
        } else {
            SecondaryButton("Abbrechen", onClick = onReset)
        }
        Spacer(Modifier.height(4.dp))
    }
}

// ---------------------------------------------------------------- Karten
@Composable
private fun TrackCard(state: HuntState, now: Int?) {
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
            val threshold = state.thresholdDb
            val (label, fg, bg) = when {
                state.lost -> Triple("nicht mehr zu hören", W.Bad, W.BadBg)
                trend == null -> Triple("misst …", W.Muted, Color(0xFFF1F3F5))
                trend >= threshold -> Triple("wärmer  +$trend dB", W.Ok, W.OkBg)
                trend <= -threshold -> Triple("kälter  $trend dB", W.Bad, W.BadBg)
                else -> Triple("gleich  (±$threshold dB Streuung)", W.Muted, Color(0xFFF1F3F5))
            }
            Badge(label, fg, bg)
            state.spreadDb?.let {
                Spacer(Modifier.height(6.dp))
                Text("Schwankung gerade: $it dB", color = W.Muted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun CalibrationCard(state: HuntState) {
    Card {
        Text("Nullmessung läuft", color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            "Steh still und halte das Handy so, wie du es beim Suchen hältst. Die App misst, " +
                "wie stark der Wert allein durch Hand und Körper schwankt, und leitet daraus " +
                "ab, ab wann eine Änderung echte Bewegung bedeutet.",
            color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp,
        )
        Spacer(Modifier.height(12.dp))
        val fraction = state.calibrationSamples / HuntState.CALIBRATION_SAMPLES.toFloat()
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(W.Bg)) {
            Box(
                Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight()
                    .clip(RoundedCornerShape(4.dp)).background(W.Blue)
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "${state.calibrationSamples} von ${HuntState.CALIBRATION_SAMPLES} Messwerten",
            color = W.Muted, fontSize = 12.sp,
        )
    }
}

@Composable
private fun SweepCard(state: HuntState) {
    Card {
        Text("Dreh dich langsam einmal im Kreis", color = W.Ink, fontSize = 15.sp,
            fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            "Halte das Handy vor dem Körper und dreh dich auf der Stelle. Die App merkt sich " +
                "je Richtung den besten Wert. Weil dein Körper den Access Point abschirmt, " +
                "zeigt die stärkste Richtung zu ihm.",
            color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp,
        )
        Spacer(Modifier.height(14.dp))
        Compass(state, showArrow = false)
        Spacer(Modifier.height(10.dp))
        Text(
            "${state.sweep.size} von ${HuntState.SECTORS} Richtungen erfasst" +
                (state.sweepDepth?.let { " · Unterschied bisher $it dB" } ?: ""),
            color = W.Muted, fontSize = 12.sp,
        )
    }
}

@Composable
private fun DirectionCard(state: HuntState) {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Richtung", color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            if (state.bearingIsClear) {
                Badge("deutlich", W.Ok, W.OkBg)
            } else {
                Badge("unsicher", W.Amber, W.WarnBg)
            }
        }
        Spacer(Modifier.height(12.dp))
        Compass(state, showArrow = true)
        Spacer(Modifier.height(10.dp))
        Text(
            if (state.bearingIsClear)
                "Der Unterschied zwischen bester und schlechtester Richtung beträgt " +
                    "${state.sweepDepth} dB. Folge dem Pfeil."
            else
                "Der Unterschied beträgt nur ${state.sweepDepth ?: 0} dB und liegt damit im " +
                    "Bereich der eigenen Streuung (±${state.thresholdDb} dB). Hier ist keine " +
                    "Richtung erkennbar – das passiert, wenn der Access Point sehr nah ist, " +
                    "über der Decke hängt oder das Signal von mehreren Seiten reflektiert wird.",
            color = W.Muted, fontSize = 12.sp, lineHeight = 17.sp,
        )
    }
}

/**
 * Kompassscheibe: je Richtung ein Balken nach außen, dazu der Pfeil zum Access Point.
 *
 * Der Pfeil wird mitgedreht, wenn sich das Handy dreht, damit er im Raum stehen bleibt.
 */
@Composable
private fun Compass(state: HuntState, showArrow: Boolean) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(200.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val outer = size.minDimension / 2f - 6f
            val inner = outer * 0.32f

            drawCircle(W.Line, radius = outer, center = center, style = Stroke(width = 2f))
            drawCircle(W.Line, radius = inner, center = center, style = Stroke(width = 2f))

            val values = state.sweep
            val min = values.values.minOrNull()
            val max = values.values.maxOrNull()
            val heading = state.heading ?: 0f

            for (sector in 0 until HuntState.SECTORS) {
                val rssi = values[sector]
                // Oben auf dem Schirm ist immer die aktuelle Blickrichtung.
                val angle = HuntState.sectorCenter(sector) - heading - 90f
                val radians = Math.toRadians(angle.toDouble())
                val fraction = if (rssi == null || min == null || max == null || max == min) {
                    0f
                } else {
                    ((rssi - min).toFloat() / (max - min).toFloat()).coerceIn(0f, 1f)
                }
                val length = inner + (outer - inner) * (0.15f + 0.85f * fraction)
                val from = Offset(
                    center.x + cos(radians).toFloat() * inner,
                    center.y + sin(radians).toFloat() * inner,
                )
                val to = Offset(
                    center.x + cos(radians).toFloat() * length,
                    center.y + sin(radians).toFloat() * length,
                )
                drawLine(
                    color = if (rssi == null) W.Line else colorForHunt(rssi),
                    start = from,
                    end = to,
                    strokeWidth = 11f,
                    cap = StrokeCap.Round,
                )
            }

            if (showArrow && state.bearing != null) {
                val angle = state.bearing - heading - 90f
                rotate(degrees = angle + 90f, pivot = center) {
                    val arrow = Path().apply {
                        moveTo(center.x, center.y - inner * 0.9f)
                        lineTo(center.x - inner * 0.45f, center.y + inner * 0.5f)
                        lineTo(center.x, center.y + inner * 0.2f)
                        lineTo(center.x + inner * 0.45f, center.y + inner * 0.5f)
                        close()
                    }
                    drawPath(arrow, if (state.bearingIsClear) W.Blue else W.Amber)
                }
            }
        }
    }
}

/** Kurve der letzten Messwerte, Farbe je Wert. */
@Composable
private fun Sparkline(samples: List<Int>) {
    Canvas(Modifier.fillMaxWidth().height(90.dp)) {
        val lo = -100f
        val hi = -20f
        val w = size.width
        val h = size.height
        fun yOf(value: Int): Float {
            val clamped = value.coerceIn(lo.toInt(), hi.toInt()).toFloat()
            return h - ((clamped - lo) / (hi - lo)) * h
        }

        // Hilfslinie bei -67 dBm, dem Zielwert für den Zellrand
        drawLine(W.Line, Offset(0f, yOf(-67)), Offset(w, yOf(-67)), strokeWidth = 2f)

        if (samples.size < 2) return@Canvas
        val stepX = w / (samples.size - 1).toFloat()
        // Jedes Stück bekommt die Farbe seines Werts, damit die Kurve die Lage sofort zeigt.
        for (i in 0 until samples.size - 1) {
            drawLine(
                color = colorForHunt(samples[i + 1]),
                start = Offset(i * stepX, yOf(samples[i])),
                end = Offset((i + 1) * stepX, yOf(samples[i + 1])),
                strokeWidth = 5f,
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun colorForHunt(rssi: Int): Color = when (SignalLevel.of(rssi)) {
    SignalLevel.TooStrong, SignalLevel.Excellent, SignalLevel.Good -> W.Ok
    SignalLevel.Usable -> W.Amber
    else -> W.Bad
}
