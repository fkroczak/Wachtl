package de.wachtl.scan.model

/** Ein Gerät, das sich über LLDP am Nachbarport meldet. */
data class Neighbour(
    val sysName: String,
    val portId: String,
    val portDesc: String,
    val chassisId: String,
    val descr: String,
) {
    val label: String get() = sysName.ifBlank { chassisId.ifBlank { "unbekannt" } }

    /** Grobe Einordnung aus der Systembeschreibung des Nachbarn. */
    val kind: DeviceKind get() {
        val text = (descr + " " + sysName).lowercase()
        return when {
            listOf("access point", "uap", "u6-", "u7-", "airmax", "ap6", "ap5").any { it in text } ->
                DeviceKind.AccessPoint
            listOf("switch", "usw", "s5700", "s5720", "s2700", "catalyst", "procurve").any { it in text } ->
                DeviceKind.Switch
            listOf("router", "gateway", "udm", "usg", "ar6", "ar12").any { it in text } ->
                DeviceKind.Gateway
            else -> DeviceKind.Unknown
        }
    }
}

/** Ein Port eines Switches, so wie ihn der Switch selbst beschreibt. */
data class SwitchPort(
    val ifIndex: Int,
    val bridgePort: Int?,
    val name: String,
    /** Beschriftung durch den Administrator (ifAlias). */
    val alias: String?,
    val up: Boolean,
    val speedMbit: Int?,
    /** Das VLAN, in dem ungetaggte Pakete dieses Ports laufen. */
    val pvid: Int?,
    /** VLANs, die getaggt über diesen Port laufen. */
    val taggedVlans: List<Int>,
    val neighbours: List<Neighbour>,
    /** MAC-Adressen, die der Switch an diesem Port gelernt hat. */
    val macs: List<String>,
) {
    /**
     * Ein Port mit vielen gelernten Adressen oder mit einem Switch als Nachbarn führt
     * weiter ins Netz, statt ein einzelnes Gerät zu tragen.
     */
    val isUplink: Boolean
        get() = macs.size > 4 || neighbours.any {
            it.kind == DeviceKind.Switch || it.kind == DeviceKind.Gateway
        }

    val label: String get() = alias?.takeIf { it.isNotBlank() } ?: name
}

/** Was ein Switch über sich und seine Ports preisgibt. */
data class SwitchTopology(
    val ip: String,
    val name: String,
    val vendor: String?,
    val community: String,
    val ports: List<SwitchPort>,
    val vlans: Map<Int, String>,
    /** Was nicht gelesen werden konnte, in Worten. Leer, wenn alles kam. */
    val gaps: List<String>,
) {
    val activePorts: List<SwitchPort> get() = ports.filter { it.up }
    val usedVlans: List<Int> get() =
        (ports.mapNotNull { it.pvid } + ports.flatMap { it.taggedVlans }).distinct().sorted()
}

/** Wo ein Gerät gesehen wurde: an welchem Switch, an welchem Port, in welchem VLAN. */
data class Attachment(
    val switchIp: String,
    val switchName: String,
    val port: SwitchPort,
)

/** Das Ergebnis eines Topologie-Laufs. */
data class TopologyState(
    val switches: List<SwitchTopology> = emptyList(),
    /** MAC → IP, aus der ARP-Tabelle des Gateways. */
    val macToIp: Map<String, String> = emptyMap(),
    val reading: Boolean = false,
    val progress: String? = null,
    val error: String? = null,
    val readAt: Long? = null,
) {
    /** IP → MAC, umgedreht aus der ARP-Tabelle des Gateways. */
    val ipToMac: Map<String, String> by lazy {
        macToIp.entries.associate { (mac, ip) -> ip to mac }
    }

    /** Die MAC-Adresse eines Geräts, soweit das Gateway sie kennt. */
    fun macOf(ip: String): String? = ipToMac[ip]

    /**
     * Wo eine MAC-Adresse an einem Switch gelernt wurde – aber nur an einem Port, der ein
     * einzelnes Gerät trägt. An einem Uplink steht dieselbe MAC auch, dort sagt sie nichts
     * über den Standort des Geräts aus.
     */
    fun attachmentOf(mac: String?): Attachment? {
        if (mac == null) return null
        val needle = mac.lowercase()
        switches.forEach { sw ->
            sw.activePorts.filter { !it.isUplink }.forEach { port ->
                if (port.macs.any { it.lowercase() == needle }) {
                    return Attachment(sw.ip, sw.name, port)
                }
            }
        }
        return null
    }
}
