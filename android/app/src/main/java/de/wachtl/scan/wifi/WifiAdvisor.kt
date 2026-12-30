package de.wachtl.scan.wifi

import de.wachtl.scan.model.Severity
import kotlin.math.abs

/**
 * Leitet aus einem WLAN-Scan Empfehlungen ab.
 *
 * Jede Regel beschreibt, was an *diesem* Messpunkt zu sehen ist. Ein einzelner Punkt sagt
 * nichts über die Abdeckung – dafür an mehreren Stellen messen (siehe [coverageNote]).
 */
object WifiAdvisor {

    /** Ab hier gilt ein AP an diesem Punkt als "deutlich zu hören". */
    const val OVERLAP_DBM = -70

    /** Zellrand, den man für Sprache anpeilt. */
    const val CELL_EDGE_DBM = -67

    /** Unter diesem Abstand zweier APs springt der Client hin und her. */
    const val PINGPONG_MARGIN_DB = 6

    /** Übliche Mindest-Empfangsstärke, unter der ein Client abgewiesen wird. */
    const val MIN_RSSI_DBM = -75

    fun networks(aps: List<Ap>): List<Network> =
        aps.filter { !it.isHidden }
            .groupBy { it.ssid }
            .map { (ssid, list) -> Network(ssid, list.sortedByDescending { it.rssi }) }
            .sortedByDescending { it.strongest.rssi }

    fun coverageNote(): String =
        "Gemessen an einem Punkt. Für eine Aussage über die Abdeckung an mehreren Stellen messen."

    /**
     * @param aps alle empfangenen Access Points
     * @param ownSsid SSID, mit der das Handy verbunden ist (null = nicht verbunden)
     * @param ownRssi eigene Empfangsstärke in dBm
     */
    fun advise(aps: List<Ap>, ownSsid: String?, ownRssi: Int?): List<Advice> {
        if (aps.isEmpty()) return emptyList()
        val nets = networks(aps)
        val own = nets.firstOrNull { it.ssid == ownSsid }
        return buildList {
            own?.let { addAll(ownNetworkAdvice(it, ownRssi, aps)) }
            addAll(bandAdvice(aps, own))
            addAll(securityAdvice(nets))
            addAll(neighbourAdvice(aps, own))
        }.distinctBy { it.id }.sortedBy { it.severity.ordinal }
    }

