package de.wachtl.scan.wifi

/** Ein empfangener Access Point (ein BSSID), so wie ihn der WLAN-Scan liefert. */
data class Ap(
    val ssid: String,
    val bssid: String,
    val freqMhz: Int,
    val rssi: Int,
    val widthMhz: Int,
    val capabilities: String,
) {
    val band: Band get() = when {
        freqMhz >= 5925 -> Band.G6
        freqMhz >= 4900 -> Band.G5
        else -> Band.G24
    }

    val channel: Int get() = when {
        freqMhz == 2484 -> 14
        freqMhz in 2412..2472 -> (freqMhz - 2407) / 5
        freqMhz >= 5955 -> (freqMhz - 5950) / 5
        freqMhz in 5160..5885 -> (freqMhz - 5000) / 5
        else -> 0
    }

    /** Kanäle 52–144 sind DFS: der AP muss bei Radar sofort wechseln. */
    val isDfs: Boolean get() = band == Band.G5 && channel in 52..144

    /** 802.11r kündigt sich in den Fähigkeiten als FT an. */
    val hasFastRoaming: Boolean get() = capabilities.contains("FT/")

    val security: Security get() = when {
        capabilities.contains("WPA3") || capabilities.contains("SAE") -> Security.Wpa3
        capabilities.contains("RSN") || capabilities.contains("WPA2") -> Security.Wpa2
        capabilities.contains("WPA") -> Security.Wpa1
        capabilities.contains("WEP") -> Security.Wep
        else -> Security.Open
    }

    /** Das Funkmodul: bei mehreren SSIDs eines APs sind die ersten fünf Byte der BSSID gleich. */
    val radioId: String get() = bssid.lowercase().substringBeforeLast(":")

    /**
     * Das physische Gerät hinter mehreren BSSIDs, geschätzt aus der Struktur der Adresse.
     *
     * Ein Access Point sendet je Band und je SSID eine eigene BSSID. Hersteller leiten diese
     * aus der Grundadresse ab: Sie setzen im ersten Byte das Bit für "lokal vergeben" und
     * zählen im letzten Byte hoch. Darum taugen weder das erste noch das letzte Byte zur
     * Unterscheidung der Geräte – die mittleren vier schon. UniFi gruppiert genauso: die
     * 2,4- und die 5-GHz-BSSID eines APs teilen sich diese vier Byte.
     *
     * Das ist eine Schätzung aus dem, was in der Luft liegt, nicht die Wahrheit aus dem
     * Controller. In seltenen Fällen kann sie zwei Geräte zusammenfassen oder eines trennen.
     */
    val deviceId: String get() {
        val bytes = bssid.lowercase().split(":")
        return if (bytes.size == 6) bytes.subList(1, 5).joinToString(":") else bssid.lowercase()
    }

    val isHidden: Boolean get() = ssid.isBlank()
}

enum class Band(val label: String) { G24("2,4 GHz"), G5("5 GHz"), G6("6 GHz") }

enum class Security(val label: String) {
    Open("offen"), Wep("WEP"), Wpa1("WPA"), Wpa2("WPA2"), Wpa3("WPA3")
}

/**
 * Deutung der Empfangsstärke. Die Grenzen folgen der üblichen Funkplanung:
 * Zellrand für Sprache bei -67 dBm, für reine Daten bei -72 dBm.
 */
enum class SignalLevel(val label: String, val hint: String) {
    TooStrong("sehr stark", "näher als nötig – Sendeleistung prüfen"),
    Excellent("sehr gut", "volle Datenrate"),
    Good("gut", "trägt auch Sprache"),
    Usable("brauchbar", "Daten ja, Sprache wird knapp"),
    Weak("schwach", "Abdeckung reicht nicht sicher"),
    Unusable("sehr schwach", "praktisch unbrauchbar");

    companion object {
        fun of(rssi: Int): SignalLevel = when {
            rssi >= -40 -> TooStrong
            rssi >= -60 -> Excellent
            rssi >= -67 -> Good
            rssi >= -75 -> Usable
            rssi >= -85 -> Weak
            else -> Unusable
        }
    }
}

/**
 * Ein physischer Access Point: ein Gerät, das auf einem oder mehreren Bändern sendet.
 *
 * Die zwei Funkmodule eines APs (2,4 und 5 GHz) sind ein Gerät, nicht zwei. Fürs Umbuchen
 * und für die Überlappung zählt das Gerät, nicht die Zahl seiner BSSIDs.
 */
data class AccessPoint(val deviceId: String, val radios: List<Ap>) {
    val strongest: Ap get() = radios.maxBy { it.rssi }
    val bands: List<Band> get() = radios.map { it.band }.distinct().sortedBy { it.ordinal }

    /** Das Funkmodul dieses Geräts auf einem Band, oder null. */
    fun on(band: Band): Ap? = radios.filter { it.band == band }.maxByOrNull { it.rssi }

    /** Kurzkennung fürs Auge: die vier mittleren Byte der Adresse. */
    val label: String get() = deviceId
}

/** Alle BSSIDs einer SSID – aus Beratersicht "ein WLAN mit N Access Points". */
data class Network(val ssid: String, val aps: List<Ap>) {
    val strongest: Ap get() = aps.maxBy { it.rssi }
    val bands: List<Band> get() = aps.map { it.band }.distinct().sortedBy { it.ordinal }
    val radios: Int get() = aps.map { it.radioId }.distinct().size

    /** Die physischen Access Points dieser SSID, stärkster zuerst. */
    val accessPoints: List<AccessPoint> get() = aps.groupBy { it.deviceId }
        .map { (id, list) -> AccessPoint(id, list.sortedByDescending { it.rssi }) }
        .sortedByDescending { it.strongest.rssi }

    /** APs, die hier gleichzeitig gut zu hören sind – das Maß für die Überlappung. */
    fun apsAbove(dbm: Int): List<Ap> = aps.filter { it.rssi >= dbm }

    /**
     * Physische Access Points, die auf [band] hier über [dbm] zu hören sind.
     *
     * Überlappung ist eine Frage je Band: 2,4 und 5 GHz stören sich nicht gegenseitig.
     * Darum erst auf ein Band einschränken, dann die Geräte zählen – nicht die BSSIDs.
     */
    fun devicesAbove(band: Band, dbm: Int): List<AccessPoint> = aps
        .filter { it.band == band && it.rssi >= dbm }
        .groupBy { it.deviceId }
        .map { (id, list) -> AccessPoint(id, list.sortedByDescending { it.rssi }) }
        .sortedByDescending { it.strongest.rssi }
}
