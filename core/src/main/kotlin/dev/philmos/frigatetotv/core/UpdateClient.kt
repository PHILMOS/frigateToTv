package dev.philmos.frigatetotv.core

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream

/** [notes] est en français, et [notesEn] en anglais si la version en a. */
data class AppVersion(val code: Int, val name: String, val notes: String, val notesEn: String = "") {
    val localNotes get() = if (Language.current == Language.ENGLISH) notesEn.ifEmpty { notes } else notes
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
            AppVersion(json.getInt("versionCode"), json.getString("versionName"), json.optString("notes"), json.optString("notesEn"))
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
