package de.wachtl.scan.report

import android.content.Context
import android.graphics.pdf.PdfDocument
import android.net.Uri
import de.wachtl.scan.model.Device
import de.wachtl.scan.model.Finding
import de.wachtl.scan.model.ScanState
import de.wachtl.scan.model.Severity
import de.wachtl.scan.model.TopologyState
import de.wachtl.scan.speed.Mos
import de.wachtl.scan.speed.SpeedResult
import de.wachtl.scan.wifi.Advice
import de.wachtl.scan.wifi.Ap
import de.wachtl.scan.wifi.WifiInfoSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Alles, was in den Bericht kommt. */
data class ReportData(
    val site: String,
    val note: String,
    val scan: ScanState,
    val findings: List<Finding>,
    val topology: TopologyState,
    val wifiInfo: WifiInfoSnapshot?,
    val aps: List<Ap>,
    val advice: List<Advice>,
    val speed: List<SpeedResult>,
    val planPoints: Int,
)

/**
 * Schreibt den Bericht als PDF.
 *
 * Erzeugt wird er auf dem Gerät, ohne Fremdpaket und ohne dass Daten das Handy verlassen.
 * Gespeichert wird über die Dateiauswahl des Systems, deshalb braucht die App keine
 * Speicherberechtigung.
 */
object PdfReport {

    private val STAMP = SimpleDateFormat("dd.MM.yyyy, HH:mm 'Uhr'", Locale.GERMANY)
    private val TIME = SimpleDateFormat("HH:mm", Locale.GERMANY)

