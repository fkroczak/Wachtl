package de.wachtl.scan.plan

import de.wachtl.scan.wifi.Ap

/** Ein Messwert an einem Punkt: ein Access Point, wie er dort zu hören war. */
data class Sample(val bssid: String, val ssid: String, val rssi: Int, val freqMhz: Int)

/**
 * Ein Messpunkt auf dem Grundriss.
 * [x] und [y] sind Bildpunkte im entzerrten Grundriss, nicht Bildschirmpunkte.
 */
data class SurveyPoint(
    val x: Float,
    val y: Float,
    val samples: List<Sample>,
) {
    /** Wie viele Access Points dieser SSID hier lauter als [dbm] sind. */
    fun overlap(ssid: String, dbm: Int): Int =
        samples.count { it.ssid == ssid && it.rssi >= dbm }

    /** Stärkster Messwert dieser SSID, oder null, wenn sie hier nicht zu hören war. */
    fun best(ssid: String): Int? =
        samples.filter { it.ssid == ssid }.maxOfOrNull { it.rssi }
}

/**
 * Ein Grundriss mit seinen Messpunkten.
 *
 * @param metersPerPixel aus der Maßstabsstrecke; null, solange kein Maßstab gesetzt ist
 */
data class Plan(
    val id: String,
    val name: String,
    val imageFile: String,
    val metersPerPixel: Float?,
    val points: List<SurveyPoint> = emptyList(),
) {
    /** SSIDs, die auf diesem Grundriss vorkommen, die häufigste zuerst. */
    fun ssids(): List<String> =
        points.flatMap { p -> p.samples.map { it.ssid } }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
}

fun List<Ap>.toSamples(): List<Sample> =
    map { Sample(bssid = it.bssid, ssid = it.ssid, rssi = it.rssi, freqMhz = it.freqMhz) }
