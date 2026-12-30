package de.wachtl.scan.scan

import de.wachtl.scan.model.Device
import de.wachtl.scan.model.Neighbour
import de.wachtl.scan.model.SwitchPort
import de.wachtl.scan.model.SwitchTopology
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Liest Ports, VLANs und Nachbarn eines Switches über SNMP.
 *
 * Grundlage sind nur Standard-MIBs. Was ein Gerät nicht anbietet, bleibt leer und wird als
 * Lücke gemeldet – lieber eine ehrliche Lücke als eine erfundene Zuordnung.
 */
object TopologyReader {

    /** Liest die ARP-Tabelle eines Routers und gibt MAC → IP zurück. */
    suspend fun arpTable(ip: String, community: SnmpAuth): Map<String, String> =
        withContext(Dispatchers.IO) {
            val out = HashMap<String, String>()
            Snmp.walk(ip, community, Mib.IP_NET_TO_MEDIA_PHYS).forEach { row ->
                val mac = Ber.mac(row.raw) ?: return@forEach
                // Index ist ifIndex.a.b.c.d – die letzten vier Zahlen sind die IP.
                val parts = row.suffixOf(Mib.IP_NET_TO_MEDIA_PHYS).split(".")
                if (parts.size < 5) return@forEach
                out[mac] = parts.takeLast(4).joinToString(".")
            }
            out
        }

