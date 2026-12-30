package de.wachtl.scan.scan

/**
 * So viel BER, wie SNMP braucht: Länge, Ganzzahl, Oktettkette, OID, Folge.
 *
 * Eine eigene kleine Umsetzung statt einer Bibliothek, weil nur ein GetRequest mit drei
 * Variablen nötig ist und die App sonst nichts von SNMP braucht.
 */
internal object Ber {

    const val INTEGER = 0x02
    const val OCTET_STRING = 0x04
    const val NULL = 0x05
    const val OID = 0x06
    const val SEQUENCE = 0x30
    const val GET_REQUEST = 0xA0
    const val GET_NEXT_REQUEST = 0xA1
    const val GET_RESPONSE = 0xA2
    const val GET_BULK_REQUEST = 0xA5
    const val REPORT = 0xA8

    /** Zähler, Messwerte und Zeitangaben: wie INTEGER zu lesen, aber ohne Vorzeichen. */
    const val IP_ADDRESS = 0x40
    const val COUNTER32 = 0x41
    const val GAUGE32 = 0x42
    const val TIME_TICKS = 0x43
    const val COUNTER64 = 0x46

    /** Antworten, die sagen: dieses Feld gibt es hier nicht. */
    const val NO_SUCH_OBJECT = 0x80
    const val NO_SUCH_INSTANCE = 0x81
    const val END_OF_MIB_VIEW = 0x82

    // ---------------------------------------------------------------- schreiben
    fun length(value: Int): ByteArray = when {
        value < 0x80 -> byteArrayOf(value.toByte())
        value < 0x100 -> byteArrayOf(0x81.toByte(), value.toByte())
        value < 0x10000 -> byteArrayOf(0x82.toByte(), (value shr 8).toByte(), value.toByte())
        else -> byteArrayOf(0x83.toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())
    }

    fun tagged(tag: Int, content: ByteArray): ByteArray =
        byteArrayOf(tag.toByte()) + length(content.size) + content

    fun integer(value: Int): ByteArray {
        var remaining = value
        val bytes = ArrayDeque<Byte>()
        do {
            bytes.addFirst((remaining and 0xFF).toByte())
            remaining = remaining shr 8
        } while (remaining != 0 && remaining != -1)
        // führendes Bit darf die Zahl nicht negativ machen
        if (value >= 0 && (bytes.first().toInt() and 0x80) != 0) bytes.addFirst(0)
        return tagged(INTEGER, bytes.toByteArray())
    }

    fun octetString(value: String): ByteArray = tagged(OCTET_STRING, value.toByteArray(Charsets.UTF_8))

    fun octet(bytes: ByteArray): ByteArray = tagged(OCTET_STRING, bytes)

    fun nullValue(): ByteArray = byteArrayOf(NULL.toByte(), 0)

    fun oid(dotted: String): ByteArray {
        val parts = dotted.split(".").map { it.toLong() }
        require(parts.size >= 2) { "OID braucht mindestens zwei Teile" }
        val out = ArrayList<Byte>()
        out.add((parts[0] * 40 + parts[1]).toByte())
        parts.drop(2).forEach { out.addAll(base128(it).toList()) }
        return tagged(OID, out.toByteArray())
    }

    private fun base128(value: Long): ByteArray {
        if (value == 0L) return byteArrayOf(0)
        val chunks = ArrayDeque<Byte>()
        var remaining = value
        var first = true
        while (remaining > 0) {
            val seven = (remaining and 0x7F).toInt()
            chunks.addFirst((if (first) seven else seven or 0x80).toByte())
            first = false
            remaining = remaining shr 7
        }
        return chunks.toByteArray()
    }

    // ---------------------------------------------------------------- lesen
    /** Ein gelesenes Element: Kennung, Inhalt und wo es im Puffer weitergeht. */
    data class Element(val tag: Int, val start: Int, val length: Int, val next: Int)

    /** Liest Kennung und Länge ab [offset]. Null, wenn der Puffer dafür nicht reicht. */
    fun read(buffer: ByteArray, offset: Int): Element? {
        if (offset + 1 >= buffer.size) return null
        val tag = buffer[offset].toInt() and 0xFF
        val first = buffer[offset + 1].toInt() and 0xFF
        var position = offset + 2
        val length: Int
        if (first < 0x80) {
            length = first
        } else {
            val count = first and 0x7F
            if (count == 0 || count > 4 || position + count > buffer.size) return null
            var value = 0
            repeat(count) { value = (value shl 8) or (buffer[position++].toInt() and 0xFF) }
            length = value
        }
        if (length < 0 || position + length > buffer.size) return null
        return Element(tag, position, length, position + length)
    }

    /** Zahl aus INTEGER, Counter, Gauge oder TimeTicks. Vorzeichenlos gelesen. */
    fun number(buffer: ByteArray, element: Element): Long? {
        if (element.length == 0 || element.length > 8) return null
        var value = 0L
        for (i in element.start until element.start + element.length) {
            value = (value shl 8) or (buffer[i].toInt() and 0xFF).toLong()
        }
        return value
    }

    /** Rohbytes, etwa eine MAC-Adresse oder eine Port-Bitmaske. */
    fun bytes(buffer: ByteArray, element: Element): ByteArray =
        buffer.copyOfRange(element.start, element.start + element.length)

    /** Eine MAC-Adresse in der üblichen Schreibweise. */
    fun mac(raw: ByteArray): String? {
        if (raw.size != 6) return null
        return raw.joinToString(":") { "%02x".format(it.toInt() and 0xFF) }
    }

    fun text(buffer: ByteArray, element: Element): String =
        String(buffer, element.start, element.length, Charsets.UTF_8)
            .filter { it == '\n' || it.code >= 0x20 }
            .trim()

    /** Gibt eine OID als Punktschreibweise zurück. */
    fun oidText(buffer: ByteArray, element: Element): String {
        if (element.length == 0) return ""
        val parts = ArrayList<Long>()
        val head = buffer[element.start].toInt() and 0xFF
        parts.add((head / 40).toLong())
        parts.add((head % 40).toLong())
        var value = 0L
        for (i in element.start + 1 until element.start + element.length) {
            val byte = buffer[i].toInt() and 0xFF
            value = (value shl 7) or (byte and 0x7F).toLong()
            if (byte and 0x80 == 0) {
                parts.add(value)
                value = 0L
            }
        }
        return parts.joinToString(".")
    }
}
