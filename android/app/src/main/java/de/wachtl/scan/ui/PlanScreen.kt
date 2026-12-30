package de.wachtl.scan.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import de.wachtl.scan.PlanMetric
import de.wachtl.scan.PlanStage
import de.wachtl.scan.PlanUiState
import de.wachtl.scan.plan.Plan
import de.wachtl.scan.plan.SurveyPoint
import kotlin.math.roundToInt

/** Ab hier zählt ein Access Point als an diesem Punkt deutlich zu hören. */
private const val OVERLAP_DBM = -70

/**
 * Grundriss: Foto wählen, entzerren, Maßstab setzen, Messpunkte aufnehmen.
 *
 * Die Karte zeigt, wo wie viele Access Points gleichzeitig laut zu hören sind –
 * die Überlappung, aus der Roaming-Probleme entstehen.
 */
@Composable
fun PlanScreen(
    ui: PlanUiState,
    onPickImage: () -> Unit,
    onTap: (Float, Float) -> Unit,
    onUndo: () -> Unit,
    onApplyCorners: () -> Unit,
    onSkipCorners: () -> Unit,
    onApplyScale: (Float) -> Unit,
    onRemovePoint: () -> Unit,
    onMetric: (PlanMetric) -> Unit,
    onSsid: (String) -> Unit,
    onReset: () -> Unit,
) {
    if (ui.stage == PlanStage.Empty || ui.bitmap == null) {
        StartPlan(ui, onPickImage)
        return
    }

    Column(Modifier.fillMaxSize()) {
        Instructions(ui, onApplyCorners, onSkipCorners, onApplyScale, onUndo, onRemovePoint, onReset)
        ui.message?.let {
            Text(
                it,
                color = W.Bad,
                fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().background(W.BadBg).padding(horizontal = W.Pad, vertical = 10.dp),
            )
        }
        if (ui.stage == PlanStage.Survey && ui.plan != null) {
            MetricBar(ui, onMetric, onSsid)
        }
        PlanCanvas(
            bitmap = ui.bitmap,
            taps = ui.taps,
            plan = if (ui.stage == PlanStage.Survey) ui.plan else null,
            metric = ui.metric,
            ssid = ui.ssid,
            onTap = onTap,
            modifier = Modifier.weight(1f).fillMaxWidth().background(Color(0xFF22262B)),
        )
        if (ui.stage == PlanStage.Survey && ui.plan != null) {
            Legend(ui.metric)
        }
    }
}

