package de.wachtl.scan.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Farben und Maße der Wachtl-Oberfläche (siehe brand/render.py, server/wachtl/static/app.css). */
object W {
    val Blue = Color(0xFF0060E0)

    /** Dieselbe Farbe gedrückt – jedes Bedienelement muss zeigen, dass es getroffen wurde. */
    val BluePressed = Color(0xFF0048A8)
    val BlueDisabled = Color(0xFF9DB9E6)

    val Ink = Color(0xFF15171A)
    val InkPressed = Color(0xFF2C3138)
    val Bg = Color(0xFFF1F3F5)
    val BgPressed = Color(0xFFDDE2E7)
    val Card = Color(0xFFFFFFFF)
    val CardPressed = Color(0xFFEDF1F6)
    val Muted = Color(0xFF5B6168)
    val Line = Color(0xFFE4E7EB)
    val HeaderSub = Color(0xFFA3A9B1)
    val Seg = Color(0xFF262A30)

    val Ok = Color(0xFF0F7D57)
    val OkBg = Color(0xFFE4F5EE)
    val Warn = Color(0xFF8A5700)
    val WarnBg = Color(0xFFFBF0DE)
    val Bad = Color(0xFFB02121)
    val BadBg = Color(0xFFFDEEEE)
    val Info = Color(0xFF0B5CC2)
    val InfoBg = Color(0xFFE8F0FE)
    val Amber = Color(0xFFA8690A)

    val Gap = 14.dp
    val Pad = 16.dp
    val Radius = 14.dp

    /** Kleinstes Touch-Ziel, wie im Entwurf. */
    val Touch = 44.dp
}

/**
 * Setzt ein Material-Theme um die App.
 *
 * Ohne dieses Theme gibt es keine Tipp-Rückmeldung: Die Bedienelemente reagieren zwar,
 * zeigen es aber nicht. Zusätzlich färbt jedes Element in diesem Projekt seinen
 * Druckzustand selbst, damit die Rückmeldung nicht am Theme hängt.
 */
@Composable
fun WachtlTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = W.Blue,
            onPrimary = Color.White,
            background = W.Bg,
            onBackground = W.Ink,
            surface = W.Card,
            onSurface = W.Ink,
            error = W.Bad,
        ),
        content = content,
    )
}