    // ---------------------------------------------------------------- eigenes Netz
    private fun ownNetworkAdvice(own: Network, ownRssi: Int?, all: List<Ap>): List<Advice> = buildList {
        // Überlappung und Umbuchen sind eine Frage je Band: 2,4 und 5 GHz stören sich nicht
        // gegenseitig, und die zwei Funkmodule eines APs sind ein Gerät, nicht zwei. Darum je
        // Band die physischen Access Points zählen, nicht die BSSIDs.
        for (band in own.bands) {
            val loud = own.devicesAbove(band, OVERLAP_DBM)
            val b = band.label
            fun at(ap: AccessPoint): String {
                val radio = ap.on(band) ?: ap.strongest
                return "${short(ap.strongest.bssid)} Kanal ${radio.channel} ${radio.rssi} dBm"
            }

            if (loud.size >= 3) {
                add(Advice(
                    id = "overlap-$band",
                    title = "Zu viele Zellen auf $b",
                    evidence = "${loud.size} eigene Access Points sind hier auf $b über $OVERLAP_DBM dBm " +
                        "zu hören: " + loud.take(4).joinToString(", ") { at(it) } + ".",
                    action = "Sendeleistung senken, bis am Zellrand etwa $CELL_EDGE_DBM dBm ankommen. " +
                        "Auf 2,4 GHz stärker senken als auf 5 GHz, weil 2,4 GHz weiter trägt – sonst " +
                        "hängen Clients auf dem langsameren Band fest. Oder einen AP weiter weg rücken.",
                    severity = Severity.High,
                    unifi = "Devices → AP → Settings → Radios → $b → Transmit Power von Auto auf Medium " +
                        "oder Low, bei Bedarf Custom in dBm.",
                    huawei = "Radio-Profil (${if (band == Band.G24) "2G" else "5G"}): Sendeleistung fest " +
                        "setzen statt Automatik; läuft Radio Calibration, die Ober- und Untergrenze eingrenzen.",
                ))
            } else if (loud.size == 2 && loud.all { (it.on(band)?.rssi ?: -100) >= -65 }) {
                add(Advice(
                    id = "overlap-mild-$band",
                    title = "Zwei Access Points gleich laut auf $b",
                    evidence = loud.joinToString(" und ") { at(it) } + ".",
                    action = "An einer Zellgrenze ist das normal. Liegt dieser Punkt mitten in einem Raum, " +
                        "die Leistung des hier nicht benötigten APs auf $b senken.",
                    severity = Severity.Low,
                    unifi = "Devices → AP → Settings → Radios → $b → Transmit Power.",
                    huawei = "Radio-Profil: Sendeleistung des betroffenen APs reduzieren.",
                ))
            }

            if (loud.size >= 2) {
                val gap = (loud[0].on(band)?.rssi ?: 0) - (loud[1].on(band)?.rssi ?: 0)
                if (gap < PINGPONG_MARGIN_DB) {
                    add(Advice(
                        id = "pingpong-$band",
                        title = "Umbuchen auf $b wahrscheinlich",
                        evidence = "Die zwei stärksten eigenen APs auf $b trennen nur $gap dB " +
                            "(${at(loud[0])} gegenüber ${at(loud[1])}).",
                        action = "Mindest-Empfangsstärke von etwa $MIN_RSSI_DBM dBm setzen, damit Clients " +
                            "nicht an einer zu schwachen Zelle kleben, und die Sendeleistung senken, bis " +
                            "zwischen benachbarten Zellen wieder mehr als $PINGPONG_MARGIN_DB dB liegen.",
                        severity = Severity.Medium,
                        unifi = "Settings → WiFi → Netz → Advanced → Minimum RSSI aktivieren und auf " +
                            "etwa $MIN_RSSI_DBM dBm setzen; zusätzlich Transmit Power senken.",
                        huawei = "Smart Roam einschalten und die Roaming-Schwelle auf etwa $MIN_RSSI_DBM dBm " +
                            "setzen (Sticky-Client-Vermeidung), dazu die Sendeleistung reduzieren.",
                    ))

                    if (loud.any { it.on(band)?.hasFastRoaming == true }) {
                        add(Advice(
                            id = "ft-$band",
                            title = "Fast Roaming bei überlappenden Zellen auf $b",
                            evidence = "Das Netz kündigt 802.11r an (FT in den Fähigkeiten) und die Zellen " +
                                "überlappen hier auf $b stark.",
                            action = "802.11r beschleunigt den Wechsel, verhindert ihn aber nicht. Zuerst die " +
                                "Zellgrößen korrigieren. Verlieren ältere Geräte beim Wechsel die Verbindung, " +
                                "802.11r testweise abschalten und 802.11k/v aktiv lassen.",
                            severity = Severity.Medium,
                            unifi = "Settings → WiFi → Netz → Advanced: Fast Roaming (802.11r) aus, " +
                                "BSS Transition (802.11v) an.",
                            huawei = "802.11r im WLAN-Profil abschalten, 802.11k und 802.11v aktiv lassen.",
                        ))
                    }
                }
            }
        }

        ownRssi?.let { rssi ->
            when (SignalLevel.of(rssi)) {
                SignalLevel.TooStrong -> add(Advice(
                    id = "too-strong",
                    title = "Signal sehr stark",
                    evidence = "$rssi dBm am Messpunkt.",
                    action = "Direkt unter dem AP ist das normal. Gilt das im ganzen Raum, ist die " +
                        "Sendeleistung zu hoch und die Zelle unnötig groß.",
                    severity = Severity.Low,
                    unifi = "Devices → AP → Settings → Radios → Transmit Power.",
                    huawei = "Radio-Profil: Sendeleistung begrenzen.",
                ))
                SignalLevel.Weak, SignalLevel.Unusable -> add(Advice(
                    id = "coverage",
                    title = "Abdeckung zu schwach",
                    evidence = "$rssi dBm am Messpunkt (${SignalLevel.of(rssi).label}).",
                    action = "Für Sprache sollten am Zellrand etwa $CELL_EDGE_DBM dBm ankommen. AP näher " +
                        "setzen oder einen zusätzlichen AP vorsehen. Nicht einfach die Sendeleistung " +
                        "hochdrehen: der Client hört den AP dann zwar, der AP den Client aber nicht.",
                    severity = Severity.High,
                    unifi = "Zusätzlichen AP einplanen; vorher in der UniFi-Oberfläche die " +
                        "Client-Empfangsstärke an mehreren Stellen gegenprüfen.",
                    huawei = "Zusätzlichen AP einplanen; Radio Calibration danach einmal neu laufen lassen.",
                ))
                SignalLevel.Usable -> add(Advice(
                    id = "coverage-voice",
                    title = "Reicht für Daten, knapp für Sprache",
                    evidence = "$rssi dBm am Messpunkt.",
                    action = "Wird hier telefoniert, Abdeckung verbessern, bis $CELL_EDGE_DBM dBm anliegen.",
                    severity = Severity.Medium,
                    unifi = "AP-Standort oder zusätzlichen AP prüfen.",
                    huawei = "AP-Standort oder zusätzlichen AP prüfen.",
                ))
                else -> Unit
            }
        }

        if (own.bands == listOf(Band.G24)) {
            add(Advice(
                id = "no-5ghz",
                title = "Nur 2,4 GHz",
                evidence = "\"${own.ssid}\" sendet hier ausschließlich auf 2,4 GHz.",
                action = "5 GHz mit derselben SSID aktivieren und Band Steering einschalten. " +
                    "2,4 GHz bleibt für Altgeräte und IoT.",
                severity = Severity.Medium,
                unifi = "Settings → WiFi → Netz: beide Bänder aktivieren, Band Steering einschalten.",
                huawei = "SSID auf dem 5-GHz-Radio aktivieren und Band Steering im WLAN-Profil einschalten.",
            ))
        }

        val perRadio = all.filter { !it.isHidden }.groupBy { it.radioId }
        perRadio.filterValues { it.map { ap -> ap.ssid }.distinct().size >= 4 }
            .maxByOrNull { it.value.map { ap -> ap.ssid }.distinct().size }
            ?.let { (_, list) ->
                add(Advice(
                    id = "ssid-overload",
                    title = "Zu viele SSIDs je Funkmodul",
                    evidence = "${list.map { it.ssid }.distinct().size} SSIDs auf dem Funkmodul " +
                        "${short(list.first().bssid)}.",
                    action = "Jede SSID sendet eigene Beacons und kostet Sendezeit. Auf zwei bis drei " +
                        "SSIDs reduzieren und die übrigen Netze über VLANs trennen.",
                    severity = Severity.Medium,
                    unifi = "Settings → WiFi: nicht benötigte Netze deaktivieren oder je AP-Gruppe " +
                        "einschränken; Trennung über Networks/VLAN statt über eigene SSIDs.",
                    huawei = "Nicht benötigte SSIDs aus dem VAP-Profil nehmen; Trennung über VLAN " +
                        "statt über weitere SSIDs.",
                ))
            }

        own.aps.filter { it.isDfs && it.rssi >= OVERLAP_DBM }.take(1).forEach { ap ->
            add(Advice(
                id = "dfs",
                title = "AP auf DFS-Kanal ${ap.channel}",
                evidence = "${short(ap.bssid)} sendet auf Kanal ${ap.channel} (${ap.rssi} dBm).",
                action = "DFS ist erlaubt und schafft Platz. Bei kurzen, unerklärlichen Aussetzern " +
                    "zuerst auf einen Kanal ohne DFS wechseln (36–48 oder 149–165), um Radar auszuschließen.",
                severity = Severity.Low,
                unifi = "Devices → AP → Settings → Radios → Channel fest auf 36–48 oder 149–165.",
                huawei = "Im Radio-Profil den Kanal fest setzen oder DFS-Kanäle aus der Kanalliste nehmen.",
            ))
        }
    }