    /**
     * Liest einen Switch aus.
     *
     * @param onStep meldet, welcher Schritt gerade läuft
     */
    suspend fun read(
        device: Device,
        community: SnmpAuth,
        onStep: (String) -> Unit = {},
    ): SwitchTopology = withContext(Dispatchers.IO) {
        val ip = device.ip
        val gaps = ArrayList<String>()

        onStep("Schnittstellen")
        val names = table(ip, community, Mib.IF_NAME)
        val descrs = table(ip, community, Mib.IF_DESCR)
        val aliases = table(ip, community, Mib.IF_ALIAS)
        val types = numbers(ip, community, Mib.IF_TYPE)
        val status = numbers(ip, community, Mib.IF_OPER_STATUS)
        val speeds = numbers(ip, community, Mib.IF_HIGH_SPEED)
        if (names.isEmpty() && descrs.isEmpty()) {
            gaps.add("Das Gerät gibt keine Schnittstellenliste heraus (IF-MIB).")
        }

        onStep("Bridge-Ports")
        // Bridge-Port → ifIndex. Ohne diese Tabelle lässt sich die Adresstabelle
        // keinem Port zuordnen, denn sie zählt Bridge-Ports, nicht Schnittstellen.
        val bridgeToIf = numbers(ip, community, Mib.DOT1D_BASE_PORT_IF_INDEX)
            .mapValues { it.value.toInt() }
        if (bridgeToIf.isEmpty()) gaps.add("Keine Bridge-Port-Tabelle (BRIDGE-MIB).")

        onStep("VLANs")
        val vlanNames = HashMap<Int, String>()
        Snmp.walk(ip, community, Mib.DOT1Q_VLAN_STATIC_NAME).forEach { row ->
            row.suffixOf(Mib.DOT1Q_VLAN_STATIC_NAME).toIntOrNull()
                ?.let { vlanNames[it] = row.text }
        }
        val pvidByBridgePort = numbers(ip, community, Mib.DOT1Q_PVID)
            .mapValues { it.value.toInt() }
        val taggedByBridgePort = HashMap<Int, MutableList<Int>>()
        val egress = Snmp.walk(ip, community, Mib.DOT1Q_VLAN_EGRESS_PORTS)
        val untagged = Snmp.walk(ip, community, Mib.DOT1Q_VLAN_UNTAGGED_PORTS)
            .associate { it.suffixOf(Mib.DOT1Q_VLAN_UNTAGGED_PORTS) to portsOf(it.raw) }
        egress.forEach { row ->
            val vlan = row.suffixOf(Mib.DOT1Q_VLAN_EGRESS_PORTS)
            val id = vlan.toIntOrNull() ?: return@forEach
            val untaggedPorts = untagged[vlan].orEmpty().toSet()
            portsOf(row.raw).filter { it !in untaggedPorts }.forEach { port ->
                taggedByBridgePort.getOrPut(port) { ArrayList() }.add(id)
            }
        }
        if (vlanNames.isEmpty() && pvidByBridgePort.isEmpty()) {
            gaps.add("Keine VLAN-Tabelle (Q-BRIDGE-MIB) – das Gerät kennt vermutlich keine VLANs oder gibt sie nicht heraus.")
        }

        onStep("Adresstabelle")
        // Erst die Tabelle je VLAN, sonst die alte ohne VLAN.
        val macsByBridgePort = HashMap<Int, MutableList<String>>()
        val perVlan = Snmp.walk(ip, community, Mib.DOT1Q_TP_FDB_PORT)
        if (perVlan.isNotEmpty()) {
            perVlan.forEach { row ->
                val parts = row.suffixOf(Mib.DOT1Q_TP_FDB_PORT).split(".")
                if (parts.size < 7) return@forEach
                val mac = macOf(parts.takeLast(6)) ?: return@forEach
                val port = row.number?.toInt() ?: return@forEach
                if (port > 0) macsByBridgePort.getOrPut(port) { ArrayList() }.add(mac)
            }
        } else {
            val classic = Snmp.walk(ip, community, Mib.DOT1D_TP_FDB_PORT)
            if (classic.isEmpty()) {
                gaps.add("Keine Adresstabelle – welches Gerät an welchem Port hängt, bleibt offen.")
            }
            classic.forEach { row ->
                val parts = row.suffixOf(Mib.DOT1D_TP_FDB_PORT).split(".")
                if (parts.size < 6) return@forEach
                val mac = macOf(parts.takeLast(6)) ?: return@forEach
                val port = row.number?.toInt() ?: return@forEach
                if (port > 0) macsByBridgePort.getOrPut(port) { ArrayList() }.add(mac)
            }
        }

        onStep("Nachbarn")
        val neighboursByLocal = lldp(ip, community)
        val locPortNames = table(ip, community, Mib.LLDP_LOC_PORT_ID)
        if (neighboursByLocal.isEmpty()) {
            gaps.add("Keine LLDP-Nachbarn – entweder ist LLDP aus, oder das Gerät gibt die Tabelle nicht heraus.")
        }

        // ------------------------------------------------------------ zusammensetzen
        val ifToBridge = bridgeToIf.entries.associate { (bridge, ifIndex) -> ifIndex to bridge }
        val indexes = (names.keys + descrs.keys + status.keys).sorted()
        val ports = indexes.mapNotNull { ifIndex ->
            val type = types[ifIndex]?.toInt()
            // Loopback, Tunnel und andere virtuelle Schnittstellen sind keine Ports am Blech.
            if (type != null && type in Mib.VIRTUAL_IF_TYPES) return@mapNotNull null
            val name = names[ifIndex]?.takeIf { it.isNotBlank() }
                ?: descrs[ifIndex]?.takeIf { it.isNotBlank() }
                ?: "Schnittstelle $ifIndex"
            val bridgePort = ifToBridge[ifIndex]
            SwitchPort(
                ifIndex = ifIndex,
                bridgePort = bridgePort,
                name = name,
                alias = aliases[ifIndex]?.takeIf { it.isNotBlank() },
                up = status[ifIndex]?.toInt() == 1,
                speedMbit = speeds[ifIndex]?.toInt()?.takeIf { it > 0 },
                pvid = bridgePort?.let { pvidByBridgePort[it] },
                taggedVlans = bridgePort?.let { taggedByBridgePort[it]?.sorted() }.orEmpty(),
                neighbours = neighboursFor(ifIndex, name, locPortNames, neighboursByLocal),
                macs = bridgePort?.let { macsByBridgePort[it]?.distinct() }.orEmpty(),
            )
        }

        SwitchTopology(
            ip = ip,
            name = device.displayName,
            vendor = device.vendor,
            community = community.label,
            ports = ports,
            vlans = vlanNames,
            gaps = gaps,
        )
    }

