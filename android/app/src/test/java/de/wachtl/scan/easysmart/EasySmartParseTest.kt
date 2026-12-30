package de.wachtl.scan.easysmart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Auswertung der Easy-Smart-Seiten, im Aufbau eines TL-SG105PE. */
class EasySmartParseTest {

    private val sys = """
        <script>
        var info_ds = {
        descriStr:[
        "TL-SG105PE"
        ],
        macStr:[
        "AC-15-A2-11-22-33"
        ],
        ipStr:[
        "192.168.1.5"
        ],
        firmwareStr:[
        "1.0.0 Build 20230218 Rel.50633"
        ],
        hardwareStr:[
        "TL-SG105PE 1.0"
        ]
        };
        </script>"""

    private val settings = """
        var max_port_num = 5;
        var all_info = {
        state:[1,1,1,1,0,0,0],
        trunk_info:[0,0,0,0,0,0,0],
        spd_cfg:[1,1,1,1,1,0,0],
        spd_act:[6,5,0,6,0,0,0],
        fc_cfg:[0,0,0,0,0,0,0],
        fc_act:[0,0,0,0,0,0,0]
        };"""

    private val stats = """
        var max_port_num = 5;
        var all_info = {
        state:[1,1,1,1,0,0,0],
        link_status:[6,5,0,6,0,0,0],
        pkts:[1000,0,2000,3,500,0,600,0,0,0,0,0,9000,1,8000,0,0,0,0,0,0,0]
        };"""

    private val qvlan = """
        var qvlan_ds = {
        state:1,
        portNum:5,
        vids:[1,10],
        count:2,
        maxVids:32,
        names:["Default_VLAN","IoT"],
        tagMbrs:[0,8],
        untagMbrs:[27,4]
        };"""

    private val pvid = """
        var pvid_ds = {
        state:1,
        portNum:5,
        pvids:[1,1,10,1,1]
        };"""

    private val snap = EasySmart.parse("192.168.1.5", sys, settings, stats, qvlan, pvid, null, true)

    @Test
    fun systemInfo() {
        assertEquals("TL-SG105PE", snap.info!!.model)
        assertEquals("ac:15:a2:11:22:33", snap.info!!.mac)
    }

    @Test
    fun portsMitGeschwindigkeit() {
        assertEquals(5, snap.ports.size)
        assertEquals(1000, snap.ports[0].speedMbit)
        assertEquals(100, snap.ports[1].speedMbit)
        assertNull(snap.ports[2].speedMbit)
        assertEquals(false, snap.ports[4].enabled)
    }

    @Test
    fun paketzaehlerJePort() {
        assertEquals(1000L, snap.ports[0].txGood)
        assertEquals(3L, snap.ports[0].rxBad)
        assertEquals(9000L, snap.ports[3].txGood)
    }

    @Test
    fun vlansUndPvid() {
        assertEquals("802.1Q", snap.vlanMode)
        assertEquals(mapOf(1 to "Default_VLAN", 10 to "IoT"), snap.vlans)
        assertEquals(10, snap.ports[2].pvid)
        assertEquals(listOf(10), snap.ports[3].tagged)   // tagMbrs 8 = Port 4
        assertEquals(listOf(10), snap.ports[2].untagged) // untagMbrs 4 = Port 3
    }

    @Test
    fun wirdZurTopologie() {
        val topo = snap.toTopology()
        assertEquals("TL-SG105PE", topo.name)
        assertEquals(3, topo.activePorts.size)
    }
}
