package de.wachtl.scan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.wachtl.scan.EasyState
import de.wachtl.scan.PortFindState
import de.wachtl.scan.UnifiState
import de.wachtl.scan.easysmart.EasySmart
import de.wachtl.scan.scan.SnmpAuth

/** Schmale Textaktion für Zeilen, in denen ein voller Knopf zu breit wäre. */
@Composable
fun TextAction(label: String, color: Color = W.Blue, enabled: Boolean = true, onClick: () -> Unit) {
    val (click, pressed) = pressable(enabled = enabled, onClick = onClick)
    val isPressed by pressed
    Text(
        label,
        color = if (enabled) color else W.Muted,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (isPressed && enabled) W.BgPressed else Color.Transparent)
            .then(click)
            .heightIn(min = W.Touch)
            .padding(horizontal = 10.dp)
            .wrapContentHeight(Alignment.CenterVertically),
    )
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, secret: Boolean = false,
                  keyboard: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        label = { Text(label) },
        visualTransformation = if (secret) PasswordVisualTransformation()
        else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (secret) KeyboardType.Password else keyboard, imeAction = ImeAction.Next,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Small(text: String, color: Color = W.Muted) =
    Text(text, color = color, fontSize = 12.sp, lineHeight = 17.sp)

// ---------------------------------------------------------------------- SNMPv3
/** Eingabe eines SNMPv3-Benutzers mit Sicherheitsstufe. */
@Composable
fun V3Form(submitLabel: String, busy: Boolean, initial: SnmpAuth.V3? = null, onSubmit: (SnmpAuth.V3) -> Unit) {
    var user by remember { mutableStateOf(initial?.user.orEmpty()) }
    var auth by remember { mutableStateOf(initial?.auth ?: SnmpAuth.AuthProtocol.SHA1) }
    var authPw by remember { mutableStateOf(initial?.authPassword.orEmpty()) }
    var priv by remember { mutableStateOf(initial?.priv ?: SnmpAuth.PrivProtocol.AES128) }
    var privPw by remember { mutableStateOf(initial?.privPassword.orEmpty()) }
    val authOptions = SnmpAuth.AuthProtocol.entries
    val privOptions = SnmpAuth.PrivProtocol.entries

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(user, { user = it.trim() }, "Benutzer")
        Small("Authentifizierung")
        ChipRow(authOptions.map { it.label }, authOptions.indexOf(auth)) {
            auth = authOptions[it]
            if (auth == SnmpAuth.AuthProtocol.None) priv = SnmpAuth.PrivProtocol.None
        }
        if (auth != SnmpAuth.AuthProtocol.None) Field(authPw, { authPw = it }, "Authentifizierungs-Passwort", secret = true)
        if (auth != SnmpAuth.AuthProtocol.None) {
            Small("Verschlüsselung")
            ChipRow(privOptions.map { it.label }, privOptions.indexOf(priv)) { priv = privOptions[it] }
            if (priv != SnmpAuth.PrivProtocol.None) Field(privPw, { privPw = it }, "Verschlüsselungs-Passwort", secret = true)
        }
        val candidate = SnmpAuth.V3(user, auth, authPw, if (auth == SnmpAuth.AuthProtocol.None) SnmpAuth.PrivProtocol.None else priv, privPw)
        candidate.problem()?.takeIf { user.isNotBlank() }?.let { Small(it, W.Warn) }
        PrimaryButton(if (busy) "Prüfe …" else submitLabel, enabled = !busy && candidate.problem() == null) {
            onSubmit(candidate)
        }
        Small("AES-192/256 (Cisco-Erweiterung) und SHA-224/384/512 kann die App noch nicht. " +
            "Huawei, HPE/Aruba und Cisco bieten SHA + AES-128 überall an.")
    }
}

// ---------------------------------------------------------------------- UniFi
@Composable
fun UnifiCard(state: UnifiState, defaultHost: String?, onRead: (String, String, String) -> Unit, onForgetPin: () -> Unit) {
    var host by remember(defaultHost) { mutableStateOf(state.host.ifBlank { defaultHost.orEmpty() }) }
    var user by remember { mutableStateOf(state.user) }
    var password by remember { mutableStateOf("") }
    Card {
        Text("UniFi-Controller", color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Small("UniFi gibt Ports über SNMP kaum heraus, der Controller kennt sie genau: welcher Client " +
            "an welchem Port, VLANs je Port, Access Points und ihre Uplinks. Ein lokales Konto mit " +
            "der Rolle \"Nur ansehen\" genügt; Cloud-Konten mit Zwei-Faktor gehen nicht.")
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(host, { host = it.trim() }, "Adresse (Gateway, Cloud Key oder host:8443)", keyboard = KeyboardType.Uri)
            Field(user, { user = it.trim() }, "Lokaler Benutzer")
            Field(password, { password = it }, "Passwort", secret = true)
            PrimaryButton(
                if (state.reading) (state.step ?: "liest …") else "Anmelden und lesen",
                enabled = !state.reading && host.isNotBlank() && user.isNotBlank() && password.isNotBlank(),
            ) { onRead(host, user, password) }
        }
        state.error?.let { Spacer(Modifier.height(8.dp)); Small(it, W.Bad) }
        state.snapshot?.let { s ->
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Badge(if (s.unifiOs) "UniFi OS" else "Network-Controller", W.Ok, W.OkBg)
                Text("Standort ${s.site}", color = W.Muted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(6.dp))
            Small("${s.switches.size} Switches/Gateways · ${s.switches.sumOf { it.activePorts.size }} aktive Ports · " +
                "${s.clients.size} Clients · ${s.vlans.size} Netzwerke. Ports und Clients stehen jetzt im Tab Netz.")
        }
        state.pin?.let { pin ->
            Spacer(Modifier.height(8.dp))
            Small("Zertifikat (SHA-256), für diese Sitzung festgehalten:")
            Text(pin, color = W.Ink, fontSize = 10.sp, lineHeight = 14.sp)
            TextAction("Fingerabdruck verwerfen", W.Bad, onClick = onForgetPin)
        }
    }
}

