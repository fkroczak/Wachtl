package de.wachtl.scan.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * SNMPv3: Schlüssel gegen die Prüfwerte aus RFC 3414, Abfragen gegen einen echten Net-SNMP-
 * Agenten auf 127.0.0.1.
 *
 * Der Agent braucht diese Benutzer (so legt die CI ihn an, siehe .github/workflows):
 * md5des (MD5/DES), shaaes (SHA/AES), sha256aes (SHA-256/AES), authonly (SHA), noauth.
 * Läuft keiner, werden die Agent-Tests übersprungen.
 */
class SnmpV3Test {

    private val host = "127.0.0.1"

    private val md5des = SnmpAuth.V3("md5des", SnmpAuth.AuthProtocol.MD5, "authpass1",
        SnmpAuth.PrivProtocol.DES, "privpass1")
    private val shaaes = SnmpAuth.V3("shaaes", SnmpAuth.AuthProtocol.SHA1, "authpass2",
        SnmpAuth.PrivProtocol.AES128, "privpass2")
    private val sha256aes = SnmpAuth.V3("sha256aes", SnmpAuth.AuthProtocol.SHA256, "authpass3",
        SnmpAuth.PrivProtocol.AES128, "privpass3")
    private val authonly = SnmpAuth.V3("authonly", SnmpAuth.AuthProtocol.SHA1, "authpass4")
    private val noauth = SnmpAuth.V3("noauth")

    private fun agentWithUsers(): Boolean = runCatching { Snmp.probe(host, noauth) }.isSuccess

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    // ---------------------------------------------------------------- RFC 3414, Anhang A.3
    private val rfcEngine = ByteArray(12).also { it[11] = 2 }

    @Test
    fun schluesselMd5NachRfc3414() = assertEquals(
        "526f5eed9fcce26f8964c2930787d82b",
        hex(Usm.localized(SnmpAuth.AuthProtocol.MD5, "maplesyrup", rfcEngine)),
    )

    @Test
    fun schluesselSha1NachRfc3414() = assertEquals(
        "6695febc9288e36282235fc7151f128497b38f3f",
        hex(Usm.localized(SnmpAuth.AuthProtocol.SHA1, "maplesyrup", rfcEngine)),
    )

    @Test
    fun zuKurzesPasswortWirdVorherAbgelehnt() {
        val v3 = SnmpAuth.V3("x", SnmpAuth.AuthProtocol.SHA1, "kurz")
        assertTrue(v3.problem()!!.contains("8 Zeichen"))
    }

    // ---------------------------------------------------------------- gegen den Agenten
    private fun liest(auth: SnmpAuth) {
        assumeTrue("Kein Net-SNMP-Agent mit v3-Benutzern auf 127.0.0.1", agentWithUsers())
        val info = Snmp.probe(host, auth)
        assertTrue("sysDescr leer", info.descr.isNotBlank())
        val rows = Snmp.walk(host, auth, Mib.IF_DESCR)
        assertTrue("Walk über v3 leer", rows.isNotEmpty())
        assertTrue("lo fehlt", rows.any { it.text == "lo" })
    }

    @Test fun md5UndDes() = liest(md5des)
    @Test fun shaUndAes() = liest(shaaes)
    @Test fun sha256UndAes() = liest(sha256aes)
    @Test fun nurAuthentifizierung() = liest(authonly)
    @Test fun ohneAnmeldung() = liest(noauth)

    private fun scheitertMit(auth: SnmpAuth, expected: String) {
        assumeTrue("Kein Net-SNMP-Agent mit v3-Benutzern auf 127.0.0.1", agentWithUsers())
        try {
            Snmp.probe(host, auth)
            fail("hätte abgelehnt werden müssen")
        } catch (e: Usm.V3Error) {
            assertTrue("Meldung war: ${e.message}", e.message!!.contains(expected))
        }
    }

    @Test
    fun falschesAuthPasswortWirdBenannt() =
        scheitertMit(shaaes.copy(authPassword = "falsch-falsch"), "Authentifizierung abgelehnt")

    @Test
    fun falschesVerfahrenWirdBenannt() =
        scheitertMit(shaaes.copy(auth = SnmpAuth.AuthProtocol.MD5), "Authentifizierung abgelehnt")

    @Test
    fun unbekannterBenutzerWirdBenannt() =
        scheitertMit(noauth.copy(user = "gibtsnicht"), "kennt das Gerät nicht")

    @Test
    fun fehlendeVerschluesselungWirdBenannt() =
        scheitertMit(shaaes.copy(priv = SnmpAuth.PrivProtocol.None, privPassword = ""), "Zugriff verweigert")
}
