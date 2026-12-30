package de.wachtl.scan.unifi

import de.wachtl.scan.model.Neighbour
import de.wachtl.scan.model.SwitchPort
import de.wachtl.scan.model.SwitchTopology
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * Liest Ports, VLANs und Clients aus einem UniFi-Netzwerk-Controller.
 *
 * UniFi gibt die Zuordnung "welches Gerät hängt an welchem Port" nicht über SNMP heraus,
 * der Controller kennt sie aber genau. Unterstützt werden UniFi OS (Dream Machine, Cloud
 * Gateway, Cloud Key Gen2, Express) und der klassische Network-Controller auf Port 8443.
 *
 * Es wird nur gelesen. Ein lokales Konto mit der Rolle "Nur ansehen" genügt; Cloud-Konten
 * mit Zwei-Faktor-Anmeldung gehen über diese Schnittstelle nicht.
 */
object Unifi {

    class UnifiError(message: String) : Exception(message)

    data class Login(val host: String, val user: String, val password: String, val site: String? = null)

    data class Client(
        val mac: String,
        val ip: String?,
        val name: String?,
        val wired: Boolean,
        val switchMac: String?,
        val switchPort: Int?,
        val apMac: String?,
        val essid: String?,
        val network: String?,
        val vlan: Int?,
    )

    data class UDevice(val mac: String, val ip: String?, val name: String, val model: String, val type: String)

    data class Snapshot(
        val controller: String,
        val site: String,
        val unifiOs: Boolean,
        val fingerprint: String?,
        val switches: List<SwitchTopology>,
        val devices: List<UDevice>,
        val clients: List<Client>,
        val vlans: Map<Int, String>,
    ) {
        val macToIp: Map<String, String> get() =
            (clients.mapNotNull { c -> c.ip?.let { c.mac to it } } +
                devices.mapNotNull { d -> d.ip?.let { d.mac to it } }).toMap()

        fun clientByIp(ip: String): Client? = clients.firstOrNull { it.ip == ip }
        fun deviceByMac(mac: String?): UDevice? = devices.firstOrNull { it.mac == mac?.lowercase() }
    }

    private const val TIMEOUT_MS = 8000

    // ------------------------------------------------------------------ Ablauf
    /**
     * Meldet sich an, liest und meldet sich wieder ab.
     *
     * @param pin erwarteter SHA-256-Fingerabdruck des Zertifikats; null beim ersten Mal
     */
    suspend fun read(login: Login, pin: String?, onStep: (String) -> Unit = {}): Snapshot =
        withContext(Dispatchers.IO) {
            onStep("Anmeldung")
            val session = signIn(login, pin)
            try {
                onStep("Standorte")
                val sites = session.getData("/api/self/sites")
                val siteNames = (0 until sites.length()).map { sites.getJSONObject(it).optString("name") }
                val site = login.site?.takeIf { it in siteNames }
                    ?: "default".takeIf { it in siteNames }
                    ?: siteNames.firstOrNull()
                    ?: throw UnifiError("Der Controller nennt keinen Standort, auf den das Konto zugreifen darf.")
                onStep("Geräte")
                val devices = session.getData("/api/s/$site/stat/device")
                onStep("Clients")
                val clients = session.getData("/api/s/$site/stat/sta")
                onStep("Netzwerke")
                val networks = runCatching { session.getData("/api/s/$site/rest/networkconf") }.getOrDefault(JSONArray())
                val portconf = runCatching { session.getData("/api/s/$site/rest/portconf") }.getOrDefault(JSONArray())
                parse(
                    controller = login.host, site = site, unifiOs = session.unifiOs,
                    fingerprint = session.fingerprint,
                    devices = devices, clients = clients, networks = networks, portconf = portconf,
                )
            } finally {
                runCatching { session.signOut() }
            }
        }

    // ------------------------------------------------------------------ Anmeldung
    private class Session(
        val base: String,
        val prefix: String,
        val unifiOs: Boolean,
        val cookie: String,
        val csrf: String?,
        val fingerprint: String?,
        val pin: String?,
    ) {
        fun getData(path: String): JSONArray {
            val r = http("GET", "$base$prefix$path", null, cookie, csrf, pin)
            when (r.code) {
                200 -> Unit
                401, 403 -> throw UnifiError("Der Controller verweigert $path – dem Konto fehlen Rechte für diesen Standort.")
                else -> throw UnifiError("Der Controller antwortet auf $path mit HTTP ${r.code}.")
            }
            val json = runCatching { JSONObject(r.body) }.getOrNull()
                ?: throw UnifiError("Unerwartete Antwort auf $path.")
            return json.optJSONArray("data") ?: JSONArray()
        }

        fun signOut() {
            http("POST", base + if (unifiOs) "/api/auth/logout" else "/api/logout", "{}", cookie, csrf, pin)
        }
    }

