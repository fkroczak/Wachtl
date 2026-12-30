package de.wachtl.scan.scan

import de.wachtl.scan.model.Device
import de.wachtl.scan.model.DeviceKind
import de.wachtl.scan.model.KindSource
import de.wachtl.scan.model.OpenPort

/**
 * Entscheidet, was ein Gerät ist.
 *
 * Die Reihenfolge ist Absicht: Erst was sicher ist (die Routing-Tabelle des Handys, dann
 * eindeutige Dienste wie ein Druckerport), danach was wahrscheinlich ist (SNMP-Beschreibung,
 * Gerätename), zuletzt geraten. Deshalb wird neben der Einstufung festgehalten, woher sie
 * stammt.
 */
object Classify {

    fun kind(
        ip: String,
        gatewayIp: String?,
        hostname: String?,
        ports: List<OpenPort>,
        snmp: Snmp.SysInfo?,
    ): Pair<DeviceKind, KindSource> {
        val host = hostname?.lowercase().orEmpty()
        val descr = snmp?.descr?.lowercase().orEmpty()
        val open = ports.map { it.port }.toSet()

        // 1. Das Gateway steht in der Routing-Tabelle des Handys – daran gibt es nichts zu raten.
        if (gatewayIp != null && ip == gatewayIp) return DeviceKind.Gateway to KindSource.Route

        // 2. Druckerdienste sind eindeutig. Wichtig, weil Drucker oft auch Telnet, SNMP und
        //    eine Weboberfläche anbieten und sonst wie ein Switch aussehen.
        if (open.any { it in PRINTER_PORTS }) return DeviceKind.Printer to KindSource.Ports
        if (PRINTER_NAMES.any { host.contains(it) }) return DeviceKind.Printer to KindSource.Hostname
        if (PRINTER_WORDS.any { descr.contains(it) }) return DeviceKind.Printer to KindSource.Snmp

        // 3. Was das Gerät über SNMP von sich sagt.
        if (descr.isNotBlank()) {
            when {
                ROUTER_WORDS.any { descr.contains(it) } -> return DeviceKind.Gateway to KindSource.Snmp
                AP_WORDS.any { descr.contains(it) } -> return DeviceKind.AccessPoint to KindSource.Snmp
                SWITCH_WORDS.any { descr.contains(it) } -> return DeviceKind.Switch to KindSource.Snmp
                NAS_WORDS.any { descr.contains(it) } -> return DeviceKind.Nas to KindSource.Snmp
            }
        }

        // 4. Gerätenamen verraten erstaunlich viel, gerade bei Switches.
        if (host.isNotBlank()) {
            when {
                SWITCH_NAMES.any { host.contains(it) } -> return DeviceKind.Switch to KindSource.Hostname
                AP_NAMES.any { host.contains(it) } -> return DeviceKind.AccessPoint to KindSource.Hostname
                NAS_NAMES.any { host.contains(it) } -> return DeviceKind.Nas to KindSource.Hostname
                CONTROLLER_NAMES.any { host.contains(it) } ->
                    return DeviceKind.Controller to KindSource.Hostname
                MOBILE_NAMES.any { host.contains(it) } -> return DeviceKind.Mobile to KindSource.Hostname
            }
        }

        // 5. Zuletzt die Dienste.
        return when {
            // Synology und QNAP: Weboberfläche auf 5000/5001 zusammen mit Dateifreigabe
            (5000 in open || 5001 in open) && (445 in open || 139 in open) ->
                DeviceKind.Nas to KindSource.Ports
            8006 in open -> DeviceKind.Server to KindSource.Ports
            554 in open -> DeviceKind.Camera to KindSource.Ports
            // UniFi meldet sich auf 8080 (Inform) und 8443 (Oberfläche)
            8080 in open && 8443 in open -> DeviceKind.Controller to KindSource.Ports
            3389 in open -> DeviceKind.Computer to KindSource.Ports
            445 in open || 139 in open -> DeviceKind.Computer to KindSource.Ports
            1883 in open -> DeviceKind.Iot to KindSource.Ports
            else -> DeviceKind.Unknown to KindSource.None
        }
    }

