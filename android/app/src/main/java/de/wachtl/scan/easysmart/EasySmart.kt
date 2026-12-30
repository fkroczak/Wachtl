package de.wachtl.scan.easysmart

import de.wachtl.scan.model.SwitchPort
import de.wachtl.scan.model.SwitchTopology
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Liest TP-Link "Easy Smart"-Switches (TL-SG105E, TL-SG105PE, TL-SG108E, TL-SG108PE,
 * TL-SG116E …) über ihre Weboberfläche.
 *
 * Diese Geräte können kein SNMP, kein LLDP und zeigen keine MAC-Adresstabelle. Was sie
 * zeigen, liegt in den Seiten der Weboberfläche als JavaScript-Variablen: Portstatus und
 * Geschwindigkeit, 802.1Q-VLANs, PVIDs und Paketzähler je Port. Diese Seiten liest die App
 * nach der Anmeldung, nur lesend.
 *
 * Welches Gerät an welchem Port hängt, verrät der Switch selbst nicht – dafür gibt es
 * [PortFinder], der über die Paketzähler sucht.
 */
object EasySmart {

    class EasySmartError(message: String) : Exception(message)

    const val DEFAULT_USER = "admin"
    const val DEFAULT_PASSWORD = "admin"

    data class Info(val model: String, val mac: String, val ip: String, val firmware: String, val hardware: String)

    data class Port(
        val number: Int,
        val enabled: Boolean,
        /** Ausgehandelte Geschwindigkeit; null bei Link down. */
        val speedMbit: Int?,
        val fullDuplex: Boolean,
        val speedLabel: String,
        val txGood: Long?,
        val txBad: Long?,
        val rxGood: Long?,
        val rxBad: Long?,
        val pvid: Int?,
        val untagged: List<Int>,
        val tagged: List<Int>,
    ) {
        val up: Boolean get() = speedMbit != null
    }

    data class Snapshot(
        val ip: String,
        val info: Info?,
        val ports: List<Port>,
        val vlans: Map<Int, String>,
        /** "802.1Q", "portbasiert" oder "aus". */
        val vlanMode: String,
        val gaps: List<String>,
        /** Gilt noch das Werkspasswort? */
        val defaultPassword: Boolean,
    ) {
        fun toTopology(): SwitchTopology = SwitchTopology(
            ip = ip,
            name = info?.model ?: "TP-Link Easy Smart",
            vendor = "TP-Link Easy Smart",
            community = "Weboberfläche",
            ports = ports.map { p ->
                SwitchPort(
                    ifIndex = p.number, bridgePort = p.number, name = "Port ${p.number}", alias = null,
                    up = p.up, speedMbit = p.speedMbit, pvid = p.pvid, taggedVlans = p.tagged,
                    neighbours = emptyList(), macs = emptyList(),
                )
            },
            vlans = vlans,
            gaps = gaps + "Easy-Smart-Switches zeigen keine MAC-Tabelle: Welches Gerät an welchem " +
                "Port hängt, findet die Portsuche in den Gerätedetails über die Paketzähler.",
        )
    }

    class Session internal constructor(val ip: String, internal val cookie: String?, val defaultPassword: Boolean)

    // ------------------------------------------------------------------ Ablauf
    suspend fun login(ip: String, user: String, password: String): Session = withContext(Dispatchers.IO) {
        val form = "username=${enc(user)}&password=${enc(password)}&cpassword=&logon=Login"
        val r = runCatching { post(ip, "/logon.cgi", form, null) }.getOrElse {
            throw EasySmartError("Keine Weboberfläche erreichbar unter http://$ip/ (${it.message}).")
        }
        val session = Session(ip, r.cookie, user == DEFAULT_USER && password == DEFAULT_PASSWORD)
        // Erfolgreich ist die Anmeldung, wenn danach eine Datenseite kommt statt der Anmeldeseite.
        val probe = runCatching { get(session, "/SystemInfoRpm.htm") }.getOrNull()
        if (probe == null || "info_ds" !in probe) {
            val code = Regex("logonInfo\\s*=\\s*new Array\\(\\s*(\\d+)").find(r.body)?.groupValues?.get(1)?.toIntOrNull()
            throw EasySmartError(
                when {
                    "logonInfo" !in r.body && "info_ds" !in r.body && probe?.contains("logon") != true ->
                        "Das sieht nicht nach einem TP-Link Easy Smart Switch aus."
                    code == null || code == 1 || code == 2 ->
                        "Anmeldung abgelehnt: Benutzer oder Passwort falsch."
                    else -> "Anmeldung abgelehnt (Code $code). Häufige Gründe: schon jemand angemeldet " +
                        "(das Gerät erlaubt nur eine Sitzung) oder zu viele Fehlversuche."
                }
            )
        }
        session
    }

