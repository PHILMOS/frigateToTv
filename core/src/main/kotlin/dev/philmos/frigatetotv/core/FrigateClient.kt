package dev.philmos.frigatetotv.core

import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

class FrigateException(val reason: Reason, cause: Throwable? = null) : IOException(reason.name, cause) {
    enum class Reason { UNREACHABLE, LOGIN_REQUIRED, LOGIN_REFUSED, UNTRUSTED, NOT_SECURE, SERVER_ERROR, NOT_FRIGATE }

    /** Empreinte du certificat à accepter, avec [Reason.UNTRUSTED]. */
    val fingerprint get() = generateSequence(cause) { it.cause }.filterIsInstance<UntrustedCertificateException>().firstOrNull()?.fingerprint
}

class Snapshot(val jpeg: ByteArray, val offline: Boolean)

/** Appels bloquants à l'API de Frigate : à lancer hors du fil principal. */
class FrigateClient(val baseUrl: HttpUrl, val http: OkHttpClient) {

    /**
     * Frigate protégé par un mot de passe, ou par un certificat à accepter. À garder d'un appel à l'autre, car il
     * retient la session.
     */
    constructor(baseUrl: HttpUrl, http: OkHttpClient, credentials: Credentials?, certificate: String?) :
        this(baseUrl, secured(baseUrl, http, credentials, certificate))

    fun cameras(): List<Camera> {
        val request = Request.Builder().url(baseUrl.newBuilder().addPathSegments("api/config").build()).build()
        val body = try {
            http.newCall(request).execute().use { response ->
                when {
                    response.code == 401 || response.code == 403 ->
                        throw FrigateException(
                            if (http.authenticator is FrigateLogin) FrigateException.Reason.LOGIN_REFUSED
                            else FrigateException.Reason.LOGIN_REQUIRED
                        )
                    response.code >= 500 -> throw FrigateException(FrigateException.Reason.SERVER_ERROR)
                    !response.isSuccessful -> throw FrigateException(FrigateException.Reason.NOT_FRIGATE)
                    else -> response.body!!.string()
                }
            }
        } catch (e: FrigateException) {
            throw e
        } catch (e: SSLException) {
            val unknown = FrigateException(FrigateException.Reason.UNTRUSTED, e)
            throw if (unknown.fingerprint != null) unknown else FrigateException(FrigateException.Reason.NOT_SECURE, e)
        } catch (e: IOException) {
            throw FrigateException(FrigateException.Reason.UNREACHABLE, e)
        }
        return try {
            CameraParser.parse(body)
        } catch (e: JSONException) {
            throw FrigateException(FrigateException.Reason.NOT_FRIGATE, e)
        }
    }

    /** État de Frigate et des caméras, mesuré par Frigate toutes les 15 secondes. */
    fun status(): SystemStatus = read(baseUrl.newBuilder().addPathSegments("api/stats").build(), SystemStatus::parse)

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
    fun events(camera: Camera, before: Double? = null): List<Event> = events(listOf(camera), before = before)

    /** Comme ci-dessus pour plusieurs caméras, ou toutes si [cameras] vaut null, avec un objet et un jour au choix. */
    fun events(cameras: List<Camera>?, label: String? = null, day: Day? = null, before: Double? = null): List<Event> = read(
        baseUrl.newBuilder().addPathSegments("api/events")
            .apply { if (cameras != null) addQueryParameter("cameras", ids(cameras)) }
            .addQueryParameter("limit", EVENTS_PAGE.toString())
            .addQueryParameter("include_thumbnails", "0")
            .apply {
                (before ?: day?.end)?.let { addQueryParameter("before", seconds(it)) }
                if (day != null) addQueryParameter("after", seconds(day.start))
                if (label != null) addQueryParameter("labels", label)
            }
            .build(),
        EventParser::events,
    )

    /** Une page d'alertes, de la plus récente à la plus ancienne. */
    fun alerts(
        cameras: List<Camera>?,
        label: String? = null,
        day: Day? = null,
        before: Double? = null,
        unseenOnly: Boolean = false,
        limit: Int = EVENTS_PAGE,
    ): List<Event> = read(
        review(day?.start ?: ALWAYS, cameras, if (unseenOnly) 0 else -1)
            .addQueryParameter("severity", "alert")
            .addQueryParameter("limit", limit.toString())
            .apply {
                (before ?: day?.end)?.let { addQueryParameter("before", seconds(it)) }
                if (label != null) addQueryParameter("labels", label)
            }
            .build(),
        EventParser::alerts,
    )

