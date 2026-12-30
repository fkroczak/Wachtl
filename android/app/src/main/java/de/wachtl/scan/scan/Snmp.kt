package de.wachtl.scan.scan

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import kotlin.random.Random

/**
 * Ein einzelner SNMPv2c-GetRequest auf die drei Felder, die ein Gerät beschreiben.
 *
 * Damit lässt sich zuverlässig sagen, was ein Gerät ist – viel zuverlässiger als aus
 * offenen Ports geraten. Es wird nur gelesen, nie geschrieben.
 */
object Snmp {

    /** Die Communities, die in der Praxis voreingestellt sind. */
    val DEFAULT_COMMUNITIES = listOf("public", "private")

    /**
     * Gängige Werks- und Standard-Communities, die der Scan auf Wunsch zusätzlich durchprobiert.
     *
     * Antwortet ein Gerät auf eine davon, ist das selbst schon ein Befund: Jeder im Netz kann
     * es dann auslesen. Die Liste bleibt bewusst kurz – sie soll Werkseinstellungen finden,
     * kein Passwort raten.
     */
    val COMMON_COMMUNITIES = listOf(
        "public", "private", "cisco", "admin", "manager", "read", "write",
        "community", "snmp", "default", "readonly", "ro",
    )

    private const val PORT = 161
    private const val TIMEOUT_MS = 700

    /** Beim Durchlaufen einer Tabelle darf es länger dauern als bei einer Einzelabfrage. */
    private const val WALK_TIMEOUT_MS = 1200

    /** So viele Zeilen holt ein GETBULK auf einmal. */
    private const val BULK_REPETITIONS = 25

    /** Grenzen, damit eine große Tabelle die App nicht aufhält. */
    private const val WALK_MAX_ROWS = 2000
    private const val WALK_MAX_MS = 8000L

    private const val OID_SYS_DESCR = "1.3.6.1.2.1.1.1.0"
    private const val OID_SYS_OBJECT_ID = "1.3.6.1.2.1.1.2.0"
    private const val OID_SYS_NAME = "1.3.6.1.2.1.1.5.0"

    /** Was das Gerät über sich selbst sagt. */
    data class SysInfo(
        val community: String,
        val descr: String,
        val objectId: String,
        val name: String,
    ) {
        /** Herstellernummer aus der sysObjectID, also die Zahl hinter 1.3.6.1.4.1. */
        val enterprise: Int? get() = objectId
            .removePrefix("1.3.6.1.4.1.")
            .takeIf { it != objectId }
            ?.substringBefore('.')
            ?.toIntOrNull()

        val vendor: String? get() = enterprise?.let { ENTERPRISES[it] }
    }

    /**
     * Probiert die [communities] der Reihe nach. Gibt beim ersten Erfolg zurück,
     * sonst null – das Gerät antwortet dann nicht auf SNMP oder nutzt eine andere Community.
     */
    fun query(ip: String, communities: List<String> = DEFAULT_COMMUNITIES): SysInfo? {
        for (community in communities) {
            val info = runCatching { ask(ip, community) }.getOrNull()
            if (info != null) return info
        }
        return null
    }

    private fun ask(ip: String, community: String): SysInfo? {
        val requestId = Random.nextInt(1, Int.MAX_VALUE)
        val varbinds = listOf(OID_SYS_DESCR, OID_SYS_OBJECT_ID, OID_SYS_NAME)
            .map { Ber.tagged(Ber.SEQUENCE, Ber.oid(it) + Ber.nullValue()) }
            .reduce { a, b -> a + b }
        val pdu = Ber.tagged(
            Ber.GET_REQUEST,
            Ber.integer(requestId) + Ber.integer(0) + Ber.integer(0) +
                Ber.tagged(Ber.SEQUENCE, varbinds),
        )
        val message = Ber.tagged(
            Ber.SEQUENCE,
            Ber.integer(1) + Ber.octetString(community) + pdu,  // Version 1 heißt v2c
        )

        DatagramSocket().use { socket ->
            socket.soTimeout = TIMEOUT_MS
            val address = InetAddress.getByName(ip)
            socket.send(DatagramPacket(message, message.size, address, PORT))
            val buffer = ByteArray(2048)
            val response = DatagramPacket(buffer, buffer.size)
            socket.receive(response)
            return parse(buffer.copyOf(response.length), community)
        }
    }

