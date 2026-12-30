package de.wachtl.scan.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Farben und Maße der Wachtl-Oberfläche (siehe brand/render.py, server/wachtl/static/app.css). */
object W {
    val Blue = Color(0xFF0060E0)
    val Ink = Color(0xFF15171A)
    val Bg = Color(0xFFF1F3F5)
    val Card = Color(0xFFFFFFFF)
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

    val Gap = 14.dp
    val Pad = 16.dp
    val Radius = 14.dp
    /** Kleinstes Touch-Ziel, wie im Entwurf. */
    val Touch = 44.dp
}