    /**
     * Ordnet die LLDP-Nachbarn einem Port zu.
     *
     * LLDP zählt die eigenen Ports in einer eigenen Nummernreihe. Bei vielen Geräten ist
     * sie gleich dem ifIndex, bei anderen nicht – deshalb zuerst über den Portnamen, den
     * LLDP selbst meldet, und erst danach über die Nummer.
     */
    private fun neighboursFor(
        ifIndex: Int,
        name: String,
        locPortNames: Map<Int, String>,
        byLocal: Map<Int, List<Neighbour>>,
    ): List<Neighbour> {
        val byName = locPortNames.entries
            .firstOrNull { it.value.isNotBlank() && it.value.equals(name, ignoreCase = true) }
            ?.key
        return byLocal[byName ?: ifIndex].orEmpty()
    }

    private fun lldp(ip: String, community: SnmpAuth): Map<Int, List<Neighbour>> {
        fun walkIndexed(root: String): Map<String, String> =
            Snmp.walk(ip, community, root).associate { it.suffixOf(root) to it.text }

        val sysNames = walkIndexed(Mib.LLDP_REM_SYS_NAME)
        if (sysNames.isEmpty()) return emptyMap()
        val portIds = walkIndexed(Mib.LLDP_REM_PORT_ID)
        val portDescs = walkIndexed(Mib.LLDP_REM_PORT_DESC)
        val chassis = walkIndexed(Mib.LLDP_REM_CHASSIS_ID)
        val descrs = walkIndexed(Mib.LLDP_REM_SYS_DESC)

        val out = HashMap<Int, MutableList<Neighbour>>()
        sysNames.forEach { (suffix, sysName) ->
            // Index ist Zeitmarke.lokalerPort.laufendeNummer
            val parts = suffix.split(".")
            if (parts.size < 3) return@forEach
            val local = parts[1].toIntOrNull() ?: return@forEach
            out.getOrPut(local) { ArrayList() }.add(
                Neighbour(
                    sysName = sysName,
                    portId = portIds[suffix].orEmpty(),
                    portDesc = portDescs[suffix].orEmpty(),
                    chassisId = chassis[suffix].orEmpty(),
                    descr = descrs[suffix].orEmpty(),
                )
            )
        }
        return out
    }

    private fun table(ip: String, community: SnmpAuth, root: String): Map<Int, String> =
        Snmp.walk(ip, community, root).mapNotNull { row ->
            row.suffixOf(root).toIntOrNull()?.let { it to row.text }
        }.toMap()

    private fun numbers(ip: String, community: SnmpAuth, root: String): Map<Int, Long> =
        Snmp.walk(ip, community, root).mapNotNull { row ->
            val index = row.suffixOf(root).toIntOrNull() ?: return@mapNotNull null
            val value = row.number ?: return@mapNotNull null
            index to value
        }.toMap()

    /** Aus sechs OID-Zahlen wird eine MAC-Adresse. */
    private fun macOf(parts: List<String>): String? {
        val bytes = parts.mapNotNull { it.toIntOrNull() }
        if (bytes.size != 6 || bytes.any { it !in 0..255 }) return null
        return bytes.joinToString(":") { "%02x".format(it) }
    }

    /**
     * Eine Port-Bitmaske von Q-BRIDGE in die Liste der Bridge-Ports.
     * Das erste Bit des ersten Bytes ist Port 1.
     */
    private fun portsOf(raw: ByteArray): List<Int> {
        val out = ArrayList<Int>()
        raw.forEachIndexed { byteIndex, byte ->
            for (bit in 0 until 8) {
                if ((byte.toInt() shr (7 - bit)) and 1 == 1) out.add(byteIndex * 8 + bit + 1)
            }
        }
        return out
    }
}
