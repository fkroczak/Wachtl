package de.wachtl.scan.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Baut ein Vektor-Symbol aus SVG-Pfaden im 24er-Raster. */
private fun icon(name: String, vararg paths: String, evenOdd: Boolean = false): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        paths.forEach { d ->
            addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                fill = SolidColor(Color.White),
                pathFillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
            )
        }
    }.build()

/** Das Wachtl-Zeichen aus brand/render.py, auf 24 Punkte gebracht. */
val WachtlMark: ImageVector = ImageVector.Builder("WachtlMark", 24.dp, 24.dp, 64f, 64f).apply {
    addPath(
        PathParser().parsePathString(
            "M30 14 C46 14 58 26 60 40 C50 52 40 56 30 56 C18 56 8 47 8 35 C8 23 18 14 30 14Z " +
                "M18 29a2.8 2.8 0 1 0 5.6 0a2.8 2.8 0 1 0 -5.6 0Z"
        ).toNodes(),
        fill = SolidColor(Color.White), pathFillType = PathFillType.EvenOdd,
    )
    addPath(PathParser().parsePathString("M8.6 30 L2 33.5 L8.4 37Z").toNodes(), fill = SolidColor(Color.White))
    addPath(PathParser().parsePathString("M27 14.5 C26 8.5 22 5 16 5 C19 8 21 11 22 15.5Z").toNodes(), fill = SolidColor(Color.White))
    addPath(PathParser().parsePathString("M13.4 6a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0 -5.2 0Z").toNodes(), fill = SolidColor(Color.White))
}.build()

val IcHome = icon("home", "M12 3 3 10.5V21h6v-6h6v6h6V10.5Z")
val IcNetz = icon(
    "netz",
    "M12 3a3 3 0 00-1 5.8V11H7a3 3 0 00-3 3v.2a3 3 0 102 0V14a1 1 0 011-1h4v-2.2A3 3 0 0012 3zm6 8h-4v-.2a3 3 0 10-2 0V13a1 1 0 011 1h5a3 3 0 102-.8A3 3 0 0018 11z",
)
val IcWlan = icon(
    "wlan",
    "M12 18a1.5 1.5 0 110 3 1.5 1.5 0 010-3Zm-4.2-2.8a6 6 0 018.4 0l-1.4 1.4a4 4 0 00-5.6 0Zm-2.8-2.9a10 10 0 0114 0l-1.4 1.4a8 8 0 00-11.2 0ZM2.2 9.5a14 14 0 0119.6 0l-1.4 1.4a12 12 0 00-16.8 0Z",
)
val IcShield = icon("shield", "M12 1 3 5v6c0 5 3.8 9.4 9 11 5.2-1.6 9-6 9-11V5Zm-1 6h2v2h-2Zm0 4h2v5h-2Z")
val IcSwitch = icon("switch", "M4 7h16v4H4zm0 6h16v4H4z")
val IcKey = icon("key", "M7 14a3 3 0 110-6 3 3 0 010 6Zm5.6-4A6 6 0 101 11a6 6 0 0011.6 1H15v3h3v-3h3v-2Z")
val IcGlobe = icon(
    "globe",
    "M12 2a10 10 0 100 20 10 10 0 000-20Zm0 2c.8 1 1.5 3 1.8 5h-3.6c.3-2 1-4 1.8-5Zm-7.7 7h3.8a17 17 0 000 2H4.3a8 8 0 010-2Zm11.6 0h3.8a8 8 0 010 2h-3.8a17 17 0 000-2ZM10.2 15h3.6c-.3 2-1 4-1.8 5-.8-1-1.5-3-1.8-5Z",
)
val IcPhone = icon("phone", "M7 2h10a2 2 0 012 2v16a2 2 0 01-2 2H7a2 2 0 01-2-2V4a2 2 0 012-2Zm0 3v13h10V5Z")
val IcHelp = icon(
    "help",
    "M12 2a10 10 0 100 20 10 10 0 000-20Zm1 15h-2v-2h2Zm1.9-7.5-.9.9c-.7.7-1 1.2-1 2.1h-2v-.5c0-.9.4-1.7 1-2.3l1.2-1.2a1.5 1.5 0 10-2.6-1H8.6a3.5 3.5 0 116 2Z",
)
val IcPlan = icon("plan", "M3 3h8v7H3Zm10 0h8v4h-8ZM3 12h8v9H3Zm10 -3h8v12h-8Z")
val IcDoc = icon("doc", "M6 2h9l5 5v15H6Zm8 1.5V8h4.5ZM8 13h8v1.6H8Zm0 3h8v1.6H8Z")
