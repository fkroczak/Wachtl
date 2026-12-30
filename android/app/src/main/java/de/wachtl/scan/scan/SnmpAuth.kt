package de.wachtl.scan.scan

/**
 * Womit ein Gerät per SNMP gelesen wird: eine v2c-Community oder ein v3-Benutzer.
 *
 * Alles bleibt nur im Arbeitsspeicher der Sitzung.
 */
sealed interface SnmpAuth {
    /** Kurzform für Anzeige und Bericht – nie mit Passwort. */
    val label: String

    data class V2c(val community: String) : SnmpAuth {
        override val label: String get() = "v2c · $community"
    }

    data class V3(
        val user: String,
        val auth: AuthProtocol = AuthProtocol.None,
        val authPassword: String = "",
        val priv: PrivProtocol = PrivProtocol.None,
        val privPassword: String = "",
    ) : SnmpAuth {
        override val label: String get() = "v3 · $user · ${level.label}"

        val level: Level get() = when {
            auth == AuthProtocol.None -> Level.NoAuthNoPriv
            priv == PrivProtocol.None -> Level.AuthNoPriv
            else -> Level.AuthPriv
        }

        /** Was fehlt, damit die Angaben überhaupt benutzbar sind; null, wenn alles da ist. */
        fun problem(): String? = when {
            user.isBlank() -> "Benutzername fehlt."
            auth != AuthProtocol.None && authPassword.length < 8 ->
                "Das Authentifizierungs-Passwort muss mindestens 8 Zeichen haben (RFC 3414)."
            priv != PrivProtocol.None && auth == AuthProtocol.None ->
                "Verschlüsselung geht nur zusammen mit Authentifizierung."
            priv != PrivProtocol.None && privPassword.length < 8 ->
                "Das Verschlüsselungs-Passwort muss mindestens 8 Zeichen haben."
            else -> null
        }
    }

    enum class Level(val label: String) {
        NoAuthNoPriv("ohne Anmeldung"),
        AuthNoPriv("angemeldet"),
        AuthPriv("angemeldet und verschlüsselt"),
    }

    enum class AuthProtocol(val label: String, val digest: String?, val hmac: String?, val macLength: Int) {
        None("keine", null, null, 0),
        MD5("MD5", "MD5", "HmacMD5", 12),
        SHA1("SHA-1", "SHA-1", "HmacSHA1", 12),
        SHA256("SHA-256", "SHA-256", "HmacSHA256", 24),
    }

    enum class PrivProtocol(val label: String) {
        None("keine"),
        DES("DES"),
        AES128("AES-128"),
    }
}