    // ---------------------------------------------------------------- Bänder und Kanäle
    private fun bandAdvice(all: List<Ap>, own: Network?): List<Advice> = buildList {
        val g24 = all.filter { it.band == Band.G24 && it.rssi >= -85 }

        own?.aps?.firstOrNull { it.band == Band.G24 && it.widthMhz >= 40 }?.let { ap ->
            add(Advice(
                id = "width24",
                title = "40 MHz auf 2,4 GHz",
                evidence = "${short(ap.bssid)} funkt mit ${ap.widthMhz} MHz auf Kanal ${ap.channel}.",
                action = "Auf 20 MHz stellen. Auf 2,4 GHz gibt es nur drei überschneidungsfreie Kanäle; " +
                    "40 MHz belegt davon zwei und stört die Nachbarn.",
                severity = Severity.High,
                unifi = "Devices → AP → Settings → Radios → 2,4 GHz Channel Width auf 20 MHz.",
                huawei = "2G-Radio-Profil: Kanalbandbreite auf 20 MHz.",
            ))
        }

        val ownG24 = own?.aps?.filter { it.band == Band.G24 }.orEmpty()
        ownG24.filter { it.channel !in listOf(1, 6, 11) && it.channel != 0 }.let { offGrid ->
            if (offGrid.isNotEmpty()) {
                add(Advice(
                    id = "offgrid24",
                    title = "2,4 GHz außerhalb von 1, 6 und 11",
                    evidence = offGrid.joinToString(", ") { "${short(it.bssid)} auf Kanal ${it.channel}" } + ".",
                    action = "Nur Kanal 1, 6 oder 11 verwenden. Dazwischen überlappen die Kanäle teilweise, " +
                        "und teilweise Überlappung stört stärker als derselbe Kanal.",
                    severity = Severity.High,
                    unifi = "Devices → AP → Settings → Radios → 2,4 GHz Channel fest auf 1, 6 oder 11.",
                    huawei = "2G-Radio-Profil: Kanal fest auf 1, 6 oder 11 oder die Kanalliste darauf begrenzen.",
                ))
            }
        }

        if (g24.size >= 3 && ownG24.isNotEmpty()) {
            val load = listOf(1, 6, 11).associateWith { ch ->
                g24.filter { abs(it.channel - ch) <= 2 }.sumOf { weight(it.rssi) }
            }
            val best = load.minBy { it.value }
            val ownCh = ownG24.first().channel
            val ownLoad = load[ownCh]
            if (ownLoad != null && ownCh != best.key && best.value + 2 < ownLoad) {
                add(Advice(
                    id = "channel24",
                    title = "Kanal ${best.key} ist freier als Kanal $ownCh",
                    evidence = "Auf Kanal $ownCh liegen stärkere Nachbarn als auf Kanal ${best.key} " +
                        "(nach Empfangsstärke gewichtet).",
                    action = "Eigenes 2,4-GHz-Netz fest auf Kanal ${best.key} legen, statt die Wahl " +
                        "der Automatik zu überlassen.",
                    severity = Severity.Medium,
                    unifi = "Devices → AP → Settings → Radios → 2,4 GHz Channel auf ${best.key}.",
                    huawei = "2G-Radio-Profil: Kanal fest auf ${best.key} setzen.",
                ))
            }
        }
    }