    /** Hersteller, soweit erkennbar: erst SNMP, dann der Gerätename. */
    fun vendor(hostname: String?, snmp: Snmp.SysInfo?): String? {
        snmp?.vendor?.let { return it }
        val host = hostname?.lowercase() ?: return null
        return VENDOR_NAMES.entries.firstOrNull { host.contains(it.key) }?.value
    }

    // ---------------------------------------------------------------- Muster
    /** Rohdruck, LPD und IPP. Kein anderes Gerät bietet diese an. */
    private val PRINTER_PORTS = setOf(515, 631, 9100)

    private val PRINTER_NAMES = listOf(
        "brw", "brn", "brother", "hpprint", "officejet", "laserjet", "deskjet",
        "epson", "kyocera", "canon", "lexmark", "ricoh", "utax", "develop",
        "samsungprinter", "mfp", "printer", "drucker",
    )
    private val PRINTER_WORDS = listOf("printer", "laserjet", "officejet", "mfp ", "imageclass")

    private val SWITCH_WORDS = listOf("switch", "poe switch", "managed switch")
    private val ROUTER_WORDS = listOf("router", "gateway", "firewall", "udm", "usg", "edgerouter")
    private val AP_WORDS = listOf("access point", "accesspoint", "wireless ap", "airengine", "uap")
    private val NAS_WORDS = listOf("diskstation", "rackstation", "synology", "qnap", "truenas")

    private val SWITCH_NAMES = listOf(
        "tl-sg", "tl-sf", "tl-sl", "tl-sm", "t1500", "t1600", "t2600",
        "dgs-", "des-", "dxs-", "gs105", "gs108", "gs305", "gs308", "gs724", "gs748",
        "jgs", "ms510", "usw-", "us-8", "us-16", "us-24", "us-48",
        "switch", "-sw-", "swd-", "catalyst", "procurve", "aruba-cx", "s5700", "s5720",
    )
    private val AP_NAMES = listOf(
        "uap-", "u6-", "u7-", "uap", "ap-", "airengine", "unifi-ap", "accesspoint",
    )
    private val NAS_NAMES = listOf("diskstation", "synology", "rackstation", "qnap", "nas", "truenas")
    private val CONTROLLER_NAMES = listOf("unifi", "cloudkey", "ucg", "omada", "nce")
    private val MOBILE_NAMES = listOf(
        "iphone", "ipad", "galaxy", "pixel", "android", "-s24", "-s23", "-s22", "oneplus",
    )

    private val VENDOR_NAMES = mapOf(
        "tl-sg" to "TP-Link", "tl-sf" to "TP-Link", "tl-sl" to "TP-Link",
        "dgs-" to "D-Link", "des-" to "D-Link",
        "gs1" to "Netgear", "gs3" to "Netgear", "gs7" to "Netgear",
        "usw-" to "Ubiquiti", "uap" to "Ubiquiti", "unifi" to "Ubiquiti",
        "brw" to "Brother", "brn" to "Brother",
        "diskstation" to "Synology", "synology" to "Synology",
        "qnap" to "QNAP",
        "airengine" to "Huawei",
        "galaxy" to "Samsung", "iphone" to "Apple", "ipad" to "Apple",
    )

    /** Geräte, bei denen sich ein SNMP-Versuch lohnt: Infrastruktur, nicht jedes Handy. */
    fun worthSnmp(hostname: String?, ports: List<OpenPort>): Boolean {
        val open = ports.map { it.port }.toSet()
        val host = hostname?.lowercase().orEmpty()
        if (open.any { it in PRINTER_PORTS }) return false
        if (MOBILE_NAMES.any { host.contains(it) }) return false
        // Eine Weboberfläche oder eine Befehlszeile deutet auf ein verwaltbares Gerät hin.
        return open.any { it in setOf(22, 23, 80, 443, 8080, 8443) }
    }

    /** Wandelt die Einstufung in ein kurzes Kürzel fürs Symbol. */
    fun badge(device: Device): String? = when (device.kind) {
        DeviceKind.Unknown -> null
        else -> device.kind.label
    }
}
