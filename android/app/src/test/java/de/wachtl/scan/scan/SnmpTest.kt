package de.wachtl.scan.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Prüft die SNMP-Schicht gegen einen echten Agenten auf 127.0.0.1.
 *
 * Läuft dort keiner, werden die Tests übersprungen statt rot – auf einem Rechner ohne snmpd
 * soll der Build nicht scheitern. Auf einem Rechner mit snmpd prüfen sie, was sich sonst nur
 * am Kundenswitch zeigen würde: ob GETBULK richtig kodiert ist, ob der Walk am Ende eines
 * Zweiges aufhört und ob die Tabellenindizes stimmen.
 */
class SnmpTest {

    private val community = "public"
    private val host = "127.0.0.1"

    private fun agentAvailable(): Boolean = Snmp.query(host, listOf(community)) != null

    @Test
    fun liestDieSystembeschreibung() {
        assumeTrue("Kein SNMP-Agent auf 127.0.0.1", agentAvailable())
        val info = Snmp.query(host, listOf(community))
        requireNotNull(info)
        assertEquals(community, info.community)
        assertTrue("sysDescr ist leer", info.descr.isNotBlank())
    }

    @Test
    fun falscheCommunityBleibtOhneAntwort() {
        assumeTrue("Kein SNMP-Agent auf 127.0.0.1", agentAvailable())
        assertEquals(null, Snmp.query(host, listOf("ganz-sicher-nicht-gesetzt")))
    }

    @Test
    fun walkLiestDieSchnittstellenTabelle() {
        assumeTrue("Kein SNMP-Agent auf 127.0.0.1", agentAvailable())
        val rows = Snmp.walk(host, community, Mib.IF_DESCR)
        assertTrue("Keine Schnittstellen gelesen", rows.isNotEmpty())
        // Jede Zeile muss im abgefragten Zweig liegen und einen auswertbaren Index haben.
        rows.forEach { row ->
            assertTrue("OID verlässt den Zweig: ${row.oid}", row.oid.startsWith(Mib.IF_DESCR + "."))
            assertTrue("Index ist keine Zahl: ${row.suffixOf(Mib.IF_DESCR)}",
                row.suffixOf(Mib.IF_DESCR).toIntOrNull() != null)
        }
        assertTrue("lo fehlt", rows.any { it.text == "lo" })
    }

    @Test
    fun walkEndetAmEndeDesZweigs() {
        assumeTrue("Kein SNMP-Agent auf 127.0.0.1", agentAvailable())
        val descr = Snmp.walk(host, community, Mib.IF_DESCR)
        val type = Snmp.walk(host, community, Mib.IF_TYPE)
        // Beide Tabellen haben dieselbe Zeilenzahl; liefe der Walk über das Ende hinaus,
        // käme die jeweils nächste Spalte mit.
        assertEquals(descr.size, type.size)
        assertTrue("ifType ist keine Zahl", type.all { it.number != null })
    }

    @Test
    fun walkAufLeeremZweigLiefertNichts() {
        assumeTrue("Kein SNMP-Agent auf 127.0.0.1", agentAvailable())
        // Ein Zweig unter einer frei vergebenen Herstellernummer, den kein Agent kennt.
        assertTrue(Snmp.walk(host, community, "1.3.6.1.4.1.99999.1").isEmpty())
    }

    @Test
    fun berSchreibtOidsMitGrossenTeilen() {
        // 8802 passt nicht in sieben Bit und muss auf zwei Bytes verteilt werden.
        val bytes = Ber.oid("1.0.8802.1.1.2.1.3.7.1.3")
        val element = Ber.read(bytes, 0)
        requireNotNull(element)
        assertEquals(Ber.OID, element.tag)
        assertEquals("1.0.8802.1.1.2.1.3.7.1.3", Ber.oidText(bytes, element))
    }

    @Test
    fun berLiestZahlenOhneVorzeichen() {
        // Ein Gauge32 mit gesetztem höchsten Bit darf nicht negativ werden.
        val raw = byteArrayOf(Ber.GAUGE32.toByte(), 4, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte())
        val element = Ber.read(raw, 0)
        requireNotNull(element)
        assertEquals(4294967295L, Ber.number(raw, element))
    }

    @Test
    fun berFormtMacAdressen() {
        val raw = byteArrayOf(0x00, 0x1A, 0x6B, 0x01, 0x02, 0x03)
        assertEquals("00:1a:6b:01:02:03", Ber.mac(raw))
        assertEquals(null, Ber.mac(byteArrayOf(1, 2, 3)))
    }
}