    /** Alertes et détections d'une caméra entre deux heures, de la plus récente à la plus ancienne. */
    fun activities(camera: Camera, from: Double, to: Double): List<Event> =
        read(review(from, listOf(camera)).addQueryParameter("before", seconds(to)).build(), EventParser::alerts)

    /** Le mouvement d'une caméra entre deux heures, dans l'ordre. */
    fun motion(camera: String, from: Double, to: Double): List<Motion> = read(
        baseUrl.newBuilder().addPathSegments("api/review/activity/motion")
            .addQueryParameter("cameras", camera)
            .addQueryParameter("after", seconds(from))
            .addQueryParameter("before", seconds(to))
            .addQueryParameter("scale", Motion.SCALE_S.toString())
            .build(),
        Motion::parse,
    )

    /** Les vidéos d'aperçu d'une caméra entre deux heures. Il n'y en a pas pour l'heure en cours : voir [previewFrames]. */
    fun previews(camera: String, from: Double, to: Double): List<Preview> =
        // Frigate répond 404 quand il n'en a aucune.
        read(preview(camera, from, to).build(), none = "[]", Preview::clips)

    /** Les images d'aperçu pas encore réunies en vidéo. */
    fun previewFrames(camera: String, from: Double, to: Double): List<Preview> =
        read(preview(camera, from, to).addPathSegment("frames").build(), none = "[]", Preview::frames)

    private fun preview(camera: String, from: Double, to: Double) = baseUrl.newBuilder()
        .addPathSegments("api/preview").addPathSegment(camera)
        .addPathSegment("start").addPathSegment(seconds(from))
        .addPathSegment("end").addPathSegment(seconds(to))

    /** Toutes les alertes d'une journée. [cameras] vaut null pour toutes les caméras. */
    fun dayAlerts(day: Day, cameras: List<Camera>? = null): List<Event> = read(
        review(day.start, cameras).addQueryParameter("severity", "alert").addQueryParameter("before", seconds(day.end)).build(),
        EventParser::alerts,
    )

    /** Marque des alertes comme vues dans Frigate, comme le fait sa page « Review ». */
    fun markSeen(ids: List<String>) =
        post(baseUrl.newBuilder().addPathSegments("api/reviews/viewed").build(), JSONObject().put("ids", JSONArray(ids)))

    private fun post(url: HttpUrl, json: JSONObject) {
        val body = json.toString().toRequestBody("application/json".toMediaType())
        http.newCall(Request.Builder().url(url).post(body).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
        }
    }

    /** Marque comme vues toutes les alertes qui correspondent, par paquets. Renvoie faux s'il en reste. */
    fun markAllSeen(cameras: List<Camera>?, label: String? = null, day: Day? = null): Boolean {
        var last = emptyList<String>()
        while (true) {
            val ids = alerts(cameras, label, day, unseenOnly = true).map { it.id }
            if (ids.isEmpty()) return true
            // Frigate a répondu sans rien changer : inutile d'insister.
            if (ids == last) return false
            markSeen(ids)
            last = ids
        }
    }

    /** Les dernières alertes, de la plus récente à la plus ancienne. [cameras] vaut null pour toutes. */
    fun lastAlerts(limit: Int, cameras: List<Camera>? = null): List<Event> = read(
        review(ALWAYS, cameras).addQueryParameter("severity", "alert").addQueryParameter("limit", limit.toString()).build(),
        EventParser::alerts,
    )

    /** Toutes les alertes non vues depuis [after], de la plus ancienne à la plus récente. */
    fun unseenAlerts(after: Double, cameras: List<Camera>? = null): List<Event> =
        read(review(after, cameras, reviewed = 0).addQueryParameter("severity", "alert").build(), EventParser::alerts)
            .filter { it.unseen }.sortedBy { it.start }

    /** Compte les activités depuis [after]. [cameras] vaut null pour toutes les caméras. */
    fun activity(after: Double, cameras: List<Camera>? = null): Activity =
        read(review(after, cameras).build(), EventParser::activity)

    // Frigate 0.14 cache par défaut ce qui a déjà été consulté : -1 demande tout, quelle que soit la version.
    private fun review(after: Double, cameras: List<Camera>?, reviewed: Int = -1) = baseUrl.newBuilder().addPathSegments("api/review")
        .addQueryParameter("after", seconds(after))
        .addQueryParameter("reviewed", reviewed.toString())
        .apply { if (cameras != null) addQueryParameter("cameras", ids(cameras)) }

    private fun ids(cameras: List<Camera>) = cameras.joinToString(",") { it.id }

    /** Image d'un événement, à partir de son chemin. */
    fun image(path: String): ByteArray = get(baseUrl.newBuilder().addPathSegments(path).build())

