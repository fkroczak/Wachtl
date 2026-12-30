package de.wachtl.scan.scan

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random

/**
 * SNMPv3 mit dem benutzerbasierten Sicherheitsmodell (USM).
 *
 * Umgesetzt nach RFC 3414 (Schlüssel, HMAC-MD5/SHA-1, DES), RFC 3826 (AES-128) und RFC 7860
 * (HMAC-SHA-256). Ein Gerät wird zuerst nach seiner Engine-ID, seinen Neustarts und seiner
 * Uhr gefragt; erst damit lassen sich Schlüssel bilden und Nachrichten signieren.
 *
 * Statt einer Bibliothek eine eigene, kleine Umsetzung: Die App braucht nur Lesen, und
 * javax.crypto bringt alle Verfahren mit.
 */
internal object Usm {

    /** Was ein Gerät abweist, in Worten, die man beim Kunden versteht. */
    class V3Error(message: String) : Exception(message)

    private const val PORT = 161
    private const val MAX_SIZE = 65507

    private const val FLAG_AUTH = 0x01
    private const val FLAG_PRIV = 0x02
    private const val FLAG_REPORTABLE = 0x04

    private const val REPORT_PREFIX = "1.3.6.1.6.3.15.1.1."
    private const val UNSUPPORTED_SEC_LEVEL = "1.3.6.1.6.3.15.1.1.1.0"
    private const val NOT_IN_TIME_WINDOW = "1.3.6.1.6.3.15.1.1.2.0"
    private const val UNKNOWN_USER = "1.3.6.1.6.3.15.1.1.3.0"
    private const val UNKNOWN_ENGINE = "1.3.6.1.6.3.15.1.1.4.0"
    private const val WRONG_DIGEST = "1.3.6.1.6.3.15.1.1.5.0"
    private const val DECRYPTION_ERROR = "1.3.6.1.6.3.15.1.1.6.0"

    /** Was die Gegenseite über sich verrät: Engine-ID, Neustarts, Uhr – und wann wir sie sahen. */
    data class Engine(val id: ByteArray, val boots: Int, val time: Int, val seenAtNanos: Long) {
        fun timeNow(): Int = time + ((System.nanoTime() - seenAtNanos) / 1_000_000_000L).toInt()
    }

    private val engines = ConcurrentHashMap<String, Engine>()
    private val keys = ConcurrentHashMap<String, ByteArray>()
    private var desCounter = Random.nextInt()

    /**
     * Schickt eine PDU als SNMPv3 und gibt die Antwort zurück: Puffer und das Element der
     * Antwort-PDU darin. Wirft [V3Error], wenn das Gerät die Anfrage begründet abweist.
     */
    fun exchange(
        socket: DatagramSocket,
        address: InetAddress,
        user: SnmpAuth.V3,
        pdu: ByteArray,
    ): Pair<ByteArray, Ber.Element> {
        user.problem()?.let { throw V3Error(it) }
        val cacheKey = address.hostAddress ?: address.toString()
        var engine = engines[cacheKey] ?: discover(socket, address).also { engines[cacheKey] = it }
        repeat(3) {
            val message = build(user, engine, pdu)
            socket.send(DatagramPacket(message, message.size, address, PORT))
            val buffer = ByteArray(65535)
            val packet = DatagramPacket(buffer, buffer.size)
            socket.receive(packet)
            val answer = parse(buffer.copyOf(packet.length), user)
            if (answer.pdu.tag != Ber.REPORT) return answer.buffer to answer.pdu

            when (val oid = Snmp.firstOid(answer.buffer, answer.pdu)) {
                NOT_IN_TIME_WINDOW, UNKNOWN_ENGINE -> {
                    // Uhr oder Engine passen nicht mehr, etwa nach einem Neustart: neu einlesen.
                    engine = if (answer.engine.id.isNotEmpty()) answer.engine
                    else discover(socket, address)
                    engines[cacheKey] = engine
                }
                else -> throw V3Error(reportText(oid))
            }
        }
        throw V3Error("Die Uhrzeit des Geräts ließ sich nicht abgleichen.")
    }

    /** Vergisst, was über ein Gerät bekannt ist – etwa nach einer Änderung am Gerät. */
    fun forget(ip: String) { engines.remove(ip) }

