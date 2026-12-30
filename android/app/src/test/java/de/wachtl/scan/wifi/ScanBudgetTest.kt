package de.wachtl.scan.wifi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Prüft Androids Vier-in-zwei-Minuten-Grenze, wie die App sie selbst nachrechnet. */
class ScanBudgetTest {

    @Test
    fun ohneVorgeschichteSofortErlaubt() {
        assertEquals(0L, ScanBudget.waitMs(emptyList(), 10_000))
    }

    @Test
    fun unterderGrenzeErlaubt() {
        // drei Scans im Fenster – der vierte ist noch frei
        val times = listOf(1_000L, 2_000L, 3_000L)
        assertEquals(0L, ScanBudget.waitMs(times, 4_000))
    }

    @Test
    fun anDerGrenzeMussGewartetWerden() {
        // vier Scans, der älteste bei 1000; das Fenster endet bei 1000+120000
        val times = listOf(1_000L, 2_000L, 3_000L, 4_000L)
        val now = 5_000L
        assertEquals(ScanBudget.WINDOW_MS - (now - 1_000L), ScanBudget.waitMs(times, now))
        assertTrue(ScanBudget.waitMs(times, now) > 0)
    }

    @Test
    fun alteScansZaehlenNichtMehr() {
        // vier Scans, aber alle älter als das Fenster
        val times = listOf(1_000L, 2_000L, 3_000L, 4_000L)
        // now so weit in der Zukunft, dass auch der jüngste Scan aus dem Fenster fällt
        val now = 4_000L + ScanBudget.WINDOW_MS + 1
        assertEquals(0L, ScanBudget.waitMs(times, now))
        assertTrue(ScanBudget.trim(times, now).isEmpty())
    }

    @Test
    fun trimBehaeltNurDasFenster() {
        val now = 200_000L
        val times = listOf(50_000L, 150_000L, 190_000L)
        // 50_000 ist älter als 120 s und fällt raus
        assertEquals(listOf(150_000L, 190_000L), ScanBudget.trim(times, now))
    }
}
