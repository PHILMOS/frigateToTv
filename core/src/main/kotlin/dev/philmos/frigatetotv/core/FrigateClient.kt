package dev.philmos.frigatetotv.core

import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import java.io.IOException
import java.util.concurrent.TimeUnit

class FrigateException(val reason: Reason, cause: Throwable? = null) : IOException(reason.name, cause) {
    enum class Reason { UNREACHABLE, LOGIN_REQUIRED, NOT_FRIGATE }
}

class Snapshot(val jpeg: ByteArray, val offline: Boolean)

/** Appels bloquants à l'API de Frigate : à lancer hors du fil principal. */
class FrigateClient(val baseUrl: HttpUrl, private val http: OkHttpClient) {

    fun cameras(): List<Camera> {
        val request = Request.Builder().url(baseUrl.newBuilder().addPathSegments("api/config").build()).build()
        val body = try {
            http.newCall(request).execute().use { response ->
                when {
                    response.code == 401 || response.code == 403 ->
                        throw FrigateException(FrigateException.Reason.LOGIN_REQUIRED)
                    !response.isSuccessful -> throw FrigateException(FrigateException.Reason.NOT_FRIGATE)
                    else -> response.body!!.string()
                }
            }
        } catch (e: FrigateException) {
            throw e
        } catch (e: IOException) {
            throw FrigateException(FrigateException.Reason.UNREACHABLE, e)
        }
        return try {
            CameraParser.parse(body)
        } catch (e: JSONException) {
            throw FrigateException(FrigateException.Reason.NOT_FRIGATE, e)
        }
    }

    /** Dernière image de la caméra, réduite par Frigate à la hauteur demandée. */
    fun snapshot(camera: Camera, targetHeight: Int): Snapshot {
        val height = if (camera.detectHeight > 0) minOf(targetHeight, camera.detectHeight) else targetHeight
        val url = baseUrl.newBuilder()
            .addPathSegment("api").addPathSegment(camera.id).addPathSegment("latest.jpg")
            .addQueryParameter("height", height.coerceAtLeast(1).toString())
            .build()
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return Snapshot(response.body!!.bytes(), response.header("X-Frigate-Offline") == "true")
        }
    }

    fun openLive(source: String, codecs: String): MseStream =
        MseStream(http, baseUrl.newBuilder().addPathSegments("live/mse/api/ws").addQueryParameter("src", source).build(), codecs)

    companion object {
        fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .pingInterval(10, TimeUnit.SECONDS)
            .build()
            .also { it.dispatcher.maxRequestsPerHost = 16 }
    }
}
