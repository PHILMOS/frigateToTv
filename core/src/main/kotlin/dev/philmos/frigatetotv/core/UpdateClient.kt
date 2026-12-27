package dev.philmos.frigatetotv.core

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream

/** [notes] est en anglais, quelle que soit la langue de l'application. [previous] va de la plus récente à la plus ancienne. */
data class AppVersion(val code: Int, val name: String, val notes: String, val previous: List<AppVersion> = emptyList()) {
    /** Cette version et les précédentes, sans celles que [installed] contient déjà. */
    fun since(installed: Int): List<AppVersion> = (listOf(this) + previous).filter { it.code > installed }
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
            val history = json.optJSONArray("history") ?: JSONArray()
            version(json).copy(previous = (0 until history.length()).map { version(history.getJSONObject(it)) })
        } catch (e: JSONException) {
            throw IOException(e)
        }
    }

    private fun version(json: JSONObject) =
        AppVersion(json.getInt("versionCode"), json.getString("versionName"), json.optString("notes"))

    /** Donne l'APK à [read] avec sa taille, ou -1 si elle est inconnue. */
    fun <T> download(read: (InputStream, Long) -> T): T = open(apk, read)

    private fun <T> open(url: HttpUrl, read: (InputStream, Long) -> T): T =
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body!!.let { read(it.byteStream(), it.contentLength()) }
        }
}
