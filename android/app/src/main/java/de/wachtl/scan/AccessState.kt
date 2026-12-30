package de.wachtl.scan

import de.wachtl.scan.easysmart.EasySmart
import de.wachtl.scan.easysmart.PortFinder
import de.wachtl.scan.model.Finding
import de.wachtl.scan.model.Severity
import de.wachtl.scan.unifi.Unifi

/** Stand der UniFi-Anmeldung. */
data class UnifiState(
    val host: String = "",
    val user: String = "",
    val reading: Boolean = false,
    val step: String? = null,
    val error: String? = null,
    val snapshot: Unifi.Snapshot? = null,
    /** Fingerabdruck des Controller-Zertifikats, beim ersten Kontakt festgehalten. */
    val pin: String? = null,
)

/** Stand eines über die Weboberfläche gelesenen Easy-Smart-Switches. */
data class EasyState(
    val reading: Boolean = false,
    val error: String? = null,
    val snapshot: EasySmart.Snapshot? = null,
)

/** Stand einer Portsuche für ein Gerät. */
data class PortFindState(
    val running: Boolean = false,
    val switchIp: String? = null,
    val result: PortFinder.Result? = null,
    val error: String? = null,
)

/** Befunde aus den Zugängen: Werkspasswörter, unverschlüsselte Verwaltung, Portfehler. */
fun accessFindings(easy: Map<String, EasyState>): List<Finding> = buildList {
    easy.values.mapNotNull { it.snapshot }.forEach { s ->
        val name = s.info?.model ?: "TP-Link Easy Smart"
        if (s.defaultPassword) {
            add(Finding(
                "Switch mit Werkspasswort (${s.ip})",
                "$name lässt sich mit admin/admin verwalten. Jeder im Netz kann VLANs umstellen, " +
                    "Ports abschalten oder den Verkehr spiegeln. Eigenes Passwort setzen.",
                Severity.High,
            ))
        }
        add(Finding(
            "Switch-Verwaltung unverschlüsselt (${s.ip})",
            "$name wird nur über HTTP verwaltet; das Passwort geht im Klartext durchs Netz. " +
                "Easy-Smart-Geräte haben weder HTTPS noch SSH oder SNMP. Wo Netze getrennt und " +
                "nachvollziehbar verwaltet werden müssen, einen Smart- oder Managed-Switch einsetzen.",
            Severity.Medium,
        ))
        s.ports.forEach { p ->
            val good = p.rxGood ?: 0L
            val bad = p.rxBad ?: 0L
            if (bad >= 10 && bad * 1000 > good) {
                add(Finding(
                    "Fehlerhafte Pakete an Port ${p.number} (${s.ip})",
                    "$bad von ${good + bad} empfangenen Paketen sind fehlerhaft. Meist Kabel, " +
                        "Stecker oder eine Duplex-Fehlanpassung: Kabel tauschen, Gegenstelle auf " +
                        "automatisch stellen.",
                    Severity.Medium,
                ))
            }
            if (p.up && !p.fullDuplex) {
                add(Finding(
                    "Port ${p.number} im Halbduplex (${s.ip})",
                    "Port ${p.number} läuft mit ${p.speedLabel}. Halbduplex kostet Durchsatz und " +
                        "erzeugt Kollisionen – meist eine fest eingestellte Gegenstelle oder ein defektes Kabel.",
                    Severity.Medium,
                ))
            } else if (p.speedMbit != null && p.speedMbit < 1000) {
                add(Finding(
                    "Port ${p.number} nur mit ${p.speedMbit} MBit/s (${s.ip})",
                    "Die Gegenstelle oder das Kabel schafft kein Gigabit. Bei Druckern und " +
                        "Telefonen normal, bei PCs, Access Points oder Uplinks Kabel prüfen " +
                        "(alle acht Adern, mindestens Cat 5e).",
                    Severity.Low,
                ))
            }
        }
    }
}