    internal fun reportText(oid: String?): String = when (oid) {
        UNSUPPORTED_SEC_LEVEL ->
            "Das Gerät lässt diese Sicherheitsstufe für den Benutzer nicht zu – meist ist " +
                "Verschlüsselung verlangt oder nicht eingerichtet."
        UNKNOWN_USER -> "Diesen Benutzer kennt das Gerät nicht."
        WRONG_DIGEST -> "Authentifizierung abgelehnt: Passwort oder Verfahren (MD5/SHA) stimmt nicht."
        DECRYPTION_ERROR -> "Entschlüsselung fehlgeschlagen: Verschlüsselungs-Passwort oder -Verfahren (DES/AES) stimmt nicht."
        null -> "Das Gerät hat die Anfrage ohne Begründung abgewiesen."
        else -> if (oid.startsWith(REPORT_PREFIX)) "Das Gerät meldet einen SNMPv3-Fehler ($oid)."
        else "Das Gerät hat die Anfrage abgewiesen ($oid)."
    }

    // ------------------------------------------------------------------ Erkennung
    private fun discover(socket: DatagramSocket, address: InetAddress): Engine {
        val empty = Ber.tagged(Ber.SEQUENCE, byteArrayOf())
        val pdu = Ber.tagged(
            Ber.GET_REQUEST,
            Ber.integer(Random.nextInt(1, Int.MAX_VALUE)) + Ber.integer(0) + Ber.integer(0) + empty,
        )
        val scoped = Ber.tagged(Ber.SEQUENCE, Ber.octet(byteArrayOf()) + Ber.octet(byteArrayOf()) + pdu)
        val usm = Ber.tagged(
            Ber.SEQUENCE,
            Ber.octet(byteArrayOf()) + Ber.integer(0) + Ber.integer(0) +
                Ber.octet(byteArrayOf()) + Ber.octet(byteArrayOf()) + Ber.octet(byteArrayOf()),
        )
        val message = envelope(FLAG_REPORTABLE, usm, scoped)
        socket.send(DatagramPacket(message, message.size, address, PORT))
        val buffer = ByteArray(65535)
        val packet = DatagramPacket(buffer, buffer.size)
        socket.receive(packet)
        val header = header(buffer.copyOf(packet.length))
            ?: throw V3Error("Das Gerät antwortet nicht verständlich auf SNMPv3.")
        if (header.engine.id.isEmpty()) throw V3Error("Das Gerät nennt keine Engine-ID.")
        return header.engine
    }

    // ------------------------------------------------------------------ Schreiben
    internal fun build(user: SnmpAuth.V3, engine: Engine, pdu: ByteArray): ByteArray {
        val scoped = Ber.tagged(Ber.SEQUENCE, Ber.octet(engine.id) + Ber.octet(byteArrayOf()) + pdu)
        val time = engine.timeNow()
        var flags = FLAG_REPORTABLE
        var privParams = byteArrayOf()
        val data: ByteArray

        if (user.priv != SnmpAuth.PrivProtocol.None) {
            flags = flags or FLAG_AUTH or FLAG_PRIV
            val privKey = localized(user.auth, user.privPassword, engine.id)
            val (salt, cipherText) = encrypt(user.priv, privKey, engine.boots, time, scoped)
            privParams = salt
            data = Ber.octet(cipherText)
        } else {
            if (user.auth != SnmpAuth.AuthProtocol.None) flags = flags or FLAG_AUTH
            data = scoped
        }

        // Platzhalter für die Signatur: zufällig, damit er sich im fertigen Paket eindeutig findet.
        val placeholder = if (user.auth == SnmpAuth.AuthProtocol.None) byteArrayOf()
        else Random.nextBytes(user.auth.macLength)
        val usm = Ber.tagged(
            Ber.SEQUENCE,
            Ber.octet(engine.id) + Ber.integer(engine.boots) + Ber.integer(time) +
                Ber.octet(user.user.toByteArray(Charsets.UTF_8)) + Ber.octet(placeholder) + Ber.octet(privParams),
        )
        val message = envelope(flags, usm, data)
        if (placeholder.isEmpty()) return message

        val at = indexOf(message, placeholder)
        check(at >= 0) { "Platzhalter nicht gefunden" }
        java.util.Arrays.fill(message, at, at + placeholder.size, 0)
        val authKey = localized(user.auth, user.authPassword, engine.id)
        val mac = hmac(user.auth, authKey, message)
        System.arraycopy(mac, 0, message, at, placeholder.size)
        return message
    }

