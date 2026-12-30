package de.wachtl.scan.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import de.wachtl.scan.model.Device
import de.wachtl.scan.model.DeviceKind

/** Symbol und Farbe je Geräteart. */
data class Look(val icon: ImageVector, val fg: Color, val bg: Color)

fun lookOf(kind: DeviceKind): Look = when (kind) {
    DeviceKind.Gateway -> Look(IcGlobe, W.Info, W.InfoBg)
    DeviceKind.Switch -> Look(IcSwitch, W.Ok, W.OkBg)
    DeviceKind.AccessPoint -> Look(IcWlan, W.Ok, W.OkBg)
    DeviceKind.Controller -> Look(IcNetz, W.Info, W.InfoBg)
    DeviceKind.Printer -> Look(IcPrinter, W.Amber, W.WarnBg)
    DeviceKind.Nas -> Look(IcServer, W.Info, W.InfoBg)
    DeviceKind.Server -> Look(IcServer, W.Info, W.InfoBg)
    DeviceKind.Camera -> Look(IcHelp, W.Muted, Color(0xFFF1F3F5))
    DeviceKind.Computer -> Look(IcDoc, W.Muted, Color(0xFFF1F3F5))
    DeviceKind.Mobile -> Look(IcPhone, W.Muted, Color(0xFFF1F3F5))
    DeviceKind.Iot -> Look(IcHelp, W.Muted, Color(0xFFF1F3F5))
    DeviceKind.Unknown -> Look(IcHelp, W.Muted, Color(0xFFF1F3F5))
}

/** Zweite Zeile einer Gerätekarte: Name, Hersteller und woher die Einstufung stammt. */
fun subtitleOf(device: Device): String = buildList {
    device.name?.substringBefore(".")?.takeIf { it.isNotBlank() }?.let { add(it) }
    device.snmp?.name?.takeIf { it.isNotBlank() && it != device.name }?.let { add(it) }
    device.vendor?.let { add(it) }
}.joinToString(" · ").ifBlank { "kein Name (kein PTR-Eintrag)" }
