package dev.philmos.frigatetotv.core

import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import java.io.IOException
import java.util.Locale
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

    /** Événements de la caméra, du plus récent au plus ancien, commencés avant [before] s'il est donné. */
    fun events(camera: Camera, before: Double? = null): List<Event> = read(
        baseUrl.newBuilder().addPathSegments("api/events")
            .addQueryParameter("cameras", camera.id)
            .addQueryParameter("limit", EVENTS_PAGE.toString())
            .addQueryParameter("include_thumbnails", "0")
            .apply { if (before != null) addQueryParameter("before", seconds(before)) }
            .build(),
        EventParser::events,
    )

    /** Les dernières alertes, de la plus récente à la plus ancienne. [cameras] vaut null pour toutes. */
    fun lastAlerts(limit: Int, cameras: List<Camera>? = null): List<Event> = read(
        // Sans « after », Frigate se limite aux dernières 24 heures ; 0 équivaut à son absence.
        review(after = 1.0, cameras).addQueryParameter("severity", "alert").addQueryParameter("limit", limit.toString()).build(),
        EventParser::alerts,
    )

    /** Compte les activités depuis [after]. [cameras] vaut null pour toutes les caméras. */
    fun activity(after: Double, cameras: List<Camera>? = null): Activity =
        read(review(after, cameras).build(), EventParser::activity)

    // Frigate 0.14 cache par défaut ce qui a déjà été consulté : -1 demande tout, quelle que soit la version.
    private fun review(after: Double, cameras: List<Camera>?) = baseUrl.newBuilder().addPathSegments("api/review")
        .addQueryParameter("after", seconds(after))
        .addQueryParameter("reviewed", "-1")
        .apply { if (cameras != null) addQueryParameter("cameras", cameras.joinToString(",") { it.id }) }

    /** Image d'un événement, à partir de son chemin. */
    fun image(path: String): ByteArray = get(baseUrl.newBuilder().addPathSegments(path).build())

    /**
     * Enregistrement HLS de l'événement, avec quelques secondes avant et après. La plage horaire est
     * demandée à la caméra car `/vod/event` n'accepte une marge que depuis Frigate 0.17.
     */
    fun clipUrl(event: Event, now: Double = System.currentTimeMillis() / 1000.0): String =
        vodUrl(event.camera, event.start - CLIP_MARGIN, minOf(now, (event.end ?: now) + CLIP_MARGIN))

    /** Enregistrements de la caméra entre deux heures. Les plus récents datent d'une vingtaine de secondes. */
    fun recordings(camera: String, from: Double, to: Double): List<Recording> = read(
        baseUrl.newBuilder().addPathSegment("api").addPathSegment(camera).addPathSegment("recordings")
            .addQueryParameter("after", seconds(from))
            .addQueryParameter("before", seconds(to))
            .build(),
        Timeline::parse,
    )

    /** Vidéo correspondant exactement à [timeline]. */
    fun replayUrl(camera: String, timeline: Timeline): String =
        // Un peu après le début, sinon Frigate ajoute aussi le morceau qui finit à cet instant.
        vodUrl(camera, timeline.start + 0.01, timeline.end)

    private fun vodUrl(camera: String, from: Double, to: Double): String = baseUrl.newBuilder()
        .addPathSegment("vod").addPathSegment(camera)
        .addPathSegment("start").addPathSegment(seconds(from))
        .addPathSegment("end").addPathSegment(seconds(to))
        .addPathSegment("master.m3u8")
        .build().toString()

    private fun seconds(value: Double) = String.format(Locale.ROOT, "%.6f", value)

    private fun <T> read(url: HttpUrl, parse: (String) -> T): T = try {
        parse(String(get(url)))
    } catch (e: JSONException) {
        throw IOException(e)
    }

    private fun get(url: HttpUrl): ByteArray =
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body!!.bytes()
        }

    fun openLive(source: String, codecs: String): MseStream =
        MseStream(http, baseUrl.newBuilder().addPathSegments("live/mse/api/ws").addQueryParameter("src", source).build(), codecs)

    companion object {
        const val EVENTS_PAGE = 50
        private const val CLIP_MARGIN = 5

        fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .pingInterval(10, TimeUnit.SECONDS)
            .build()
            .also { it.dispatcher.maxRequestsPerHost = 16 }
    }
}
