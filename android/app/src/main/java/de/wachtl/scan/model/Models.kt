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

data class Device(
    val ip: String,
    val name: String? = null,
    val vendor: String? = null,
    val ports: List<OpenPort> = emptyList(),
    val isSwitch: Boolean = false,
) {
    val sortKey: Long = ip.split(".").fold(0L) { acc, p -> acc * 256 + (p.toLongOrNull() ?: 0) }
}

sealed interface ScanState {
    data object Idle : ScanState
    data class Running(val done: Int, val total: Int, val found: Int) : ScanState
    data class Done(val devices: List<Device>, val subnet: String, val seconds: Int) : ScanState
    data class Failed(val reason: String) : ScanState
}

enum class Severity { High, Medium, Low }

data class Finding(val title: String, val text: String, val severity: Severity)