    private fun envelope(flags: Int, usm: ByteArray, data: ByteArray): ByteArray {
        val global = Ber.tagged(
            Ber.SEQUENCE,
            Ber.integer(Random.nextInt(1, Int.MAX_VALUE)) + Ber.integer(MAX_SIZE) +
                Ber.octet(byteArrayOf(flags.toByte())) + Ber.integer(3),  // 3 = USM
        )
        return Ber.tagged(Ber.SEQUENCE, Ber.integer(3) + global + Ber.octet(usm) + data)
    }

    // ------------------------------------------------------------------ Lesen
    private class Header(
        val flags: Int,
        val engine: Engine,
        val user: String,
        val authParams: Ber.Element,
        val privParams: ByteArray,
        val data: Ber.Element,
    )

    private class Answer(val buffer: ByteArray, val pdu: Ber.Element, val engine: Engine)

    private fun header(buffer: ByteArray): Header? {
        val env = Ber.read(buffer, 0)?.takeIf { it.tag == Ber.SEQUENCE } ?: return null
        val version = Ber.read(buffer, env.start)?.takeIf { it.tag == Ber.INTEGER } ?: return null
        if (Ber.number(buffer, version) != 3L) return null
        val global = Ber.read(buffer, version.next)?.takeIf { it.tag == Ber.SEQUENCE } ?: return null
        val msgId = Ber.read(buffer, global.start) ?: return null
        val maxSize = Ber.read(buffer, msgId.next) ?: return null
        val flagsEl = Ber.read(buffer, maxSize.next)?.takeIf { it.tag == Ber.OCTET_STRING } ?: return null
        val flags = if (flagsEl.length > 0) buffer[flagsEl.start].toInt() and 0xFF else 0
        val sec = Ber.read(buffer, global.next)?.takeIf { it.tag == Ber.OCTET_STRING } ?: return null
        val usm = Ber.read(buffer, sec.start)?.takeIf { it.tag == Ber.SEQUENCE } ?: return null
        val eid = Ber.read(buffer, usm.start) ?: return null
        val boots = Ber.read(buffer, eid.next) ?: return null
        val time = Ber.read(buffer, boots.next) ?: return null
        val name = Ber.read(buffer, time.next) ?: return null
        val auth = Ber.read(buffer, name.next) ?: return null
        val priv = Ber.read(buffer, auth.next) ?: return null
        val data = Ber.read(buffer, sec.next) ?: return null
        return Header(
            flags = flags,
            engine = Engine(
                Ber.bytes(buffer, eid),
                (Ber.number(buffer, boots) ?: 0L).toInt(),
                (Ber.number(buffer, time) ?: 0L).toInt(),
                System.nanoTime(),
            ),
            user = Ber.text(buffer, name),
            authParams = auth,
            privParams = Ber.bytes(buffer, priv),
            data = data,
        )
    }

    private fun parse(buffer: ByteArray, user: SnmpAuth.V3): Answer {
        val h = header(buffer) ?: throw V3Error("Die Antwort ist kein gültiges SNMPv3-Paket.")

        if (h.flags and FLAG_AUTH != 0 && user.auth != SnmpAuth.AuthProtocol.None) {
            // Signatur der Antwort prüfen: über das ganze Paket, mit genullter Signatur.
            val copy = buffer.copyOf()
            java.util.Arrays.fill(copy, h.authParams.start, h.authParams.start + h.authParams.length, 0)
            val expected = hmac(user.auth, localized(user.auth, user.authPassword, h.engine.id), copy)
                .copyOf(h.authParams.length)
            if (!expected.contentEquals(Ber.bytes(buffer, h.authParams))) {
                throw V3Error("Die Signatur der Antwort stimmt nicht – Passwort oder Verfahren prüfen.")
            }
        }

        val (plain, scoped) = if (h.data.tag == Ber.OCTET_STRING) {
            if (user.priv == SnmpAuth.PrivProtocol.None) {
                throw V3Error("Das Gerät antwortet verschlüsselt, es fehlt das Verschlüsselungs-Passwort.")
            }
            val privKey = localized(user.auth, user.privPassword, h.engine.id)
            val clear = decrypt(user.priv, privKey, h.engine.boots, h.engine.time, h.privParams,
                Ber.bytes(buffer, h.data))
            val seq = Ber.read(clear, 0)?.takeIf { it.tag == Ber.SEQUENCE }
                ?: throw V3Error("Die Antwort ließ sich nicht entschlüsseln – Verschlüsselungs-Passwort oder -Verfahren prüfen.")
            clear to seq
        } else {
            buffer to (h.data.takeIf { it.tag == Ber.SEQUENCE }
                ?: throw V3Error("Die Antwort enthält keine lesbaren Daten."))
        }
        val ctxEngine = Ber.read(plain, scoped.start) ?: throw V3Error("Antwort unvollständig.")
        val ctxName = Ber.read(plain, ctxEngine.next) ?: throw V3Error("Antwort unvollständig.")
        val pdu = Ber.read(plain, ctxName.next) ?: throw V3Error("Antwort unvollständig.")
        return Answer(plain, pdu, h.engine)
    }

