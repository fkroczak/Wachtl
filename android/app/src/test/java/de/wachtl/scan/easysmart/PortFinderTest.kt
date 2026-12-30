package de.wachtl.scan.easysmart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PortFinderTest {

    @Test
    fun eindeutigerPortWirdGefunden() {
        // Grundlast: Port 1 (Uplink) 100 Pakete/s, sonst ruhig. Schwall 1500 an Port 3.
        val c0 = listOf(0L, 0, 0, 0, 0)
        val c1 = listOf(150L, 3, 0, 1, 0)          // 1,5 s Grundlast
        val c2 = listOf(300L, 5, 1480, 2, 0)       // 1,5 s mit Schwall
        val r = PortFinder.evaluate(c0, c1, c2, 1.5, 1.5, 1500)
        assertEquals(3, r.port)
    }

    @Test
    fun grundlastWirdAbgezogen() {
        // Port 1 hat viel Verkehr, der Schwall geht an Port 2.
        val r = PortFinder.evaluate(
            listOf(0L, 0), listOf(3000L, 0), listOf(6000L, 1400), 1.5, 1.5, 1500,
        )
        assertEquals(2, r.port)
    }

    @Test
    fun keinPortHeisstNichtHinterDiesemSwitch() {
        val r = PortFinder.evaluate(listOf(0L, 0, 0), listOf(10L, 0, 0), listOf(20L, 1, 0), 1.5, 1.5, 1500)
        assertNull(r.port)
        assertTrue(r.note.contains("nicht hinter diesem Switch"))
    }

    @Test
    fun zweiAehnlicheZuwaechseSindNichtEindeutig() {
        val r = PortFinder.evaluate(listOf(0L, 0), listOf(0L, 0), listOf(1400L, 1000), 1.5, 1.5, 1500)
        assertNull(r.port)
        assertTrue(r.note.startsWith("Nicht eindeutig"))
    }
}