    /**
     * Enregistrement HLS de l'événement, avec quelques secondes avant et après. La plage horaire est
     * demandée à la caméra car `/vod/event` n'accepte une marge que depuis Frigate 0.17.
     */
    fun clipUrl(event: Event, now: Double = System.currentTimeMillis() / 1000.0): String {
        if (event.video != null) return baseUrl.newBuilder().addPathSegments(event.video).build().toString()
        val (from, to) = clipRange(event, now)
        return vodUrl(event.camera, from, to)
    }

    fun clipRange(event: Event, now: Double = System.currentTimeMillis() / 1000.0): Pair<Double, Double> =
        event.start - CLIP_MARGIN to minOf(now, (event.end ?: now) + CLIP_MARGIN)

    /**
     * Garde une partie des enregistrements dans la page « Exporter » de Frigate, à l'abri de l'effacement
     * automatique. Frigate prépare la vidéo après avoir répondu.
     */
    fun keep(camera: String, from: Double, to: Double, name: String) = post(
        baseUrl.newBuilder().addPathSegments("api/export").addPathSegment(camera)
            .addPathSegment("start").addPathSegment(seconds(from))
            .addPathSegment("end").addPathSegment(seconds(to))
            .build(),
        JSONObject().put("name", name.take(NAME_MAX)),
    )

    /** Les enregistrements gardés, du plus récent au plus ancien. */
    fun kept(): List<Event> = read(baseUrl.newBuilder().addPathSegments("api/exports").build(), EventParser::kept)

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

    private fun <T> read(url: HttpUrl, parse: (String) -> T): T = read(url, none = null, parse)

    /** [none] remplace une réponse 404. */
    private fun <T> read(url: HttpUrl, none: String?, parse: (String) -> T): T = try {
        parse(get(url, none?.toByteArray()).decodeToString())
    } catch (e: JSONException) {
        throw IOException(e)
    }

    private fun get(url: HttpUrl, none: ByteArray? = null): ByteArray =
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.code == 404 && none != null) return none
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body!!.bytes()
        }

    /** Coupe ou remet en marche une fonction de la caméra. Ne revient qu'une fois le changement confirmé par Frigate. */
    fun switch(camera: Camera, switch: CameraSwitch, on: Boolean, timeoutMs: Long = SWITCH_TIMEOUT_MS) =
        switch.send(http, baseUrl.newBuilder().addPathSegment("ws").build(), camera.id, on, timeoutMs)

    /**
     * Crée une alerte à la main : Frigate garde l'enregistrement aussi longtemps que celui des autres alertes. Sa durée
     * est fixée d'avance, pour qu'une télévision éteinte en route ne la laisse pas ouverte sans fin.
     */
    fun mark(camera: Camera) = post(
        baseUrl.newBuilder().addPathSegments("api/events").addPathSegment(camera.id).addPathSegment(MARK_LABEL).addPathSegment("create").build(),
        // Le temps d'ouvrir les options, la scène a commencé. Avant la 0.18, Frigate s'en tient à sa propre avance.
        JSONObject().put("duration", MARK_S).put("pre_capture", MARK_BEFORE_S),
    )

    /** Ne revient qu'une fois la demande acceptée : Frigate s'arrête alors, puis Docker le relance. */
    fun restart() = post(baseUrl.newBuilder().addPathSegments("api/restart").build(), JSONObject())

    fun openLive(source: String, codecs: String): MseStream =
        MseStream(http, baseUrl.newBuilder().addPathSegments("live/mse/api/ws").addQueryParameter("src", source).build(), codecs)

    companion object {
        const val EVENTS_PAGE = 50
        /** Durée d'un moment marqué, en secondes. */
        const val MARK_S = 60
        private const val MARK_BEFORE_S = 15
        private const val MARK_LABEL = "marked_moment"
        private const val CLIP_MARGIN = 5
        private const val SWITCH_TIMEOUT_MS = 8_000L
        private const val NAME_MAX = 100
        /** Sans « after », Frigate se limite aux dernières 24 heures ; 0 équivaut à son absence. */
        private const val ALWAYS = 1.0

        private fun secured(baseUrl: HttpUrl, http: OkHttpClient, credentials: Credentials?, certificate: String?): OkHttpClient {
            val trusting = if (baseUrl.isHttps) CertificateTrust(certificate).applyTo(http.newBuilder()).build() else http
            val login = FrigateLogin(baseUrl, credentials ?: return trusting, trusting)
            return trusting.newBuilder().authenticator(login).cookieJar(login).build()
        }

        fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .pingInterval(10, TimeUnit.SECONDS)
            .build()
            .also { it.dispatcher.maxRequestsPerHost = 16 }
    }
}
