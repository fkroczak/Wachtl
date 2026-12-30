package de.wachtl.scan.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Baut ein Vektor-Symbol aus SVG-Pfaden im 24er-Raster.
 *
 * Wichtig bei Bögen: Die beiden Flags müssen einzeln stehen (`a 3 3 0 1 0 5.6 0`).
 * Die zusammengezogene Kurzform, die SVG erlaubt (`a3 3 0 110 5.6`), liest der Parser
 * von Compose falsch, und das Symbol zerfällt.
 */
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

/** Netz: ein Knoten oben, eine Sammelschiene, drei Geräte darunter. */
val IcNetz = icon(
    "netz",
    "M8 2.5h8v5H8Z",
    "M11.2 7.5h1.6v2.7h-1.6Z",
    "M3.5 10.2h17v1.7h-17Z",
    "M4.6 11.9h1.6v2.3H4.6Z",
    "M11.2 11.9h1.6v2.3h-1.6Z",
    "M17.8 11.9h1.6v2.3h-1.6Z",
    "M2.2 14.2h4.8v5.3H2.2Z",
    "M9.6 14.2h4.8v5.3H9.6Z",
    "M17 14.2h4.8v5.3H17Z",
)

/** WLAN: Punkt mit drei Bögen. */
val IcWlan = icon(
    "wlan",
    "M12 17.4 a 2 2 0 0 1 0 4 a 2 2 0 0 1 0 -4 Z",
    "M7.7 14.1 a 6.2 6.2 0 0 1 8.6 0 l -1.7 1.8 a 3.8 3.8 0 0 0 -5.2 0 Z",
    "M4.7 10.9 a 10.4 10.4 0 0 1 14.6 0 l -1.7 1.8 a 8 8 0 0 0 -11.2 0 Z",
    "M1.7 7.7 a 14.6 14.6 0 0 1 20.6 0 l -1.7 1.8 a 12.2 12.2 0 0 0 -17.2 0 Z",
)

val IcShield = icon("shield", "M12 1 3 5v6c0 5 3.8 9.4 9 11 5.2-1.6 9-6 9-11V5Zm-1 6h2v2h-2Zm0 4h2v5h-2Z")

val IcSwitch = icon("switch", "M4 7h16v4H4zm0 6h16v4H4z")

val IcKey = icon(
    "key",
    "M7.5 9 a 3 3 0 0 1 0 6 a 3 3 0 0 1 0 -6 Z m 0 1.8 a 1.2 1.2 0 0 0 0 2.4 a 1.2 1.2 0 0 0 0 -2.4 Z",
    "M11.6 11h9.4v2h-1.8v2.4h-2V13h-1.6v2.4h-2V13h-2Z",
    evenOdd = true,
)

val IcGlobe = icon(
    "globe",
    "M12 2 a 10 10 0 0 1 0 20 a 10 10 0 0 1 0 -20 Z m 0 2 a 8 8 0 0 0 0 16 a 8 8 0 0 0 0 -16 Z",
    "M11 2.4h2v19.2h-2Z",
    "M2.6 11h18.8v2H2.6Z",
    "M12 2 c 3 3 4.4 6.4 4.4 10 S 15 18.9 12 22 c -3 -3.1 -4.4 -6.4 -4.4 -10 S 9 5 12 2 Z " +
        "m 0 3.2 c -1.6 2 -2.4 4.4 -2.4 6.8 s 0.8 4.8 2.4 6.8 c 1.6 -2 2.4 -4.4 2.4 -6.8 " +
        "S 13.6 7.2 12 5.2 Z",
    evenOdd = true,
)

val IcPhone = icon(
    "phone",
    "M7 2h10 a 2 2 0 0 1 2 2 v16 a 2 2 0 0 1 -2 2 H7 a 2 2 0 0 1 -2 -2 V4 a 2 2 0 0 1 2 -2 Z " +
        "m 0 3 v13 h10 V5 Z",
    evenOdd = true,
)

val IcHelp = icon(
    "help",
    "M12 2 a 10 10 0 0 1 0 20 a 10 10 0 0 1 0 -20 Z m 0 2 a 8 8 0 0 0 0 16 a 8 8 0 0 0 0 -16 Z",
    "M11 15.6h2v2h-2Z",
    "M12 6.1 a 3.5 3.5 0 0 0 -3.4 2.8 h2.1 a 1.5 1.5 0 1 1 2.2 1.5 l -1.2 1.2 " +
        "c -0.6 0.6 -1 1.4 -1 2.3 v0.5 h2 c 0 -0.9 0.3 -1.4 1 -2.1 l 0.9 -0.9 " +
        "A 3.5 3.5 0 0 0 12 6.1 Z",
    evenOdd = true,
)

/** Plan: vier Räume eines Grundrisses. */
val IcPlan = icon(
    "plan",
    "M3 3h8v7H3Z",
    "M13 3h8v4h-8Z",
    "M3 12h8v9H3Z",
    "M13 9h8v12h-8Z",
)

val IcDoc = icon("doc", "M6 2h9l5 5v15H6Zm8 1.5V8h4.5ZM8 13h8v1.6H8Zm0 3h8v1.6H8Z")

/** Kompassnadel für die Richtungssuche. */
val IcCompass = icon(
    "compass",
    "M12 2 a 10 10 0 0 1 0 20 a 10 10 0 0 1 0 -20 Z m 0 2 a 8 8 0 0 0 0 16 a 8 8 0 0 0 0 -16 Z",
    "M16 8 9.4 10.8 8 17.2 14.6 14.4 Z",
    evenOdd = true,
)

/** Drucker. */
val IcPrinter = icon(
    "printer",
    "M7 2h10v4H7Z",
    "M4 7h16v8h-3v-4H7v4H4Z",
    "M8.6 12h6.8v9H8.6Z",
    evenOdd = true,
)

/** NAS oder Server: gestapelte Einschübe. */
val IcServer = icon(
    "server",
    "M3 4h18v6H3Z m 2 2 v2 h8 V6 Z",
    "M3 14h18v6H3Z m 2 2 v2 h8 v-2 Z",
    evenOdd = true,
)

/** Pfeil nach links, für Zurück. */
val IcBack = icon("back", "M14.5 6.4 13.1 5l-7 7 7 7 1.4-1.4L8.9 12Z")