    suspend fun read(session: Session): Snapshot = withContext(Dispatchers.IO) {
        val gaps = ArrayList<String>()
        fun page(path: String): String? = runCatching { get(session, path) }.getOrNull()
            ?.takeIf { "logon.cgi" !in it || "var " in it }

        val sys = page("/SystemInfoRpm.htm")
        val settings = page("/PortSettingRpm.htm")
        val stats = page("/PortStatisticsRpm.htm")
        val qvlan = page("/Vlan8021QRpm.htm")
        val pvid = page("/Vlan8021QPvidRpm.htm")
        val pbvlan = if (qvlan == null || JsVars.obj(qvlan, "qvlan_ds")?.int("state") != 1) page("/VlanPortBasicRpm.htm") else null
        parse(session.ip, sys, settings, stats, qvlan, pvid, pbvlan, session.defaultPassword, gaps)
    }

    /** Nur die gesendeten Pakete je Port – für die Portsuche. */
    suspend fun txCounters(session: Session): List<Long> = withContext(Dispatchers.IO) {
        val stats = get(session, "/PortStatisticsRpm.htm")
        val all = JsVars.obj(stats, "all_info") ?: throw EasySmartError("Paketzähler nicht lesbar.")
        val ports = JsVars.int(stats, "max_port_num") ?: (all.longs("link_status").size - 2).coerceAtLeast(1)
        val pkts = all.longs("pkts")
        (0 until ports).map { pkts.getOrNull(it * 4) ?: 0L }
    }

    suspend fun logout(session: Session) = withContext(Dispatchers.IO) {
        runCatching { get(session, "/Logout.htm") }
    }

