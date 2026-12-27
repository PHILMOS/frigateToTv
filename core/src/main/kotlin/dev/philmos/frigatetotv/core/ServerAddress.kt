package dev.philmos.frigatetotv.core

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Transforme ce que l'utilisateur tape à la télécommande en adresse de base de Frigate. */
object ServerAddress {
    /** Port de Frigate sans authentification. */
    const val DEFAULT_PORT = 5000

    /** Port de Frigate avec un mot de passe, en HTTPS sauf réglage contraire. */
    const val LOGIN_PORT = 8971

    /** Avec [login], une adresse sans précision mène au port protégé par un mot de passe. */
    fun parse(input: String, login: Boolean = false): HttpUrl? {
        val text = input.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null
        val hasScheme = text.startsWith("http://", true) || text.startsWith("https://", true)
        val parsed = (if (hasScheme) text else if (login) "https://$text" else "http://$text").toHttpUrlOrNull() ?: return null
        val authority = text.substringAfter("://").substringBefore('/')
        val hasPort = Regex(":\\d+$").containsMatchIn(authority)
        val path = parsed.encodedPath.trimEnd('/') + "/"
        return parsed.newBuilder()
            .apply { if (!hasScheme && !hasPort) port(if (login) LOGIN_PORT else DEFAULT_PORT) }
            .encodedPath(path)
            .query(null)
            .fragment(null)
            .build()
    }
}
