package de.wachtl.scan.wifi

import de.wachtl.scan.model.Severity

/**
 * Eine Empfehlung. [evidence] nennt immer die gemessenen Werte, damit sie am Standort
 * nachvollziehbar ist; [unifi] und [huawei] sagen, wo die Stellschraube sitzt.
 *
 * Die Namen der Einstellungen stimmen, die Menüwege ändern sich je nach Version –
 * Einzelheiten im Handbuch unter docs/ANDROID-WLAN-EMPFEHLUNGEN.md.
 */
data class Advice(
    val id: String,
    val title: String,
    val evidence: String,
    val action: String,
    val severity: Severity,
    val unifi: String? = null,
    val huawei: String? = null,
)