    /** Ein naher Nachbar stört mehr als ein ferner: Gewicht nach Empfangsstärke. */
    private fun weight(rssi: Int): Int = when {
        rssi >= -60 -> 8
        rssi >= -70 -> 4
        rssi >= -80 -> 2
        else -> 1
    }

    // ---------------------------------------------------------------- Sicherheit
    private fun securityAdvice(nets: List<Network>): List<Advice> = buildList {
        nets.firstOrNull { it.strongest.security == Security.Open && it.strongest.rssi >= -75 }?.let { n ->
            add(Advice(
                id = "open",
                title = "Offenes WLAN \"${n.ssid}\"",
                evidence = "Ohne Verschlüsselung, ${n.strongest.rssi} dBm.",
                action = "Prüfen, ob das Netz zum Kunden gehört. Oft ist es Wi-Fi Direct eines Druckers " +
                    "oder ein vergessenes Gastnetz – beides abschalten oder verschlüsseln.",
                severity = Severity.High,
                unifi = "Gehört es zum Kunden: Settings → WiFi → Netz → Security auf WPA2/WPA3. " +
                    "Gastnetz stattdessen über das Guest-Portal absichern.",
                huawei = "Sicherheitsprofil des VAP auf WPA2 oder WPA3 umstellen; " +
                    "Gastzugang über das Portal absichern.",
            ))
        }
        nets.firstOrNull { it.strongest.security in listOf(Security.Wep, Security.Wpa1) }?.let { n ->
            add(Advice(
                id = "weak-crypto",
                title = "Veraltete Verschlüsselung bei \"${n.ssid}\"",
                evidence = "${n.strongest.security.label}, ${n.strongest.rssi} dBm.",
                action = "Auf WPA2 mit AES umstellen, besser WPA3. WEP und WPA mit TKIP sind unsicher " +
                    "und bremsen zusätzlich das ganze Funkfeld aus.",
                severity = Severity.High,
                unifi = "Settings → WiFi → Netz → Security auf WPA2 oder WPA3.",
                huawei = "Sicherheitsprofil auf WPA2-AES oder WPA3 umstellen, TKIP entfernen.",
            ))
        }
    }

