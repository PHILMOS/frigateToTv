package dev.philmos.frigatetotv.core

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Transforme ce que l'utilisateur tape à la télécommande en adresse de base de Frigate. */
object ServerAddress {
    /** Port de Frigate sans authentification. */
    const val DEFAULT_PORT = 5000

    fun parse(input: String): HttpUrl? {
        val text = input.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null
        val hasScheme = text.startsWith("http://", true) || text.startsWith("https://", true)
        val parsed = (if (hasScheme) text else "http://$text").toHttpUrlOrNull() ?: return null
        val authority = text.substringAfter("://").substringBefore('/')
        val hasPort = Regex(":\\d+$").containsMatchIn(authority)
        val path = parsed.encodedPath.trimEnd('/') + "/"
        return parsed.newBuilder()
            .apply { if (!hasScheme && !hasPort) port(DEFAULT_PORT) }
            .encodedPath(path)
            .query(null)
            .fragment(null)
            .build()
    }
}
