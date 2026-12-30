package de.wachtl.scan.ui

import de.wachtl.scan.wifi.Ap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class NetColorsTest {
    private fun ap(ssid: String, bssid: String, rssi: Int) =
        Ap(ssid = ssid, bssid = bssid, freqMhz = 2412, rssi = rssi, widthMhz = 20, capabilities = "[WPA2]")

    @Test
    fun eigenesNetzIstBlauFremdeVerschieden() {
        val aps = listOf(ap("eigen", "aa:00:00:00:00:01", -50), ap("nachbar", "bb:00:00:00:00:01", -60),
            ap("dritter", "cc:00:00:00:00:01", -70))
        val c = NetColors.of(aps, "eigen")
        assertEquals(NetColors.Own, c["eigen"])
        assertNotEquals(c["nachbar"], c["dritter"])
        assertNotEquals(NetColors.Own, c["nachbar"])
    }
}
