package de.wachtl.scan.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.wachtl.scan.wifi.Ap
import de.wachtl.scan.wifi.Band
import de.wachtl.scan.wifi.WifiInfoSnapshot
import de.wachtl.scan.wifi.WifiScanner

/**
 * Tab WLAN, Bereich Kanäle: das Spektrum je Band, wie es ein Spektrum-Analysator zeigt.
 *
 * Jeder Access Point steht als Glocke über seinem Kanal; die Breite ist die Kanalbreite,
 * die Höhe die Empfangsstärke. So sieht man auf einen Blick, wo sich Kanäle überlappen und
 * wo noch Platz ist – getrennt nach 2,4, 5 und 6 GHz, weil die Bänder sich nicht stören.
 */
@Composable
fun SpectrumScreen(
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
    if (aps.isEmpty()) {
        Hint("Noch nichts gemessen", "Erst im Bereich Funknetze scannen, dann steht hier das Spektrum.")
        return
    }
    // Das Funkmodul, mit dem das Handy verbunden ist – wird im Diagramm hervorgehoben.
    val ownBssid = aps.filter { info != null && it.ssid == info.ssid && it.freqMhz == info.freqMhz }
        .maxByOrNull { it.rssi }?.bssid
    val bands = Band.entries.filter { band -> aps.any { it.band == band } }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(W.Pad),
        verticalArrangement = Arrangement.spacedBy(W.Gap),
    ) {
        items(bands) { band ->
            val onBand = aps.filter { it.band == band }
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Spektrum ${band.label}", color = W.Ink, fontSize = 15.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("${onBand.map { it.deviceId }.distinct().size} AP · " +
                        "${onBand.map { it.channel }.distinct().size} Kanäle",
                        color = W.Muted, fontSize = 12.sp)
                }
                Spacer(Modifier.height(10.dp))
                BandSpectrum(onBand, ownBssid)
                Spacer(Modifier.height(10.dp))
                // Kurze Legende: welcher Kanal von wem, stärkster zuerst.
                onBand.sortedByDescending { it.rssi }.take(6).forEach { ap ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).padding(1.dp)) {
                            Canvas(Modifier.fillMaxSize()) {
                                drawRect(if (ap.bssid == ownBssid) W.Blue else Color(0xFF9AA0A6))
                            }
                        }
                        Text(ap.ssid.ifBlank { "verstecktes Netz" }, color = W.Ink, fontSize = 12.sp,
                            modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        Text("Kanal ${ap.channel} · ${ap.widthMhz} MHz", color = W.Muted, fontSize = 12.sp)
                        Text("${ap.rssi} dBm", color = colorForRssi(ap.rssi), fontSize = 12.sp,
                            fontWeight = FontWeight.Bold)
                    }
                }
                if (band == Band.G24) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Auf 2,4 GHz überschneidungsfrei nur 1, 6 und 11. Steht eine Glocke zwischen " +
                            "diesen Kanälen, überlappt sie mit beiden Nachbarn.",
                        color = W.Muted, fontSize = 12.sp, lineHeight = 17.sp,
                    )
                }
            }
        }
    }
}

/** Grenzen der dBm-Achse. */
private const val TOP_DBM = -30f
private const val FLOOR_DBM = -95f

@Composable
private fun BandSpectrum(aps: List<Ap>, ownBssid: String?) {
    val muted = Color(0xFF9AA0A6)
    val grid = Color(0xFFE4E7EB)
    val axisText = W.Muted.toArgb()

    Canvas(Modifier.fillMaxWidth().height(170.dp)) {
        val leftPad = 34f
        val bottomPad = 20f
        val plotW = size.width - leftPad
        val plotH = size.height - bottomPad

        fun y(dbm: Float): Float =
            ((TOP_DBM - dbm) / (TOP_DBM - FLOOR_DBM) * plotH).coerceIn(0f, plotH)

        // dBm-Gitter mit Beschriftung
        val labelPaint = Paint().apply {
            color = axisText; textSize = 9.5f * density; isAntiAlias = true
        }
        listOf(-40, -50, -60, -70, -80, -90).forEach { dbm ->
            val yy = y(dbm.toFloat())
            drawLine(grid, Offset(leftPad, yy), Offset(size.width, yy), strokeWidth = 1f)
            drawContext.canvas.nativeCanvas.drawText("$dbm", 2f, yy + 3.5f * density, labelPaint)
        }

        // Frequenzbereich: von der untersten bis zur obersten belegten Flanke, mit etwas Rand.
        val minF = (aps.minOf { it.freqMhz - it.widthMhz / 2 } - 8).toFloat()
        val maxF = (aps.maxOf { it.freqMhz + it.widthMhz / 2 } + 8).toFloat()
        val span = (maxF - minF).coerceAtLeast(1f)
        fun x(freq: Float): Float = leftPad + (freq - minF) / span * plotW

        // Kanalbeschriftung: je AP-Kanal eine Marke unten.
        aps.map { it.channel to it.freqMhz }.distinct().forEach { (ch, freq) ->
            val xx = x(freq.toFloat())
            drawLine(grid, Offset(xx, 0f), Offset(xx, plotH), strokeWidth = 0.6f)
            drawContext.canvas.nativeCanvas.drawText(
                "$ch", xx - 5f * density, size.height - 4f, labelPaint,
            )
        }

        // Jeder AP als Glocke (Trapez) über seinem Kanal.
        aps.sortedBy { it.rssi }.forEach { ap ->
            val own = ap.bssid == ownBssid
            val color = if (own) W.Blue else muted
            val centerF = ap.freqMhz.toFloat()
            val halfF = ap.widthMhz / 2f
            val base = plotH
            val peak = y(ap.rssi.toFloat())
            val xl = x(centerF - halfF)
            val xr = x(centerF + halfF)
            val shoulder = (xr - xl) * 0.18f
            val path = Path().apply {
                moveTo(xl, base)
                lineTo(xl + shoulder, peak)
                lineTo(xr - shoulder, peak)
                lineTo(xr, base)
                close()
            }
            drawPath(path, color.copy(alpha = if (own) 0.22f else 0.12f))
            drawPath(path, color.copy(alpha = if (own) 0.9f else 0.5f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = if (own) 2.2f else 1.3f))
        }
    }
}

private fun colorForRssi(rssi: Int): Color = when {
    rssi >= -60 -> W.Ok
    rssi >= -75 -> Color(0xFFA8690A)
    else -> W.Bad
}