    // ------------------------------------------------------------------ Kryptografie
    /**
     * Passwort → lokalisierter Schlüssel (RFC 3414, A.2): das Passwort auf 1 MiB wiederholt
     * gehasht, dann mit der Engine-ID des Geräts verbunden. Gecacht, weil das Megabyte auf
     * einem Handy spürbar dauert.
     */
    internal fun localized(auth: SnmpAuth.AuthProtocol, password: String, engineId: ByteArray): ByteArray {
        val algo = auth.digest ?: throw V3Error("Verschlüsselung braucht ein Authentifizierungs-Verfahren.")
        val cacheKey = algo + "|" + engineId.joinToString("") { "%02x".format(it) } + "|" + password
        return keys.getOrPut(cacheKey) {
            val md = MessageDigest.getInstance(algo)
            val pw = password.toByteArray(Charsets.UTF_8)
            require(pw.isNotEmpty()) { "Passwort leer" }
            val chunk = ByteArray(64)
            var index = 0
            var count = 0
            while (count < 1_048_576) {
                for (i in 0 until 64) chunk[i] = pw[index++ % pw.size]
                md.update(chunk)
                count += 64
            }
            val ku = md.digest()
            md.reset()
            md.update(ku); md.update(engineId); md.update(ku)
            md.digest()
        }
    }

    private fun hmac(auth: SnmpAuth.AuthProtocol, key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance(auth.hmac!!)
        mac.init(SecretKeySpec(key, auth.hmac))
        return mac.doFinal(data).copyOf(auth.macLength)
    }

    /** Gibt (privParameters, Chiffretext) zurück. */
    private fun encrypt(
        priv: SnmpAuth.PrivProtocol, key: ByteArray, boots: Int, time: Int, plain: ByteArray,
    ): Pair<ByteArray, ByteArray> = when (priv) {
        SnmpAuth.PrivProtocol.DES -> {
            val salt = int32(boots) + int32(desCounter++)
            val iv = ByteArray(8) { (key[8 + it].toInt() xor salt[it].toInt()).toByte() }
            val padded = plain.copyOf((plain.size + 7) / 8 * 8)
            val cipher = Cipher.getInstance("DES/CBC/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.copyOf(8), "DES"), IvParameterSpec(iv))
            salt to cipher.doFinal(padded)
        }
        SnmpAuth.PrivProtocol.AES128 -> {
            val salt = Random.nextBytes(8)
            val cipher = Cipher.getInstance("AES/CFB/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.copyOf(16), "AES"),
                IvParameterSpec(int32(boots) + int32(time) + salt))
            salt to cipher.doFinal(plain)
        }
        SnmpAuth.PrivProtocol.None -> byteArrayOf() to plain
    }

    private fun decrypt(
        priv: SnmpAuth.PrivProtocol, key: ByteArray, boots: Int, time: Int, salt: ByteArray, data: ByteArray,
    ): ByteArray = runCatching {
        when (priv) {
            SnmpAuth.PrivProtocol.DES -> {
                if (salt.size != 8 || data.size % 8 != 0) return@runCatching byteArrayOf()
                val iv = ByteArray(8) { (key[8 + it].toInt() xor salt[it].toInt()).toByte() }
                val cipher = Cipher.getInstance("DES/CBC/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key.copyOf(8), "DES"), IvParameterSpec(iv))
                cipher.doFinal(data)
            }
            SnmpAuth.PrivProtocol.AES128 -> {
                if (salt.size != 8) return@runCatching byteArrayOf()
                val cipher = Cipher.getInstance("AES/CFB/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key.copyOf(16), "AES"),
                    IvParameterSpec(int32(boots) + int32(time) + salt))
                cipher.doFinal(data)
            }
            SnmpAuth.PrivProtocol.None -> data
        }
    }.getOrDefault(byteArrayOf())

    private fun int32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())

    private fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) if (haystack[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }
}