    private fun parse(buffer: ByteArray, community: String): SysInfo? {
        val envelope = Ber.read(buffer, 0)?.takeIf { it.tag == Ber.SEQUENCE } ?: return null
        val version = Ber.read(buffer, envelope.start) ?: return null
        val communityElement = Ber.read(buffer, version.next) ?: return null
        val pdu = Ber.read(buffer, communityElement.next)
            ?.takeIf { it.tag == Ber.GET_RESPONSE } ?: return null

        val requestId = Ber.read(buffer, pdu.start) ?: return null
        val errorStatus = Ber.read(buffer, requestId.next) ?: return null
        // Ein Fehler heißt: Community stimmt, aber das Feld gibt es nicht. Antwort trotzdem lesen.
        val errorIndex = Ber.read(buffer, errorStatus.next) ?: return null
        val list = Ber.read(buffer, errorIndex.next)
            ?.takeIf { it.tag == Ber.SEQUENCE } ?: return null

        val values = ArrayList<Pair<String, Ber.Element>>()
        var offset = list.start
        while (offset < list.start + list.length) {
            val binding = Ber.read(buffer, offset)?.takeIf { it.tag == Ber.SEQUENCE } ?: break
            val name = Ber.read(buffer, binding.start) ?: break
            val value = Ber.read(buffer, name.next) ?: break
            values.add(Ber.oidText(buffer, name) to value)
            offset = binding.next
        }
        if (values.isEmpty()) return null

        fun valueOf(oid: String): Ber.Element? = values.firstOrNull { it.first == oid }?.second
        val descr = valueOf(OID_SYS_DESCR)
            ?.takeIf { it.tag == Ber.OCTET_STRING }?.let { Ber.text(buffer, it) }.orEmpty()
        val objectId = valueOf(OID_SYS_OBJECT_ID)
            ?.takeIf { it.tag == Ber.OID }?.let { Ber.oidText(buffer, it) }.orEmpty()
        val name = valueOf(OID_SYS_NAME)
            ?.takeIf { it.tag == Ber.OCTET_STRING }?.let { Ber.text(buffer, it) }.orEmpty()

        if (descr.isBlank() && objectId.isBlank() && name.isBlank()) return null
        return SysInfo(community = community, descr = descr, objectId = objectId, name = name)
    }

    // ------------------------------------------------------------------ Tabellen lesen
    /** Eine gelesene Zeile: die vollständige OID und ihr Wert. */
    data class Row(val oid: String, val tag: Int, val text: String, val number: Long?, val raw: ByteArray) {
        /** Der Teil der OID hinter dem abgefragten Zweig, etwa "5" oder "0.26.107.1.2.3". */
        fun suffixOf(root: String): String = oid.removePrefix("$root.").takeIf { it != oid }.orEmpty()
    }

    /**
     * Läuft einen OID-Zweig durch und gibt alle Zeilen darunter zurück.
     *
     * Es wird GETBULK verwendet, das v2c eingeführt hat: Eine Anfrage bringt bis zu 25 Zeilen
     * statt einer. Antwortet ein Gerät darauf nicht, fällt die Abfrage auf GETNEXT zurück, das
     * jedes Gerät beherrscht.
     *
     * Abgebrochen wird, sobald eine OID den Zweig verlässt, nicht mehr wächst, das Gerät das
     * Ende meldet oder eine der Grenzen erreicht ist.
     */
    fun walk(ip: String, community: String, root: String): List<Row> {
        val rows = ArrayList<Row>()
        val started = System.currentTimeMillis()
        var current = root
        var bulk = true
        DatagramSocket().use { socket ->
            socket.soTimeout = WALK_TIMEOUT_MS
            val address = InetAddress.getByName(ip)
            while (rows.size < WALK_MAX_ROWS && System.currentTimeMillis() - started < WALK_MAX_MS) {
                val answer = runCatching {
                    exchange(socket, address, community, current, bulk)
                }.getOrNull()
                if (answer == null) {
                    // Erste Anfrage ohne Antwort: vielleicht kennt das Gerät GETBULK nicht.
                    if (bulk && rows.isEmpty()) {
                        bulk = false
                        continue
                    }
                    break
                }
                if (answer.isEmpty()) break
                var done = false
                for (row in answer) {
                    if (row.tag == Ber.END_OF_MIB_VIEW || row.tag == Ber.NO_SUCH_OBJECT ||
                        row.tag == Ber.NO_SUCH_INSTANCE
                    ) {
                        done = true
                        break
                    }
                    if (!row.oid.startsWith("$root.") && row.oid != root) {
                        done = true
                        break
                    }
                    if (row.oid == current) {
                        // Keine Bewegung mehr: sonst läuft die Schleife endlos.
                        done = true
                        break
                    }
                    rows.add(row)
                    current = row.oid
                }
                if (done) break
            }
        }
        return rows
    }

