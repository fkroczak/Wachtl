package de.wachtl.scan.scan

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkAddress
import de.wachtl.scan.model.Device
import de.wachtl.scan.model.OpenPort
import de.wachtl.scan.model.SnmpInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Sucht Geräte im eigenen IPv4-Netz: TCP-Connect auf gängige Ports, dazu ein Ping.
 * Nur das Netz, in dem das Handy selbst hängt – nie das Internet, nur Verbindungsversuche.
 */
object LanScanner {

    /** Portliste wie beim Netzwerkscan des Servers (docs/NETZWERKSCAN.md), gekürzt fürs Handy. */
    private val PORTS = listOf(
        21 to "ftp", 22 to "ssh", 23 to "telnet", 25 to "smtp", 53 to "dns",
        80 to "http", 139 to "smb", 143 to "imap", 443 to "https", 445 to "smb",
        515 to "lpd", 554 to "rtsp", 631 to "ipp", 993 to "imaps", 1883 to "mqtt",
        3306 to "mysql", 3389 to "rdp", 5000 to "http", 5001 to "https",
        5432 to "postgres", 5900 to "vnc", 8006 to "https", 8080 to "http",
        8443 to "https", 9100 to "jetdirect",
    )

    /** Ports, über die ein Gerät überhaupt erst als "da" gilt. */
    private val PROBE = listOf(80, 443, 445, 22)

    private const val CONNECT_MS = 350
    private const val PING_MS = 500

    data class Subnet(
        val prefix: String,
        val own: String,
        val cidr: String,
        /** Das Standard-Gateway laut Routing-Tabelle des Handys. */
        val gateway: String?,
    )

    /** Das eigene IPv4-/24-Netz, oder null wenn das Handy in keinem IPv4-Netz hängt. */
    fun ownSubnet(context: Context): Subnet? {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val props = cm.getLinkProperties(cm.activeNetwork) ?: return null
        val addr: LinkAddress = props.linkAddresses.firstOrNull {
            it.address.address.size == 4 && !it.address.isLoopbackAddress && !it.address.isLinkLocalAddress
        } ?: return null
        val ip = addr.address.hostAddress ?: return null
        val prefix = ip.substringBeforeLast(".")
        // Das Gateway steht in der Routing-Tabelle. Besser als jede Vermutung auf .1 oder .254.
        val gateway = props.routes
            .firstOrNull { it.isDefaultRoute && it.gateway?.address?.size == 4 }
            ?.gateway?.hostAddress
        return Subnet(prefix, ip, "$prefix.0/24", gateway)
    }

    /**
     * Scannt [subnet] und meldet den Fortschritt über [onProgress] (erledigt, gesamt, gefunden).
     *
     * Zwei Durchgänge: erst Ports und Namen über alle Adressen, danach SNMP auf den Geräten,
     * bei denen es sich lohnt. SNMP braucht einen eigenen Durchgang, weil es über UDP läuft
     * und bei Geräten ohne SNMP in einen Zeitablauf rennt.
     */
    suspend fun scan(
        subnet: Subnet,
        communities: List<String> = Snmp.DEFAULT_COMMUNITIES,
        v3Users: List<SnmpAuth.V3> = emptyList(),
        onProgress: (done: Int, total: Int, found: Int) -> Unit = { _, _, _ -> },
    ): List<Device> = withContext(Dispatchers.IO) {
        val hosts = (1..254).map { "${subnet.prefix}.$it" }
        val gate = Semaphore(48)
        var done = 0
        val found = java.util.concurrent.atomic.AtomicInteger()

        val raw = coroutineScope {
            hosts.map { ip ->
                async {
                    val device = gate.withPermit { probe(ip, subnet.gateway) }
                    synchronized(hosts) {
                        done++
                        if (device != null) found.incrementAndGet()
                        onProgress(done, hosts.size, found.get())
                    }
                    device
                }
            }.awaitAll()
        }.filterNotNull()

        // Zweiter Durchgang: SNMP dort, wo ein verwaltbares Gerät zu erwarten ist.
        val snmpGate = Semaphore(12)
        val enriched = coroutineScope {
            raw.map { device ->
                async {
                    if (!Classify.worthSnmp(device.name, device.ports)) return@async device
                    val info = snmpGate.withPermit {
                        Snmp.query(device.ip, communities)
                            ?: v3Users.firstNotNullOfOrNull { user ->
                                runCatching { Snmp.probe(device.ip, user) }.getOrNull()
                            }
                    } ?: return@async device
                    val (kind, source) = Classify.kind(
                        ip = device.ip,
                        gatewayIp = subnet.gateway,
                        hostname = device.name,
                        ports = device.ports,
                        snmp = info,
                    )
                    device.copy(
                        kind = kind,
                        kindSource = source,
                        vendor = Classify.vendor(device.name, info) ?: device.vendor,
                        snmp = SnmpInfo(
                            community = info.community,
                            name = info.name,
                            descr = info.descr,
                            vendor = info.vendor,
                        ),
                    )
                }
            }.awaitAll()
        }
        enriched.sortedBy { it.sortKey }
    }

    private fun probe(ip: String, gateway: String?): Device? {
        val alive = PROBE.any { canConnect(ip, it) } || ping(ip)
        if (!alive) return null
        val open = PORTS.filter { (p, _) -> canConnect(ip, p) }
            .map { (p, s) -> OpenPort(p, s) }
        val name = runCatching {
            InetAddress.getByName(ip).canonicalHostName.takeIf { it != ip }
        }.getOrNull()
        val (kind, source) = Classify.kind(ip, gateway, name, open, null)
        return Device(
            ip = ip,
            name = name,
            vendor = Classify.vendor(name, null),
            ports = open,
            kind = kind,
            kindSource = source,
        )
    }

    private fun canConnect(ip: String, port: Int): Boolean = runCatching {
        Socket().use { it.connect(InetSocketAddress(ip, port), CONNECT_MS); true }
    }.getOrDefault(false)

    private fun ping(ip: String): Boolean =
        runCatching { InetAddress.getByName(ip).isReachable(PING_MS) }.getOrDefault(false)
}