    // ------------------------------------------------------------------ Auswerten
    /** Seiteninhalte → Snapshot. Ohne Netz testbar. */
    internal fun parse(
        ip: String,
        sys: String?,
        settings: String?,
        stats: String?,
        qvlan: String?,
        pvidPage: String?,
        portBased: String?,
        defaultPassword: Boolean,
        gaps: MutableList<String> = ArrayList(),
    ): Snapshot {
        val info = sys?.let { JsVars.obj(it, "info_ds") }?.let { o ->
            Info(
                model = o.strings("descriStr").firstOrNull().orEmpty(),
                mac = o.strings("macStr").firstOrNull().orEmpty().replace('-', ':').lowercase(),
                ip = o.strings("ipStr").firstOrNull().orEmpty(),
                firmware = o.strings("firmwareStr").firstOrNull().orEmpty(),
                hardware = o.strings("hardwareStr").firstOrNull().orEmpty(),
            )
        }
        if (info == null) gaps += "Systeminformation nicht lesbar."

        val set = settings?.let { JsVars.obj(it, "all_info") }
        val st = stats?.let { JsVars.obj(it, "all_info") }
        val count = settings?.let { JsVars.int(it, "max_port_num") }
            ?: stats?.let { JsVars.int(it, "max_port_num") }
            ?: qvlan?.let { JsVars.obj(it, "qvlan_ds")?.int("portNum") }
            ?: info?.model?.let { Regex("SG1(\\d\\d)").find(it)?.groupValues?.get(1)?.toIntOrNull()?.let { n -> n % 100 } }
            ?: 0
        if (set == null) gaps += "Porteinstellungen nicht lesbar."
        if (st == null) gaps += "Paketzähler nicht lesbar."

        val state = set?.longs("state") ?: st?.longs("state").orEmpty()
        val speedAct = set?.longs("spd_act") ?: st?.longs("link_status").orEmpty()
        val pkts = st?.longs("pkts").orEmpty()

        // VLANs
        val vlans = sortedMapOf<Int, String>()
        val untaggedBy = HashMap<Int, MutableList<Int>>()
        val taggedBy = HashMap<Int, MutableList<Int>>()
        var pvids: List<Long> = emptyList()
        val q = qvlan?.let { JsVars.obj(it, "qvlan_ds") }
        val mode: String
        if (q != null && q.int("state") == 1) {
            mode = "802.1Q"
            val vids = q.longs("vids").map { it.toInt() }
            val names = q.strings("names")
            val tagM = q.longs("tagMbrs")
            val untagM = q.longs("untagMbrs")
            vids.forEachIndexed { i, vid ->
                vlans[vid] = names.getOrNull(i).orEmpty()
                for (port in 1..count) {
                    val bit = 1L shl (port - 1)
                    if ((tagM.getOrNull(i) ?: 0L) and bit != 0L) taggedBy.getOrPut(port) { mutableListOf() } += vid
                    if ((untagM.getOrNull(i) ?: 0L) and bit != 0L) untaggedBy.getOrPut(port) { mutableListOf() } += vid
                }
            }
            pvids = pvidPage?.let { JsVars.obj(it, "pvid_ds")?.longs("pvids") }.orEmpty()
            if (pvids.isEmpty()) gaps += "PVIDs nicht lesbar."
        } else {
            val pb = portBased?.let { JsVars.obj(it, "pvlan_ds") }
            if (pb != null && pb.int("state") == 1) {
                mode = "portbasiert"
                val vids = pb.longs("vids").map { it.toInt() }
                val mbrs = pb.longs("mbrs")
                vids.forEachIndexed { i, vid ->
                    vlans[vid] = "Port-VLAN $vid"
                    for (port in 1..count) if ((mbrs.getOrNull(i) ?: 0L) and (1L shl (port - 1)) != 0L) {
                        untaggedBy.getOrPut(port) { mutableListOf() } += vid
                    }
                }
            } else {
                mode = "aus"
            }
        }

        val ports = (1..count).map { n ->
            val code = speedAct.getOrNull(n - 1)?.toInt() ?: 0
            Port(
                number = n,
                enabled = (state.getOrNull(n - 1) ?: 1L) == 1L,
                speedMbit = when (code) { 2, 3 -> 10; 4, 5 -> 100; 6 -> 1000; else -> null },
                fullDuplex = code == 3 || code == 5 || code == 6,
                speedLabel = SPEED[code] ?: "unbekannt ($code)",
                txGood = pkts.getOrNull((n - 1) * 4),
                txBad = pkts.getOrNull((n - 1) * 4 + 1),
                rxGood = pkts.getOrNull((n - 1) * 4 + 2),
                rxBad = pkts.getOrNull((n - 1) * 4 + 3),
                pvid = pvids.getOrNull(n - 1)?.toInt() ?: untaggedBy[n]?.firstOrNull(),
                untagged = untaggedBy[n].orEmpty(),
                tagged = taggedBy[n].orEmpty(),
            )
        }
        return Snapshot(ip, info, ports, vlans.toMap(), mode, gaps.toList(), defaultPassword)
    }

    private val SPEED = mapOf(
        0 to "kein Link", 1 to "automatisch", 2 to "10 MBit/s halb", 3 to "10 MBit/s voll",
        4 to "100 MBit/s halb", 5 to "100 MBit/s voll", 6 to "1 GBit/s voll",
    )