    // ---------------------------------------------------------------- Nachbarn
    private fun neighbourAdvice(all: List<Ap>, own: Network?): List<Advice> {
        if (own == null) return emptyList()
        val ownBssids = own.aps.map { it.bssid }.toSet()
        val mine = own.aps.filter { it.rssi >= OVERLAP_DBM }
        val hits = mine.mapNotNull { ap ->
            val rivals = all.filter {
                it.bssid !in ownBssids && it.channel == ap.channel &&
                    it.band == ap.band && it.rssi >= -75
            }
            if (rivals.isEmpty()) null else ap to rivals
        }
        val worst = hits.maxByOrNull { it.second.size } ?: return emptyList()
        val (ap, rivals) = worst
        return listOf(Advice(
            id = "neighbours",
            title = "Fremdnetze auf Kanal ${ap.channel}",
            evidence = "${rivals.size} fremde Access Points auf demselben Kanal, stärkster " +
                "${rivals.maxOf { it.rssi }} dBm.",
            action = if (ap.band == Band.G24)
                "Auf 2,4 GHz bleibt nur 1, 6 oder 11 – den am wenigsten belegten davon wählen und " +
                    "mehr Verkehr auf 5 GHz bringen."
            else
                "Auf 5 GHz ist meist reichlich Platz: auf einen Kanal ohne starke Fremdnetze ausweichen.",
            severity = Severity.Medium,
            unifi = "Devices → AP → Settings → Radios → Channel; bei vielen Nachbarn Channel Width " +
                "auf 5 GHz von 80 auf 40 MHz reduzieren.",
            huawei = "Radio-Profil: Kanal wechseln oder Radio Calibration neu laufen lassen; " +
                "bei vielen Nachbarn Kanalbandbreite reduzieren.",
        ))
    }

    private fun short(bssid: String): String = bssid.takeLast(8)
}