    fun suggestedName(site: String): String {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.GERMANY).format(Date())
        val clean = site.ifBlank { "Netzaufnahme" }
            .replace(Regex("[^\\p{L}\\p{N} _-]"), "")
            .trim().replace(" ", "-")
        return "$day-$clean-Wachtl-Scan.pdf"
    }

    suspend fun write(context: Context, uri: Uri, data: ReportData): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val document = PdfDocument()
                val page = Page(document)
                compose(page, data)
                page.finish()
                context.contentResolver.openOutputStream(uri)?.use { document.writeTo(it) }
                    ?: error("Die Datei ließ sich nicht zum Schreiben öffnen.")
                document.close()
            }
        }

    private fun compose(page: Page, data: ReportData) {
        val done = data.scan as? ScanState.Done
        val devices = done?.devices.orEmpty()

        page.cover(
            data.site.ifBlank { "Netzaufnahme" },
            listOfNotNull(
                "Aufgenommen am ${STAMP.format(Date())}",
                done?.let { "Netz ${it.subnet} · ${it.devices.size} Geräte · Scan ${it.seconds} s" },
                data.wifiInfo?.let { "WLAN ${it.ssid} · ${it.band} · Kanal ${it.channel}" },
                data.note.takeIf { it.isNotBlank() },
            ),
        )

        summary(page, data, devices)
        findings(page, data.findings)
        devices(page, devices)
        topology(page, data)
        wifi(page, data)
        speed(page, data.speed)
        closing(page, data)
    }

    private fun summary(page: Page, data: ReportData, devices: List<Device>) {
        page.heading("Auf einen Blick")
        page.row("Geräte im Netz", devices.size.toString())
        page.row("davon Netzgeräte", devices.count { it.isInfrastructure }.toString())
        val critical = data.findings.count { it.severity == Severity.High }
        page.row(
            "Befunde",
            "${data.findings.size} (davon $critical kritisch)",
            if (critical > 0) Page.BAD else Page.INK,
        )
        page.row("Funknetze in Reichweite", data.aps.map { it.ssid }.distinct().size.toString())
        page.row("WLAN-Empfehlungen", data.advice.size.toString())
        if (data.topology.switches.isNotEmpty()) {
            val ports = data.topology.switches.sumOf { it.activePorts.size }
            page.row("Gelesene Switches", "${data.topology.switches.size} mit $ports aktiven Ports")
        }
        data.speed.firstOrNull()?.download?.let {
            page.row("Zuletzt gemessen", "%.1f MBit/s Download".format(it.mbitPerSecond))
        }
        if (data.planPoints > 0) {
            page.row("Messpunkte auf dem Grundriss", data.planPoints.toString())
        }
    }

    private fun findings(page: Page, findings: List<Finding>) {
        page.heading("Befunde")
        if (findings.isEmpty()) {
            page.text(
                "Keine auffälligen Dienste gefunden. Geprüft wurden die offenen Ports der " +
                    "gefundenen Geräte und die SNMP-Standard-Communities.",
                muted = true,
            )
            return
        }
        val order = listOf(Severity.High, Severity.Medium, Severity.Low)
        order.forEach { severity ->
            findings.filter { it.severity == severity }.forEach { finding ->
                val (fg, bg, label) = when (severity) {
                    Severity.High -> Triple(Page.BAD, Page.BAD_BG, "Hoch")
                    Severity.Medium -> Triple(Page.WARN, Page.WARN_BG, "Mittel")
                    Severity.Low -> Triple(Page.MUTED, Page.SOFT, "Niedrig")
                }
                page.box(label, finding.title, finding.text, fg, bg)
            }
        }
    }

    private fun devices(page: Page, devices: List<Device>) {
        if (devices.isEmpty()) return
        page.heading("Geräte")
        devices.forEach { device ->
            page.space(26f)
            page.row(
                "${device.ip}  ${device.displayName}",
                device.kind.label,
                if (device.isInfrastructure) Page.OK else Page.INK,
            )
            val services = device.ports.joinToString(", ") { "${it.port} ${it.service}" }
            val detail = buildList {
                device.vendor?.let { add(it) }
                add("erkannt über ${device.kindSource.label}")
                device.snmp?.let { add("SNMP auf \"${it.community}\"") }
                if (services.isNotBlank()) add(services)
            }.joinToString(" · ")
            page.text(detail, muted = true, indent = 10f)
        }
    }

    private fun topology(page: Page, data: ReportData) {
        if (data.topology.switches.isEmpty()) return
        page.heading("Ports und VLANs")
        page.text(
            "Gelesen über SNMP: Schnittstellen, Bridge-Adresstabelle, VLANs und LLDP. " +
                "Was ein Gerät nicht herausgibt, steht als Lücke darunter.",
            muted = true,
        )
        data.topology.switches.forEach { sw ->
            page.gap(6f)
            page.row(
                "${sw.name} · ${sw.ip}",
                "${sw.activePorts.size} von ${sw.ports.size} Ports belegt",
                Page.OK,
            )
            if (sw.vlans.isNotEmpty()) {
                page.text(
                    "VLANs: " + sw.usedVlans.joinToString(", ") { vlan ->
                        sw.vlans[vlan]?.takeIf { it.isNotBlank() }?.let { "$vlan ($it)" }
                            ?: vlan.toString()
                    },
                    muted = true, indent = 10f,
                )
            }
            sw.activePorts.forEach { port ->
                val attached = port.neighbours.firstOrNull()?.let { "LLDP: ${it.label}" }
                    ?: port.macs.mapNotNull { data.topology.macToIp[it] }
                        .take(3).joinToString(", ").takeIf { it.isNotBlank() }
                    ?: "${port.macs.size} gelernte Adressen"
                val vlanText = buildList {
                    port.pvid?.let { add("VLAN $it") }
                    if (port.taggedVlans.isNotEmpty()) {
                        add("getaggt " + port.taggedVlans.joinToString("/"))
                    }
                }.joinToString(", ")
                val speed = port.speedMbit?.let {
                    if (it >= 1000) "${it / 1000} GBit/s" else "$it MBit/s"
                }
                page.bullet(
                    listOfNotNull(
                        port.label,
                        speed,
                        vlanText.takeIf { it.isNotBlank() },
                        if (port.isUplink) "Uplink" else null,
                        attached,
                    ).joinToString(" · "),
                    indent = 10f,
                )
            }
            sw.gaps.forEach { page.text("Lücke: $it", muted = true, indent = 20f) }
        }
    }

    private fun wifi(page: Page, data: ReportData) {
        if (data.aps.isEmpty() && data.advice.isEmpty()) return
        page.heading("WLAN")
        data.wifiInfo?.let { info ->
            page.row("Verbunden mit", "${info.ssid} · ${info.band} · Kanal ${info.channel}")
            page.row("Empfangsstärke am Messpunkt", "${info.rssi} dBm")
            page.row("Verbindungsrate", "${info.linkMbps} MBit/s")
        }
        if (data.aps.isNotEmpty()) {
            page.gap(4f)
            page.text("Funknetze in Reichweite, stärkster Access Point je Netz:", muted = true)
            data.aps.groupBy { it.ssid.ifBlank { "verstecktes Netz" } }
                .mapValues { (_, list) -> list.maxBy { it.rssi } }
                .entries.sortedByDescending { it.value.rssi }
                .take(20)
                .forEach { (ssid, ap) ->
                    page.bullet(
                        "$ssid · ${ap.rssi} dBm · ${ap.band.label} Kanal ${ap.channel} · " +
                            "${ap.widthMhz} MHz · ${ap.security.label}",
                    )
                }
        }
        if (data.advice.isNotEmpty()) {
            page.gap(6f)
            page.text("Empfehlungen aus den Messwerten:", muted = true)
            data.advice.forEach { advice ->
                val (fg, bg, label) = when (advice.severity) {
                    Severity.High -> Triple(Page.BAD, Page.BAD_BG, "Wichtig")
                    Severity.Medium -> Triple(Page.WARN, Page.WARN_BG, "Mittel")
                    Severity.Low -> Triple(Page.MUTED, Page.SOFT, "Hinweis")
                }
                page.box(
                    label, advice.title,
                    buildList {
                        add(advice.evidence)
                        add("Zu tun: " + advice.action)
                        advice.unifi?.let { add("UniFi: $it") }
                        advice.huawei?.let { add("Huawei: $it") }
                    }.joinToString("\n"),
                    fg, bg,
                )
            }
        }
    }

    private fun speed(page: Page, results: List<SpeedResult>) {
        if (results.isEmpty()) return
        page.heading("Geschwindigkeit")
        results.forEach { result ->
            page.gap(4f)
            page.row(result.targetLabel, TIME.format(Date(result.at)), Page.MUTED)
            result.latency?.let { latency ->
                page.bullet(
                    "Antwortzeit ${latency.median ?: "–"} ms " +
                        "(bester ${latency.best ?: "–"}, schlechtester ${latency.worst ?: "–"}), " +
                        "Schwankung ${latency.jitter ?: "–"} ms, " +
                        "Verlust ${latency.lossPercent} %",
                )
            }
            result.mos?.let {
                page.bullet("Sprachqualität geschätzt %.1f von 4,5 – %s".format(it, Mos.label(it)))
            }
            result.dnsMillis?.let { page.bullet("Namensauflösung $it ms") }
            result.download?.let {
                page.bullet(
                    if (it.error != null) "Download: ${it.error}"
                    else "Download %.1f MBit/s (%.1f MB in %.1f s)".format(
                        it.mbitPerSecond, it.bytes / 1_000_000.0, it.millis / 1000.0,
                    )
                )
            }
            result.upload?.let {
                page.bullet(
                    if (it.error != null) "Upload: ${it.error}"
                    else "Upload %.1f MBit/s (%.1f MB in %.1f s)".format(
                        it.mbitPerSecond, it.bytes / 1_000_000.0, it.millis / 1000.0,
                    )
                )
            }
        }
        page.gap(4f)
        page.text(
            "Die Antwortzeit ist die Dauer eines TCP-Verbindungsaufbaus, nicht ein ICMP-Ping: " +
                "Android lässt eine App keine ICMP-Pakete senden. Die Sprachqualität ist eine " +
                "Schätzung nach dem vereinfachten E-Modell (ITU-T G.107) aus Laufzeit, " +
                "Schwankung und Verlust, kein gemessener Anruf.",
            muted = true,
        )
    }

    private fun closing(page: Page, data: ReportData) {
        page.heading("Zum Zustandekommen")
        page.text(
            "Alle Angaben stammen aus Messungen dieses Handys im Netz vor Ort. Der Netz-Scan " +
                "baut normale TCP-Verbindungen auf; es wurden keine Anmeldeversuche " +
                "unternommen und nichts verändert. SNMP wurde nur lesend abgefragt.",
        )
        page.text(
            "Was das Handy nicht kann, steht nicht im Bericht: Die MAC-Adressen der Geräte " +
                "liest Android seit Version 10 nicht mehr heraus, deshalb stammt die " +
                "Zuordnung von Adresse zu Gerät aus der ARP-Tabelle des Gateways. Ein " +
                "einzelner Messpunkt im WLAN ist keine Ausleuchtung.",
            muted = true,
        )
        page.gap(6f)
        page.box(
            "Hinweis", "Autorisierter Test",
            "Diese Aufnahme wurde im Auftrag und mit Zustimmung des Betreibers erstellt. " +
                "Sie enthält Angaben zur Sicherheit des Netzes und gehört nicht in fremde Hände.",
            Page.WARN, Page.WARN_BG,
        )
    }
}