    // ------------------------------------------------------------------ HTTP
    private class Reply(val body: String, val cookie: String?)

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun open(ip: String, path: String, cookie: String?): HttpURLConnection =
        (URL("http://$ip$path").openConnection() as HttpURLConnection).apply {
            connectTimeout = 4000
            readTimeout = 6000
            instanceFollowRedirects = false
            // Manche Firmware liefert Seiten nur mit passendem Referer aus.
            setRequestProperty("Referer", "http://$ip/")
            cookie?.let { setRequestProperty("Cookie", it) }
        }

    private fun post(ip: String, path: String, form: String, cookie: String?): Reply {
        val c = open(ip, path, cookie).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            outputStream.use { it.write(form.toByteArray()) }
        }
        try {
            val body = (if (c.responseCode >= 400) c.errorStream else c.inputStream)?.use {
                it.readBytes().toString(Charsets.ISO_8859_1)
            }.orEmpty()
            val cookie2 = c.headerFields.entries.filter { it.key.equals("Set-Cookie", ignoreCase = true) }
                .flatMap { it.value }.joinToString("; ") { it.substringBefore(";") }.ifBlank { null }
            return Reply(body, cookie2)
        } finally {
            c.disconnect()
        }
    }

    private fun get(session: Session, path: String): String {
        val c = open(session.ip, path, session.cookie)
        try {
            if (c.responseCode >= 400) throw EasySmartError("HTTP ${c.responseCode} für $path")
            return c.inputStream.use { it.readBytes().toString(Charsets.ISO_8859_1) }
        } finally {
            c.disconnect()
        }
    }
}

/**
 * Liest die JavaScript-Variablen, in denen Easy-Smart-Seiten ihre Daten tragen, etwa
 * `var all_info = { state:[1,1,0], spd_act:[6,0,5] };`.
 */
internal object JsVars {

    class Obj(private val fields: Map<String, String>) {
        fun raw(key: String): String? = fields[key]
        fun int(key: String): Int? = fields[key]?.trim()?.toIntOrNull()
        fun longs(key: String): List<Long> = list(key).mapNotNull { it.toLongOrNull() }
        fun strings(key: String): List<String> = list(key)
        private fun list(key: String): List<String> {
            val v = fields[key]?.trim() ?: return emptyList()
            val inner = if (v.startsWith("[")) v.removePrefix("[").removeSuffix("]") else v
            return splitTop(inner).map { it.trim().removeSurrounding("\"").removeSurrounding("'") }
                .filter { it.isNotEmpty() }
        }
    }

    fun int(page: String, name: String): Int? =
        Regex("var\\s+$name\\s*=\\s*(\\d+)").find(page)?.groupValues?.get(1)?.toIntOrNull()

    fun obj(page: String, name: String): Obj? {
        val start = Regex("var\\s+$name\\s*=\\s*\\{").find(page) ?: return null
        var i = start.range.last + 1
        var depth = 1
        var inString: Char? = null
        val body = StringBuilder()
        while (i < page.length && depth > 0) {
            val ch = page[i]
            when {
                inString != null -> if (ch == inString) inString = null
                ch == '"' || ch == '\'' -> inString = ch
                ch == '{' || ch == '[' -> depth++
                ch == '}' || ch == ']' -> depth--
            }
            if (depth > 0) body.append(ch)
            i++
        }
        val fields = LinkedHashMap<String, String>()
        splitTop(body.toString()).forEach { part ->
            val key = part.substringBefore(":").trim().removeSurrounding("\"")
            if (key.isNotEmpty() && ":" in part) fields[key] = part.substringAfter(":").trim()
        }
        return Obj(fields)
    }

    /** Teilt an Kommas, die nicht in Klammern oder Anführungszeichen stehen. */
    private fun splitTop(s: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var depth = 0
        var inString: Char? = null
        for (ch in s) {
            when {
                inString != null -> { if (ch == inString) inString = null }
                ch == '"' || ch == '\'' -> inString = ch
                ch == '[' || ch == '{' -> depth++
                ch == ']' || ch == '}' -> depth--
                ch == ',' && depth == 0 -> { out += cur.toString(); cur.clear(); continue }
            }
            cur.append(ch)
        }
        if (cur.isNotBlank()) out += cur.toString()
        return out
    }
}
