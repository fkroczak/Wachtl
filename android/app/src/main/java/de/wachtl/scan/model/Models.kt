package de.wachtl.scan.model

/** Ein offener TCP-Port mit erkanntem Dienst. */
data class OpenPort(val port: Int, val service: String) {
    /** Adresse für den Browser, oder null wenn der Dienst keine Weboberfläche hat. */
    fun webUrl(ip: String): String? = when {
        service == "https" -> "https://$ip:$port".removeSuffix(":443")
        service == "http" -> "http://$ip:$port".removeSuffix(":80")
        else -> null
    }
}

/** Was ein Gerät ist. Entscheidet über Symbol, Beschriftung und Platz im Baum. */
enum class DeviceKind(val label: String) {
    Gateway("Gateway"),
    Switch("Switch"),
    AccessPoint("Access Point"),
    Controller("Controller"),
    Printer("Drucker"),
    Nas("NAS"),
    Camera("Kamera"),
    Server("Server"),
    Computer("Rechner"),
    Mobile("Mobilgerät"),
    Iot("IoT"),
    Unknown("unbekannt"),
}

/** Woher die Einstufung kommt – damit im Zweifel nachvollziehbar ist, warum sie so lautet. */
enum class KindSource(val label: String) {
    Route("Routing-Tabelle"),
    Snmp("SNMP"),
    Hostname("Gerätename"),
    Ports("offene Dienste"),
    None("geraten"),
}

/** Was ein Gerät über SNMP von sich erzählt hat. */
data class SnmpInfo(
    val community: String,
    val name: String,
    val descr: String,
    val vendor: String?,
)

data class Device(
    val ip: String,
    val name: String? = null,
    val vendor: String? = null,
    val ports: List<OpenPort> = emptyList(),
    val kind: DeviceKind = DeviceKind.Unknown,
    val kindSource: KindSource = KindSource.None,
    val snmp: SnmpInfo? = null,
) {
    val sortKey: Long = ip.split(".").fold(0L) { acc, p -> acc * 256 + (p.toLongOrNull() ?: 0) }

    /** Geräte, die das Netz aufspannen – für sie lohnt der Blick in die Konfiguration. */
    val isInfrastructure: Boolean
        get() = kind in setOf(DeviceKind.Gateway, DeviceKind.Switch, DeviceKind.AccessPoint)

    /** Name fürs Auge: SNMP-Name, sonst DNS-Name, sonst die Adresse. */
    val displayName: String
        get() = snmp?.name?.takeIf { it.isNotBlank() }
            ?: name?.substringBefore(".")?.takeIf { it.isNotBlank() }
            ?: ip
}

sealed interface ScanState {
    data object Idle : ScanState
    data class Running(val done: Int, val total: Int, val found: Int) : ScanState
    data class Done(val devices: List<Device>, val subnet: String, val seconds: Int) : ScanState
    data class Failed(val reason: String) : ScanState
}

enum class Severity { High, Medium, Low }

data class Finding(val title: String, val text: String, val severity: Severity)