// ---------------------------------------------------------------- Einstieg
@Composable
private fun StartPlan(ui: PlanUiState, onPickImage: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        Card {
            Text("Grundriss aufnehmen", color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Du brauchst keinen Plan vom Kunden. In gewerblichen Gebäuden hängen Flucht- " +
                    "und Rettungspläne an den Ausgängen und im Treppenhaus – fotografiere einen " +
                    "davon und wähle das Foto hier aus.",
                color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp,
            )
            Spacer(Modifier.height(12.dp))
            PrimaryButton("Bild auswählen", onClick = onPickImage)
        }
        Card {
            Text("Danach in drei Schritten", color = W.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            listOf(
                "Die vier Ecken des Plans antippen – das Foto wird geradegezogen.",
                "Zwei Punkte mit bekanntem Abstand antippen und das Maß eingeben, " +
                    "zum Beispiel eine Türbreite oder eine abgeschrittene Wand.",
                "Durch die Räume gehen und an jeder Stelle antippen, wo du stehst. " +
                    "Die App misst dort, was zu hören ist.",
            ).forEachIndexed { i, text ->
                Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${i + 1}.", color = W.Blue, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(text, color = W.Muted, fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
        }
        ui.message?.let { Hint("Hinweis", it) }
    }
}

// ---------------------------------------------------------------- Anleitung je Schritt
@Composable
private fun Instructions(
    ui: PlanUiState,
    onApplyCorners: () -> Unit,
    onSkipCorners: () -> Unit,
    onApplyScale: (Float) -> Unit,
    onUndo: () -> Unit,
    onRemovePoint: () -> Unit,
    onReset: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().background(W.Card).padding(horizontal = W.Pad, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (ui.stage) {
            PlanStage.Corners -> {
                Step(
                    "Schritt 1 von 3 · Ecken",
                    "Tippe die vier Ecken des Grundrisses an, im Uhrzeigersinn ab oben links. " +
                        "${ui.taps.size} von 4.",
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) {
                        PrimaryButton("Geradeziehen", enabled = ui.taps.size == 4 && !ui.busy,
                            onClick = onApplyCorners)
                    }
                    Box(Modifier.weight(1f)) {
                        SecondaryButton(
                            if (ui.taps.isEmpty()) "Ist schon gerade" else "Zurück",
                            onClick = if (ui.taps.isEmpty()) onSkipCorners else onUndo,
                        )
                    }
                }
            }
            PlanStage.Scale -> ScaleStep(ui, onApplyScale, onUndo)
            PlanStage.Survey -> {
                val plan = ui.plan
                Step(
                    "Messpunkte",
                    if (plan == null || plan.points.isEmpty())
                        "Geh dorthin, wo du messen willst, und tippe die Stelle auf dem Plan an."
                    else
                        "${plan.points.size} Messpunkte" +
                            (plan.metersPerPixel?.let { " · Maßstab steht" } ?: ""),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) {
                        SecondaryButton("Letzten löschen", enabled = !ui.busy &&
                            (plan?.points?.isNotEmpty() == true), onClick = onRemovePoint)
                    }
                    Box(Modifier.weight(1f)) {
                        SecondaryButton("Neuer Grundriss", onClick = onReset)
                    }
                }
            }
            PlanStage.Empty -> Unit
        }
        if (ui.busy) {
            Text("misst …", color = W.Blue, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ScaleStep(ui: PlanUiState, onApplyScale: (Float) -> Unit, onUndo: () -> Unit) {
    var meters by rememberSaveable { mutableStateOf("1.00") }
    Step(
        "Schritt 2 von 3 · Maßstab",
        "Tippe zwei Punkte an, deren Abstand du kennst – eine Türbreite, eine Wand, " +
            "eine abgeschrittene Strecke. ${ui.taps.size} von 2.",
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Abstand", color = W.Muted, fontSize = 13.sp)
        Box(
            Modifier
                .width(90.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(W.Bg)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            BasicTextField(
                value = meters,
                onValueChange = { input -> meters = input.filter { it.isDigit() || it == '.' || it == ',' } },
                singleLine = true,
                textStyle = TextStyle(color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                cursorBrush = SolidColor(W.Blue),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        }
        Text("Meter", color = W.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f)) {
            PrimaryButton(
                "Maßstab setzen",
                enabled = ui.taps.size == 2 && !ui.busy &&
                    meters.replace(',', '.').toFloatOrNull()?.let { it > 0f } == true,
                onClick = { meters.replace(',', '.').toFloatOrNull()?.let(onApplyScale) },
            )
        }
        Box(Modifier.weight(1f)) {
            SecondaryButton("Zurück", enabled = ui.taps.isNotEmpty(), onClick = onUndo)
        }
    }
}

@Composable
private fun Step(title: String, text: String) {
    Column {
        Text(title, color = W.Blue, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
        Spacer(Modifier.height(3.dp))
        Text(text, color = W.Ink, fontSize = 13.sp, lineHeight = 19.sp)
    }
}

// ---------------------------------------------------------------- Auswahl der Darstellung
@Composable
private fun MetricBar(ui: PlanUiState, onMetric: (PlanMetric) -> Unit, onSsid: (String) -> Unit) {
    val ssids = ui.plan?.ssids().orEmpty().take(6)
    Column(
        Modifier.fillMaxWidth().background(W.Card).padding(horizontal = W.Pad).padding(bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ChipRow(
            items = PlanMetric.entries.map { it.label },
            selected = PlanMetric.entries.indexOf(ui.metric),
            onSelect = { onMetric(PlanMetric.entries[it]) },
        )
        if (ssids.size > 1) {
            ChipRow(
                items = ssids,
                selected = ssids.indexOf(ui.ssid).coerceAtLeast(0),
                onSelect = { onSsid(ssids[it]) },
            )
        }
    }
}

@Composable
private fun Legend(metric: PlanMetric) {
    val entries = when (metric) {
        PlanMetric.Overlap -> listOf(
            "1 AP" to W.Ok,
            "2" to Color(0xFFA8690A),
            "3" to Color(0xFFD9730D),
            "4 und mehr" to W.Bad,
        )
        PlanMetric.Strength -> listOf(
            "besser -60" to W.Ok,
            "bis -67" to Color(0xFF4C9A2A),
            "bis -75" to Color(0xFFA8690A),
            "schwächer" to W.Bad,
        )
    }
    Row(
        Modifier.fillMaxWidth().background(W.Card).padding(horizontal = W.Pad, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        entries.forEach { (label, color) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(color))
                Text(label, color = W.Muted, fontSize = 11.sp)
            }
        }
    }
}

// ---------------------------------------------------------------- Zeichenfläche
@Composable
private fun PlanCanvas(
    bitmap: Bitmap,
    taps: List<Pair<Float, Float>>,
    plan: Plan?,
    metric: PlanMetric,
    ssid: String?,
    onTap: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    var zoom by remember(bitmap) { mutableFloatStateOf(1f) }
    var pan by remember(bitmap) { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(Size.Zero) }
    val dotRadius = with(LocalDensity.current) { 7.dp.toPx() }

    // Bild einpassen, dann Zoom und Verschiebung darauf
    fun scale(): Float {
        if (canvasSize == Size.Zero) return 1f
        val fit = minOf(canvasSize.width / image.width, canvasSize.height / image.height)
        return fit * zoom
    }

    fun origin(): Offset {
        val s = scale()
        return Offset(
            (canvasSize.width - image.width * s) / 2f + pan.x,
            (canvasSize.height - image.height * s) / 2f + pan.y,
        )
    }

    fun toImage(p: Offset): Offset {
        val s = scale()
        val o = origin()
        return Offset((p.x - o.x) / s, (p.y - o.y) / s)
    }

    fun toScreen(x: Float, y: Float): Offset {
        val s = scale()
        val o = origin()
        return Offset(o.x + x * s, o.y + y * s)
    }

    Canvas(
        modifier
            .pointerInput(bitmap) {
                detectTransformGestures { _, drag, gestureZoom, _ ->
                    zoom = (zoom * gestureZoom).coerceIn(1f, 8f)
                    pan += drag
                }
            }
            .pointerInput(bitmap) {
                detectTapGestures { position ->
                    val p = toImage(position)
                    if (p.x >= 0f && p.y >= 0f && p.x <= image.width && p.y <= image.height) {
                        onTap(p.x, p.y)
                    }
                }
            }
    ) {
        canvasSize = size
        val s = scale()
        val o = origin()
        drawImage(
            image = image,
            dstOffset = IntOffset(o.x.roundToInt(), o.y.roundToInt()),
            dstSize = IntSize((image.width * s).roundToInt(), (image.height * s).roundToInt()),
        )

        // Messpunkte
        plan?.points?.forEach { point ->
            val screen = toScreen(point.x, point.y)
            val color = colorFor(point, metric, ssid)
            drawCircle(Color.White, radius = dotRadius + 2f, center = screen)
            drawCircle(color, radius = dotRadius, center = screen)
        }

        // angetippte Hilfspunkte des laufenden Schritts
        taps.forEachIndexed { i, (x, y) ->
            val screen = toScreen(x, y)
            drawCircle(W.Blue, radius = dotRadius, center = screen)
            drawCircle(Color.White, radius = dotRadius, center = screen, style = Stroke(width = 3f))
            if (i > 0) {
                val previous = toScreen(taps[i - 1].first, taps[i - 1].second)
                drawLine(W.Blue, previous, screen, strokeWidth = 3f)
            }
        }
        if (taps.size == 4) {
            drawLine(W.Blue, toScreen(taps[3].first, taps[3].second),
                toScreen(taps[0].first, taps[0].second), strokeWidth = 3f)
        }
    }
}

private fun colorFor(point: SurveyPoint, metric: PlanMetric, ssid: String?): Color {
    val name = ssid ?: return W.Muted
    return when (metric) {
        PlanMetric.Overlap -> when (point.overlap(name, OVERLAP_DBM)) {
            0, 1 -> W.Ok
            2 -> Color(0xFFA8690A)
            3 -> Color(0xFFD9730D)
            else -> W.Bad
        }
        PlanMetric.Strength -> when (val best = point.best(name)) {
            null -> W.Muted
            else -> when {
                best >= -60 -> W.Ok
                best >= -67 -> Color(0xFF4C9A2A)
                best >= -75 -> Color(0xFFA8690A)
                else -> W.Bad
            }
        }
    }
}
