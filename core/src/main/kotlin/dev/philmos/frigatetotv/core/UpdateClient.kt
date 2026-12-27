package dev.philmos.frigatetotv.core

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream

/** [notes] est en français, et [translations] dans les autres langues que donne la version. */
data class AppVersion(val code: Int, val name: String, val notes: String, val translations: Map<Language, String> = emptyMap()) {
    /** À défaut de la langue de l'application, l'anglais, puis le français. */
    val localNotes get() = when (Language.current) {
        Language.FRENCH -> notes
        else -> translations[Language.current] ?: translations[Language.ENGLISH] ?: notes
    }
}

/** Lit la dernière version publiée sur la branche `apk` du dépôt. Appels bloquants. */
class UpdateClient(
    private val http: OkHttpClient,
    private val version: HttpUrl = "https://raw.githubusercontent.com/PHILMOS/frigateToTv/apk/version.json".toHttpUrl(),
    private val apk: HttpUrl = "https://github.com/PHILMOS/frigateToTv/raw/apk/tv.apk".toHttpUrl(),
) {
    fun latest(): AppVersion = open(version) { body, _ ->
        try {
            val json = JSONObject(body.readBytes().decodeToString())
            // « notesEn », « notesDe »…
            val translations = Language.entries.mapNotNull { language ->
                json.text("notes" + language.code.replaceFirstChar { it.uppercase() })?.let { language to it }
            }.toMap()
            AppVersion(json.getInt("versionCode"), json.getString("versionName"), json.optString("notes"), translations)
        } catch (e: JSONException) {
            throw IOException(e)
        }
    }

    /** Donne l'APK à [read] avec sa taille, ou -1 si elle est inconnue. */
    fun <T> download(read: (InputStream, Long) -> T): T = open(apk, read)

    private fun <T> open(url: HttpUrl, read: (InputStream, Long) -> T): T =
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body!!.let { read(it.byteStream(), it.contentLength()) }
        }
}