    private fun signIn(login: Login, pin: String?): Session {
        val host = login.host.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')
        if (host.isBlank()) throw UnifiError("Adresse des Controllers fehlt.")
        if (login.user.isBlank() || login.password.isBlank()) throw UnifiError("Benutzer und Passwort eintragen.")
        val body = JSONObject().put("username", login.user).put("password", login.password)
            .put("remember", false).toString()
        val explicitPort = host.substringAfterLast(":", "").toIntOrNull()

        // 1. UniFi OS: Anmeldung unter /api/auth/login, Netzwerk-App unter /proxy/network
        if (explicitPort == null || explicitPort == 443) {
            val base = "https://${host.substringBefore(":")}" + (explicitPort?.let { ":$it" } ?: "")
            val r = runCatching { http("POST", "$base/api/auth/login", body, null, null, pin) }
                .getOrElse { e -> if (explicitPort == 443) throw unreachable(e) else null }
            if (r != null && r.code != 404) {
                check(r, login)
                return Session(base, "/proxy/network", true, r.cookies, r.header("x-csrf-token"), r.fingerprint, pin ?: r.fingerprint)
            }
        }
        // 2. Klassischer Controller: /api/login, meist auf Port 8443
        val port = explicitPort ?: 8443
        val base = "https://${host.substringBefore(":")}:$port"
        val r = runCatching { http("POST", "$base/api/login", body, null, null, pin) }
            .getOrElse { throw unreachable(it) }
        if (r.code == 404) throw UnifiError("Unter dieser Adresse läuft kein UniFi-Netzwerk-Controller.")
        check(r, login)
        return Session(base, "", false, r.cookies, r.header("x-csrf-token"), r.fingerprint, pin ?: r.fingerprint)
    }

    private fun unreachable(e: Throwable): UnifiError = when (e) {
        is UnifiError -> e
        is javax.net.ssl.SSLException ->
            if (e.cause is CertificateException || e.message?.contains("Zertifikat") == true)
                UnifiError("Das Zertifikat des Controllers hat sich seit der letzten Anmeldung geändert. " +
                    "Falls das gewollt ist, den festgehaltenen Fingerabdruck verwerfen.")
            else UnifiError("TLS-Verbindung zum Controller fehlgeschlagen: ${e.message}")
        else -> UnifiError("Controller nicht erreichbar: ${e.message ?: e.javaClass.simpleName}")
    }

    private fun check(r: Response, login: Login) {
        val text = r.body.lowercase()
        when {
            r.code in 200..299 && r.cookies.isNotBlank() -> return
            r.code == 499 || "mfa" in text || "2fa" in text || "two-factor" in text ->
                throw UnifiError("Dieses Konto verlangt Zwei-Faktor-Anmeldung. Im Controller einen " +
                    "lokalen Benutzer ohne 2FA anlegen – die Rolle \"Nur ansehen\" genügt.")
            r.code == 429 -> throw UnifiError("Zu viele Anmeldeversuche – der Controller sperrt kurz. In ein paar Minuten erneut.")
            r.code == 400 || r.code == 401 || r.code == 403 ->
                throw UnifiError("Anmeldung als ${login.user} abgelehnt: Benutzer oder Passwort falsch. " +
                    "UniFi-Cloud-Konten (ui.com) gehen hier nicht, nur lokale Konten.")
            else -> throw UnifiError("Anmeldung fehlgeschlagen (HTTP ${r.code}).")
        }
    }

    // ------------------------------------------------------------------ HTTP
    private class Response(val code: Int, val body: String, val headers: Map<String, List<String>>, val fingerprint: String?) {
        fun header(name: String): String? =
            headers.entries.firstOrNull { it.key?.equals(name, ignoreCase = true) == true }?.value?.firstOrNull()

        /** Alle gesetzten Cookies als Cookie-Kopfzeile. */
        val cookies: String get() = headers.entries
            .filter { it.key?.equals("set-cookie", ignoreCase = true) == true }
            .flatMap { it.value }
            .map { it.substringBefore(";") }
            .filter { "=" in it && !it.endsWith("=") }
            .joinToString("; ")
    }

