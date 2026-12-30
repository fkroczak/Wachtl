package de.wachtl.scan.unifi

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Auswertung der Controller-Antworten, mit Daten im Aufbau eines UniFi Network 8.x. */
class UnifiParseTest {

    private val networks = JSONArray("""[
      {"_id":"n1","name":"Default","purpose":"corporate"},
      {"_id":"n10","name":"IoT","purpose":"corporate","vlan_enabled":true,"vlan":"10"},
      {"_id":"n20","name":"Gast","purpose":"guest","vlan_enabled":true,"vlan":20},
      {"_id":"wan","name":"Internet","purpose":"wan"}
    ]""")

    private val portconf = JSONArray("""[
      {"_id":"pAll","name":"All","native_networkconf_id":"n1","forward":"all"},
      {"_id":"pIoT","name":"IoT","native_networkconf_id":"n10","forward":"native"}
    ]""")

    private val devices = JSONArray("""[
      {"mac":"AA:AA:AA:00:00:01","ip":"192.168.1.1","name":"Gateway","model":"UCGULTRA","type":"udm",
       "port_table":[{"port_idx":1,"name":"Port 1","up":true,"speed":1000,"portconf_id":"pAll"}]},
      {"mac":"aa:aa:aa:00:00:02","ip":"192.168.1.2","name":"Switch Büro","model":"USWLite8PoE","type":"usw",
       "uplink":{"uplink_mac":"aa:aa:aa:00:00:01","uplink_remote_port":1,"port_idx":8},
       "port_overrides":[{"port_idx":3,"portconf_id":"pIoT"}],
       "port_table":[
         {"port_idx":1,"name":"Drucker","up":true,"speed":100,"portconf_id":"pAll"},
         {"port_idx":2,"name":"Port 2","up":true,"speed":1000,"portconf_id":"pAll"},
         {"port_idx":3,"name":"Port 3","up":false,"speed":0},
         {"port_idx":8,"name":"Port 8","up":true,"speed":1000,"portconf_id":"pAll"}]},
      {"mac":"aa:aa:aa:00:00:03","ip":"192.168.1.3","name":"AP Flur","model":"U6Lite","type":"uap",
       "uplink":{"uplink_mac":"aa:aa:aa:00:00:02","uplink_remote_port":2,"port_idx":1},
       "port_table":[{"port_idx":1,"up":true,"speed":1000}]}
    ]""")

    private val clients = JSONArray("""[
      {"mac":"BB:00:00:00:00:01","ip":"192.168.1.50","hostname":"brother","is_wired":true,
       "sw_mac":"aa:aa:aa:00:00:02","sw_port":1,"network":"Default"},
      {"mac":"bb:00:00:00:00:02","ip":"192.168.10.20","name":"Kühlschrank","is_wired":false,
       "ap_mac":"aa:aa:aa:00:00:03","essid":"Haus-IoT","network_id":"n10"}
    ]""")

    private val snap = Unifi.parse("192.168.1.1", "default", true, "AB:CD", devices, clients, networks, portconf)

    @Test
    fun vlansAusDenNetzwerken() = assertEquals(mapOf(1 to "Default", 10 to "IoT", 20 to "Gast"), snap.vlans)

    @Test
    fun nurSwitchesUndGatewaysAlsSwitches() =
        assertEquals(listOf("Gateway", "Switch Büro"), snap.switches.map { it.name })

    @Test
    fun clientHaengtAmRichtigenPort() {
        val sw = snap.switches.first { it.name == "Switch Büro" }
        val p1 = sw.ports.first { it.ifIndex == 1 }
        assertEquals(listOf("bb:00:00:00:00:01"), p1.macs)
        assertEquals("Drucker", p1.alias)
        assertEquals(1, p1.pvid)
        assertEquals(listOf(10, 20), p1.taggedVlans)
    }

    @Test
    fun portUeberschreibungGewinntVorProfil() {
        val p3 = snap.switches.first { it.name == "Switch Büro" }.ports.first { it.ifIndex == 3 }
        assertEquals(10, p3.pvid)
        assertTrue(p3.taggedVlans.isEmpty())
    }

    @Test
    fun accessPointIstNachbarUndUplinkErkannt() {
        val sw = snap.switches.first { it.name == "Switch Büro" }
        val p2 = sw.ports.first { it.ifIndex == 2 }
        assertEquals("AP Flur", p2.neighbours.single().label)
        val p8 = sw.ports.first { it.ifIndex == 8 }
        assertTrue("Port 8 führt zum Gateway", p8.isUplink)
    }

    @Test
    fun wlanClientMitVlanUndAp() {
        val c = snap.clientByIp("192.168.10.20")!!
        assertEquals(10, c.vlan)
        assertEquals("AP Flur", snap.deviceByMac(c.apMac)!!.name)
        assertEquals("192.168.10.20", snap.macToIp["bb:00:00:00:00:02"])
    }
}
