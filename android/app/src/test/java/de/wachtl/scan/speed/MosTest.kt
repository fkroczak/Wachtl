package de.wachtl.scan.speed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Prüft die Schätzung der Sprachqualität.
 *
 * Die Zahlen folgen dem vereinfachten E-Modell (ITU-T G.107). Entscheidend ist nicht die
 * zweite Nachkommastelle, sondern dass die Einstufung stimmt: Ein gutes Netz darf nicht als
 * schlecht erscheinen und ein schlechtes nicht als gut.
 */
class MosTest {

    private fun latency(median: Int, jitter: Int = 0, lossPercent: Int = 0): Latency {
        // Messwerte so bauen, dass Mittelwert und Schwankung den gewünschten Wert ergeben
        val samples = listOf(median - jitter, median + jitter, median)
        val attempts = if (lossPercent == 0) samples.size else 100
        val lost = attempts * lossPercent / 100
        return Latency(samples, lost, attempts)
    }

    @Test
    fun gutesNetzIstSehrGut() {
        val mos = Mos.of(latency(median = 8, jitter = 1))
        assertTrue("MOS zu niedrig: $mos", mos!! >= 4.3)
        assertEquals("sehr gut", Mos.label(mos))
    }

    @Test
    fun hoheLaufzeitDruecktDenWert() {
        val gut = Mos.of(latency(median = 10))!!
        val lahm = Mos.of(latency(median = 400))!!
        assertTrue("Laufzeit wirkt nicht: $gut vs $lahm", lahm < gut)
    }

    @Test
    fun verlustDruecktDenWertDeutlich() {
        val ohne = Mos.of(latency(median = 20))!!
        val mit = Mos.of(latency(median = 20, lossPercent = 5))!!
        assertTrue("Verlust wirkt nicht: $ohne vs $mit", mit < ohne - 0.3)
    }

    @Test
    fun starkeSchwankungDruecktDenWert() {
        val ruhig = Mos.of(latency(median = 30, jitter = 0))!!
        val unruhig = Mos.of(latency(median = 30, jitter = 60))!!
        assertTrue("Schwankung wirkt nicht: $ruhig vs $unruhig", unruhig < ruhig)
    }

    @Test
    fun bleibtImGueltigenBereich() {
        listOf(0, 1, 50, 200, 1000, 5000).forEach { rtt ->
            listOf(0, 10, 50).forEach { loss ->
                val mos = Mos.of(latency(median = rtt, lossPercent = loss))!!
                assertTrue("MOS außerhalb 1..4,5: $mos", mos in 1.0..4.5)
            }
        }
    }

    @Test
    fun ohneMesswertKeineSchaetzung() {
        assertNull(Mos.of(Latency(emptyList(), 5, 5)))
    }

    @Test
    fun verlustQuoteRechnetRichtig() {
        assertEquals(20, Latency(listOf(1, 2, 3, 4), 1, 5).lossPercent)
        assertEquals(0, Latency(emptyList(), 0, 0).lossPercent)
    }

    @Test
    fun schwankungIstDerMittlereAbstand() {
        // 10, 20, 15 → Abstände 10 und 5 → 7,5 → gerundet 8
        assertEquals(8, Latency(listOf(10, 20, 15), 0, 3).jitter)
        assertNull(Latency(listOf(10), 0, 1).jitter)
    }
}
