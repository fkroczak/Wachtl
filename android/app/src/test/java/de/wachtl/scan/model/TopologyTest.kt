package de.wachtl.scan.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Prüft MAC-Rückschlag und Anschluss-Suche, auf denen die Gerätedetails beruhen. */
class TopologyTest {

    private fun port(name: String, macs: List<String>, pvid: Int? = null) = SwitchPort(
        ifIndex = 1, bridgePort = 1, name = name, alias = null, up = true,
        speedMbit = 1000, pvid = pvid, taggedVlans = emptyList(),
        neighbours = emptyList(), macs = macs,
    )

    @Test
    fun macWirdAusDerArpTabelleZurueckgeschlagen() {
        val state = TopologyState(macToIp = mapOf("aa:bb:cc:dd:ee:ff" to "192.168.1.50"))
        assertEquals("aa:bb:cc:dd:ee:ff", state.macOf("192.168.1.50"))
        assertNull(state.macOf("192.168.1.99"))
    }

    @Test
    fun anschlussWirdAmZugangsportGefunden() {
        val mac = "aa:bb:cc:dd:ee:ff"
        val sw = SwitchTopology(
            ip = "192.168.1.2", name = "Switch", vendor = "HPE", community = "ro",
            ports = listOf(port("Gi1", listOf(mac), pvid = 10)),
            vlans = mapOf(10 to "Büro"), gaps = emptyList(),
        )
        val state = TopologyState(switches = listOf(sw))
        val att = state.attachmentOf(mac)
        assertEquals("192.168.1.2", att?.switchIp)
        assertEquals(10, att?.port?.pvid)
    }

    @Test
    fun amUplinkWirdKeinGeraeteStandortBehauptet() {
        val mac = "aa:bb:cc:dd:ee:ff"
        // ein Port mit vielen gelernten Adressen ist ein Uplink – dort sagt die MAC nichts
        val uplink = port("Gi24", (1..8).map { "00:00:00:00:00:0$it" } + mac)
        val sw = SwitchTopology(
            ip = "192.168.1.2", name = "Switch", vendor = null, community = "ro",
            ports = listOf(uplink), vlans = emptyMap(), gaps = emptyList(),
        )
        assertNull(TopologyState(switches = listOf(sw)).attachmentOf(mac))
    }

    @Test
    fun ohneMacKeinAnschluss() {
        assertNull(TopologyState().attachmentOf(null))
    }
}
