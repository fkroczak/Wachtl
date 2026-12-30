package de.wachtl.scan.wifi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Prüft, dass zwei Funkmodule eines APs als ein Gerät zählen – der Kern der Korrektur
 * "2 Access Points, nicht 4". Die BSSIDs stammen aus echten UniFi-Geräten.
 */
class ApGroupingTest {

    private fun ap(bssid: String, freq: Int, rssi: Int, width: Int = 20) =
        Ap(ssid = "ichrootdunix", bssid = bssid, freqMhz = freq, rssi = rssi,
            widthMhz = width, capabilities = "[WPA2-PSK-CCMP][ESS]")

    // Büro: 2,4 GHz und 5 GHz desselben Geräts
    private val bueroG24 = ap("7a:f9:2c:c0:c1:57", 2462, -62)   // Kanal 11
    private val bueroG5 = ap("74:f9:2c:c0:c1:58", 5180, -70, 40) // Kanal 36
    // Wohnzimmer: zweites Gerät
    private val wohnG24 = ap("7a:f9:2c:c0:7e:88", 2412, -60)    // Kanal 1
    private val wohnG5 = ap("74:f9:2c:c0:7e:89", 5220, -70, 40) // Kanal 44

    @Test
    fun zweiBaenderEinesApsTeilenEineGeraetekennung() {
        assertEquals(bueroG24.deviceId, bueroG5.deviceId)
        assertEquals(wohnG24.deviceId, wohnG5.deviceId)
    }

    @Test
    fun verschiedeneApsHabenVerschiedeneKennung() {
        assertTrue(bueroG24.deviceId != wohnG24.deviceId)
    }

    @Test
    fun vierBssidsSindZweiAccessPoints() {
        val net = Network("ichrootdunix", listOf(bueroG24, bueroG5, wohnG24, wohnG5))
        assertEquals(2, net.accessPoints.size)
        assertEquals(4, net.aps.size)
    }

    @Test
    fun ueberlappungWirdJeBandGezaehlt() {
        val net = Network("ichrootdunix", listOf(bueroG24, bueroG5, wohnG24, wohnG5))
        // auf jedem Band genau zwei Geräte über -70 dBm, nicht vier
        assertEquals(2, net.devicesAbove(Band.G24, -70).size)
        assertEquals(2, net.devicesAbove(Band.G5, -70).size)
    }

    @Test
    fun einGeraetMitEinemFunkmodulBleibtEines() {
        val net = Network("ichrootdunix", listOf(bueroG24, bueroG5))
        assertEquals(1, net.accessPoints.size)
        assertEquals(listOf(Band.G24, Band.G5), net.accessPoints.first().bands)
    }
}