// ---------------------------------------------------------------------- Easy Smart
@Composable
fun EasySmartCard(ip: String, state: EasyState?, onRead: (String, String) -> Unit) {
    var user by remember(ip) { mutableStateOf(EasySmart.DEFAULT_USER) }
    var password by remember(ip) { mutableStateOf(EasySmart.DEFAULT_PASSWORD) }
    Card {
        Text("Weboberfläche (TP-Link Easy Smart)", color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Small("Für Switches ohne SNMP wie TL-SG105E/PE und TL-SG108E/PE: Die App meldet sich an der " +
            "Weboberfläche an und liest Ports, VLANs und Paketzähler. Vorbelegt ist das Werkspasswort.")
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(user, { user = it.trim() }, "Benutzer")
            Field(password, { password = it }, "Passwort", secret = true)
            PrimaryButton(
                if (state?.reading == true) "liest …" else "Anmelden und Ports lesen",
                enabled = state?.reading != true && user.isNotBlank() && password.isNotBlank(),
            ) { onRead(user, password) }
        }
        state?.error?.let { Spacer(Modifier.height(8.dp)); Small(it, W.Bad) }
        state?.snapshot?.let { s ->
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s.info?.model ?: "Easy Smart", color = W.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f))
                if (s.defaultPassword) Badge("Werkspasswort", W.Bad, W.BadBg)
            }
            s.info?.let { Small("Firmware ${it.firmware} · ${it.hardware} · VLAN ${s.vlanMode}") }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                listOf("Port" to 0.6f, "Link" to 1.5f, "PVID" to 0.7f, "gesendet" to 1.1f, "Fehler" to 0.8f).forEach { (h, w) ->
                    Text(h, color = W.Muted, fontSize = 11.sp, modifier = Modifier.weight(w))
                }
            }
            s.ports.forEach { p ->
                val badRx = (p.rxBad ?: 0) + (p.txBad ?: 0)
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text("${p.number}", color = W.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.6f))
                    Text(if (!p.enabled) "abgeschaltet" else p.speedLabel,
                        color = when { !p.up -> W.Muted; !p.fullDuplex || (p.speedMbit ?: 0) < 1000 -> W.Amber; else -> W.Ok },
                        fontSize = 12.sp, modifier = Modifier.weight(1.5f))
                    Text(p.pvid?.toString() ?: "–", color = W.Ink, fontSize = 12.sp, modifier = Modifier.weight(0.7f))
                    Text(p.txGood?.toString() ?: "–", color = W.Ink, fontSize = 12.sp, modifier = Modifier.weight(1.1f))
                    Text(badRx.toString(), color = if (badRx > 0) W.Bad else W.Muted, fontSize = 12.sp, modifier = Modifier.weight(0.8f))
                }
            }
            if (s.gaps.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                s.gaps.forEach { Small("· $it") }
            }
        }
    }
}

// ---------------------------------------------------------------------- Portsuche
/**
 * "An welchem Port hängt das?" für Switches ohne MAC-Tabelle. Bietet jeden angemeldeten
 * Easy-Smart-Switch an.
 */
@Composable
fun PortFindCard(targetIp: String, switches: List<EasySmart.Snapshot>, state: PortFindState?, onFind: (String) -> Unit) {
    Card {
        Text("An welchem Port?", color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Small("Der Switch kennt keine MAC-Tabelle. Die App liest seine Paketzähler, schickt " +
            "einen kurzen Schwall kleiner Pakete an $targetIp und sieht nach, welcher Port sie " +
            "weitergegeben hat. Dauert etwa fünf Sekunden; das Gerät verwirft die Pakete.")
        Spacer(Modifier.height(8.dp))
        switches.forEach { sw ->
            val running = state?.running == true && state.switchIp == sw.ip
            SecondaryButton(
                if (running) "sucht …" else "Am ${sw.info?.model ?: "Switch"} (${sw.ip}) suchen",
                enabled = state?.running != true,
            ) { onFind(sw.ip) }
            Spacer(Modifier.height(6.dp))
        }
        state?.result?.let { r ->
            Spacer(Modifier.height(4.dp))
            if (r.port != null) {
                Text("Port ${r.port}", color = W.Ok, fontSize = 20.sp, fontWeight = FontWeight.Black)
            }
            Small(r.note, if (r.port != null) W.Muted else W.Warn)
        }
        state?.error?.let { Small(it, W.Bad) }
    }
}