    /** Mehrere Zweige nacheinander, als Zuordnung Zweig → Zeilen. */
    fun walkAll(ip: String, community: String, roots: List<String>): Map<String, List<Row>> =
        roots.associateWith { runCatching { walk(ip, community, it) }.getOrDefault(emptyList()) }

    private fun exchange(
        socket: DatagramSocket,
        address: InetAddress,
        community: String,
        from: String,
        bulk: Boolean,
    ): List<Row>? {
        val requestId = Random.nextInt(1, Int.MAX_VALUE)
        val varbind = Ber.tagged(Ber.SEQUENCE, Ber.tagged(Ber.SEQUENCE, Ber.oid(from) + Ber.nullValue()))
        val pdu = if (bulk) {
            Ber.tagged(
                Ber.GET_BULK_REQUEST,
                // non-repeaters = 0, max-repetitions = wie viele Zeilen auf einmal
                Ber.integer(requestId) + Ber.integer(0) + Ber.integer(BULK_REPETITIONS) + varbind,
            )
        } else {
            Ber.tagged(
                Ber.GET_NEXT_REQUEST,
                Ber.integer(requestId) + Ber.integer(0) + Ber.integer(0) + varbind,
            )
        }
        val message = Ber.tagged(
            Ber.SEQUENCE,
            Ber.integer(1) + Ber.octetString(community) + pdu,
        )
        socket.send(DatagramPacket(message, message.size, address, PORT))
        // GETBULK-Antworten sind groß; 64 KiB ist die Obergrenze eines UDP-Pakets.
        val buffer = ByteArray(65535)
        val response = DatagramPacket(buffer, buffer.size)
        socket.receive(response)
        return rowsOf(buffer.copyOf(response.length))
    }

    private fun rowsOf(buffer: ByteArray): List<Row>? {
        val envelope = Ber.read(buffer, 0)?.takeIf { it.tag == Ber.SEQUENCE } ?: return null
        val version = Ber.read(buffer, envelope.start) ?: return null
        val communityElement = Ber.read(buffer, version.next) ?: return null
        val pdu = Ber.read(buffer, communityElement.next)
            ?.takeIf { it.tag == Ber.GET_RESPONSE } ?: return null
        val requestId = Ber.read(buffer, pdu.start) ?: return null
        val errorStatus = Ber.read(buffer, requestId.next) ?: return null
        val errorIndex = Ber.read(buffer, errorStatus.next) ?: return null
        val list = Ber.read(buffer, errorIndex.next)?.takeIf { it.tag == Ber.SEQUENCE } ?: return null

        val rows = ArrayList<Row>()
        var offset = list.start
        while (offset < list.start + list.length) {
            val binding = Ber.read(buffer, offset)?.takeIf { it.tag == Ber.SEQUENCE } ?: break
            val name = Ber.read(buffer, binding.start) ?: break
            val value = Ber.read(buffer, name.next) ?: break
            rows.add(
                Row(
                    oid = Ber.oidText(buffer, name),
                    tag = value.tag,
                    text = if (value.tag == Ber.OID) Ber.oidText(buffer, value)
                    else Ber.text(buffer, value),
                    number = when (value.tag) {
                        Ber.INTEGER, Ber.COUNTER32, Ber.GAUGE32, Ber.TIME_TICKS, Ber.COUNTER64 ->
                            Ber.number(buffer, value)
                        else -> null
                    },
                    raw = Ber.bytes(buffer, value),
                )
            )
            offset = binding.next
        }
        return rows
    }

    /** Herstellernummern, wie sie bei der IANA vergeben sind. */
    private val ENTERPRISES = mapOf(
        9 to "Cisco",
        11 to "HP",
        171 to "D-Link",
        207 to "Allied Telesis",
        232 to "HPE",
        252 to "Netgear",
        259 to "Accton",
        674 to "Dell",
        890 to "Zyxel",
        1916 to "Extreme Networks",
        2011 to "Huawei",
        2435 to "Brother",
        3955 to "Linksys",
        4526 to "Netgear",
        6574 to "Synology",
        8072 to "Net-SNMP",
        11863 to "TP-Link",
        14988 to "MikroTik",
        24681 to "QNAP",
        25506 to "H3C",
        41112 to "Ubiquiti",
        47196 to "Aruba",
    )
}