    /**
     * Ein HTTPS-Aufruf an den Controller.
     *
     * Controller im LAN haben fast immer ein selbst ausgestelltes Zertifikat, das keine
     * Zertifizierungsstelle kennt. Statt die Prüfung abzuschalten, hält die App den
     * Fingerabdruck beim ersten Kontakt fest, zeigt ihn an und verlangt ihn danach wieder:
     * Ändert sich das Zertifikat mitten in der Sitzung, bricht die Verbindung ab.
     */
    private fun http(method: String, url: String, body: String?, cookie: String?, csrf: String?, pin: String?): Response {
        var seen: String? = null
        val trust = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) =
                throw CertificateException("nicht vorgesehen")
            override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String?) {
                if (chain.isEmpty()) throw CertificateException("Kein Zertifikat")
                val fp = fingerprint(chain[0])
                seen = fp
                if (pin != null && !fp.equals(pin, ignoreCase = true)) {
                    throw CertificateException("Zertifikat geändert")
                }
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            if (this is HttpsURLConnection) {
                sslSocketFactory = ssl.socketFactory
                // Angesprochen wird per IP; der Name im Zertifikat passt dann nie. Geschützt
                // ist die Verbindung über den festgehaltenen Fingerabdruck.
                hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }
            }
            requestMethod = method
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            cookie?.takeIf { it.isNotBlank() }?.let { setRequestProperty("Cookie", it) }
            csrf?.let { setRequestProperty("X-CSRF-Token", it) }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write(body.toByteArray()) }
            }
        }
        try {
            val code = connection.responseCode
            val stream = if (code >= 400) connection.errorStream else connection.inputStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            return Response(code, text, connection.headerFields.filterKeys { it != null }, seen)
        } catch (e: IOException) {
            throw e
        } finally {
            connection.disconnect()
        }
    }

    private fun fingerprint(cert: X509Certificate): String =
        MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString(":") { "%02X".format(it) }

    // ------------------------------------------------------------------ Auswerten
    /** Wandelt die Antworten des Controllers in Ports, VLANs und Clients um. Ohne Netz testbar. */
    internal fun parse(
        controller: String,
        site: String,
        unifiOs: Boolean,
        fingerprint: String?,
        devices: JSONArray,
        clients: JSONArray,
        networks: JSONArray,
        portconf: JSONArray,
    ): Snapshot {
        // Netzwerke: ID → VLAN. Das Standard-LAN hat keine VLAN-Angabe und läuft auf 1.
        val vlanOfNetwork = HashMap<String, Int>()
        val vlans = sortedMapOf<Int, String>()
        networks.objects().forEach { n ->
            if (n.optString("purpose") == "wan") return@forEach
            val id = n.optString("_id")
            val enabled = n.optBoolean("vlan_enabled", n.has("vlan"))
            val vlan = if (enabled) n.optString("vlan").toIntOrNull() ?: 1 else 1
            vlanOfNetwork[id] = vlan
            vlans.putIfAbsent(vlan, n.optString("name"))
        }
        val profiles = portconf.objects().associateBy { it.optString("_id") }

        val devs = devices.objects().map { d ->
            UDevice(
                mac = d.optString("mac").lowercase(),
                ip = d.optString("ip").ifBlank { null },
                name = d.optString("name").ifBlank { d.optString("model") },
                model = d.optString("model"),
                type = d.optString("type"),
            )
        }
        val devByMac = devs.associateBy { it.mac }

        val cls = clients.objects().map { c ->
            Client(
                mac = c.optString("mac").lowercase(),
                ip = c.optString("ip").ifBlank { c.optString("last_ip").ifBlank { null } },
                name = c.optString("name").ifBlank { c.optString("hostname").ifBlank { null } },
                wired = c.optBoolean("is_wired"),
                switchMac = c.optString("sw_mac").lowercase().ifBlank { null },
                switchPort = c.optInt("sw_port", -1).takeIf { it >= 0 },
                apMac = c.optString("ap_mac").lowercase().ifBlank { null },
                essid = c.optString("essid").ifBlank { null },
                network = c.optString("network").ifBlank { null },
                vlan = c.optInt("vlan", -1).takeIf { it >= 0 }
                    ?: c.optString("network_id").let { vlanOfNetwork[it] },
            )
        }

        fun kindWord(type: String) = when (type) {
            "uap" -> "UniFi access point"
            "usw" -> "UniFi switch"
            else -> "UniFi gateway"
        }

        val switches = devices.objects().filter { d ->
            d.optString("type") in setOf("usw", "udm", "ugw", "uxg", "udr", "ucg") &&
                (d.optJSONArray("port_table")?.length() ?: 0) > 0
        }.map { d ->
            val mac = d.optString("mac").lowercase()
            val overrides = d.optJSONArray("port_overrides").objects()
                .associateBy { it.optInt("port_idx", -1) }
            val ownUplink = d.optJSONObject("uplink")
            val upstream = ownUplink?.optString("uplink_mac")?.lowercase()?.let { devByMac[it] }
            val ownUplinkPort = ownUplink?.optInt("port_idx", -1)?.takeIf { it > 0 }
            val lldp = d.optJSONArray("lldp_table").objects().groupBy { it.optInt("local_port_idx", -1) }
            val gaps = ArrayList<String>()

            val ports = d.optJSONArray("port_table").objects().map { p ->
                val idx = p.optInt("port_idx")
                val o = overrides[idx]
                val profile = (o?.optString("portconf_id") ?: p.optString("portconf_id"))
                    .takeIf { !it.isNullOrBlank() }?.let { profiles[it] }
                fun pick(key: String): String? =
                    listOf(o, p, profile).firstNotNullOfOrNull { it?.optString(key)?.takeIf(String::isNotBlank) }
                val nativeNet = pick("native_networkconf_id")
                val pvid = nativeNet?.let { vlanOfNetwork[it] } ?: if (profile == null && o == null) 1 else null
                val mgmt = pick("tagged_vlan_mgmt") ?: when (pick("forward")) {
                    "all" -> "auto"
                    "native", "disabled" -> "block_all"
                    "customize" -> "custom"
                    else -> null
                }
                val explicit = listOf(o, p, profile).firstNotNullOfOrNull { it?.optJSONArray("tagged_networkconf_ids") }
                    ?.strings().orEmpty().mapNotNull { vlanOfNetwork[it] }
                val excluded = listOf(o, p, profile).firstNotNullOfOrNull { it?.optJSONArray("excluded_networkconf_ids") }
                    ?.strings().orEmpty().mapNotNull { vlanOfNetwork[it] }.toSet()
                val tagged = when (mgmt) {
                    "block_all" -> emptyList()
                    "custom" -> explicit
                    "auto" -> vlans.keys.filter { it != pvid && it !in excluded }
                    else -> explicit
                }.distinct().sorted()

                val portClients = cls.filter { it.switchMac == mac && it.switchPort == idx }
                val downstream = devices.objects().filter { other ->
                    val u = other.optJSONObject("uplink") ?: return@filter false
                    u.optString("uplink_mac").lowercase() == mac && u.optInt("uplink_remote_port", -1) == idx
                }
                val neighbours = downstream.map { other ->
                    Neighbour(
                        sysName = other.optString("name").ifBlank { other.optString("model") },
                        portId = other.optJSONObject("uplink")?.optInt("port_idx")?.let { "Port $it" }.orEmpty(),
                        portDesc = "",
                        chassisId = other.optString("mac").lowercase(),
                        descr = kindWord(other.optString("type")) + " " + other.optString("model"),
                    )
                }.toMutableList()
                if (idx == ownUplinkPort && upstream != null) {
                    neighbours += Neighbour(upstream.name, "", "", upstream.mac, kindWord(upstream.type) + " " + upstream.model)
                }
                lldp[idx].orEmpty().forEach { l ->
                    val chassis = l.optString("chassis_id").lowercase()
                    if (neighbours.none { it.chassisId == chassis }) {
                        neighbours += Neighbour(devByMac[chassis]?.name.orEmpty(), l.optString("port_id"), "", chassis, "")
                    }
                }
                val rawName = p.optString("name")
                SwitchPort(
                    ifIndex = idx,
                    bridgePort = idx,
                    name = "Port $idx",
                    alias = rawName.takeIf { it.isNotBlank() && !it.matches(Regex("Port \\d+")) },
                    up = p.optBoolean("up"),
                    speedMbit = p.optInt("speed", 0).takeIf { it > 0 && p.optBoolean("up") },
                    pvid = pvid,
                    taggedVlans = tagged,
                    neighbours = neighbours,
                    macs = (portClients.map { it.mac } + downstream.map { it.optString("mac").lowercase() }).distinct(),
                )
            }
            if (vlans.isEmpty()) gaps += "Netzwerke (VLANs) ließen sich nicht lesen – dem Konto fehlen vermutlich Rechte."
            SwitchTopology(
                ip = d.optString("ip"),
                name = d.optString("name").ifBlank { d.optString("model") },
                vendor = "Ubiquiti ${d.optString("model")}".trim(),
                community = "UniFi-Controller",
                ports = ports,
                vlans = vlans.toMap(),
                gaps = gaps,
            )
        }
        return Snapshot(controller, site, unifiOs, fingerprint, switches, devs, cls, vlans.toMap())
    }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun JSONArray.strings(): List<String> = (0 until length()).map { optString(it) }
}
