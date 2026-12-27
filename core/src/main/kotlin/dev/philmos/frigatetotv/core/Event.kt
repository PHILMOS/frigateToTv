package dev.philmos.frigatetotv.core

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Un objet suivi par Frigate, ou une alerte. Les heures sont en secondes depuis 1970 et les images
 * sont des chemins à partir de l'adresse de Frigate.
 */
data class Event(
    val id: String,
    val camera: String,
    /** Ce que Frigate a reconnu, dans la langue de l'application, par exemple « Voiture » ou « Personne · Alice ». */
    val title: String,
    val start: Double,
    /** Null tant que l'événement est en cours. */
    val end: Double?,
    val hasClip: Boolean,
    val thumbnail: String,
    /** Image entière de la scène, qui n'existe pas toujours. */
    val picture: String? = null,
    /** Noms des objets et des sons d'une alerte, tels que Frigate les donne. */
    val labels: List<String> = emptyList(),
    val isAlert: Boolean = false,
    /** Alerte que personne n'a encore consultée. */
    val unseen: Boolean = false,
    /** Chemin de la vidéo, pour un enregistrement gardé. Les autres sont lus dans les enregistrements continus. */
    val video: String? = null,
)

/** Activités d'une période : alertes et détections, telles que Frigate les regroupe. */
data class Activity(val total: Int, val alerts: Int, /** Alertes non vues. */ val unseen: List<String> = emptyList())

object EventParser {
    /** Lit la réponse de `/api/events`. */
    @Throws(JSONException::class)
    fun events(json: String): List<Event> = objects(json).map { event ->
        val id = event.getString("id")
        Event(
            id = id,
            camera = event.getString("camera"),
            title = listOfNotNull(objectName(event.getString("label")), event.text("sub_label")).joinToString(" · "),
            start = event.getDouble("start_time"),
            end = event.end(),
            hasClip = event.optBoolean("has_clip", false),
            thumbnail = "api/events/$id/thumbnail.jpg",
            picture = "api/events/$id/snapshot.jpg",
        )
    }

    /** Lit la réponse de `/api/review`, où une alerte ou une détection peut réunir plusieurs objets et sons. */
    @Throws(JSONException::class)
    fun alerts(json: String): List<Event> = objects(json).map { alert ->
        val data = alert.optJSONObject("data")
        val labels = (data.strings("objects") + data.strings("audio"))
            .map { it.removeSuffix("-verified") }.distinct()
        Event(
            id = alert.getString("id"),
            camera = alert.getString("camera"),
            title = labels.map(::objectName).distinct().joinToString(", ").ifEmpty { if (french) "Alerte" else "Alert" },
            start = alert.getDouble("start_time"),
            end = alert.end(),
            hasClip = true,
            thumbnail = alert.getString("thumb_path").removePrefix(MEDIA),
            labels = labels,
            isAlert = alert.isAlert(),
            unseen = alert.unseen(),
        )
    }

    @Throws(JSONException::class)
    fun activity(json: String): Activity {
        val all = objects(json)
        return Activity(all.size, all.count { it.isAlert() }, all.filter { it.unseen() }.map { it.getString("id") })
    }

    /** Lit la réponse de `/api/exports` : les enregistrements gardés. Leur durée n'est pas connue. */
    @Throws(JSONException::class)
    fun kept(json: String): List<Event> = objects(json).map { export ->
        val start = export.optDouble("date", 0.0)
        val ready = !export.optBoolean("in_progress")
        Event(
            id = export.getString("id"),
            camera = export.getString("camera"),
            title = export.text("name") ?: prettyName(export.getString("camera")),
            start = start,
            end = if (ready) start else null,
            hasClip = ready,
            thumbnail = export.optString("thumb_path").removePrefix(MEDIA),
            video = export.getString("video_path").removePrefix(MEDIA),
        )
    }

    private const val MEDIA = "/media/frigate/"

    private fun objects(json: String): List<JSONObject> {
        val array = JSONArray(json)
        return (0 until array.length()).map(array::getJSONObject)
    }

    private fun JSONObject.isAlert() = optString("severity") == "alert"
    private fun JSONObject.unseen() = isAlert() && !optBoolean("has_been_reviewed", true)
    private fun JSONObject.end() = if (isNull("end_time")) null else getDouble("end_time")

    /** « Voiture » pour `car`. En anglais, les noms de Frigate conviennent déjà. */
    fun objectName(id: String) = LABELS[id].takeIf { french } ?: prettyName(id)

    private val LABELS = mapOf(
        "person" to "Personne",
        "face" to "Visage",
        "bicycle" to "Vélo",
        "car" to "Voiture",
        "motorcycle" to "Moto",
        "bus" to "Bus",
        "truck" to "Camion",
        "train" to "Train",
        "boat" to "Bateau",
        "license_plate" to "Plaque",
        "package" to "Colis",
        "bird" to "Oiseau",
        "cat" to "Chat",
        "dog" to "Chien",
        "horse" to "Cheval",
        "sheep" to "Mouton",
        "cow" to "Vache",
        "bear" to "Ours",
        "deer" to "Cerf",
        "fox" to "Renard",
        "rabbit" to "Lapin",
        "squirrel" to "Écureuil",
        "raccoon" to "Raton laveur",
        "bark" to "Aboiement",
        "speech" to "Voix",
        "scream" to "Cri",
        "yell" to "Cri",
        "fire_alarm" to "Alarme incendie",
    )
}

/** Les exemples sont en français ; en anglais : « Today 14:32 », « Mon 21 Dec 08:05 », « 12 min ago ». */
object EventTime {
    /** « Aujourd'hui 14:32 », « Hier 08:05 », sinon « lun. 21 déc. 08:05 ». */
    fun day(seconds: Double, now: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault()): String =
        date(seconds, now, zone) + " " + format("HH:mm", seconds, zone)

    /** « Aujourd'hui », « Hier », sinon « lun. 21 déc. ». */
    fun date(seconds: Double, now: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault()): String = when (seconds) {
        in Day.ago(0, now / 1000.0, zone) -> if (french) "Aujourd'hui" else "Today"
        in Day.ago(1, now / 1000.0, zone) -> if (french) "Hier" else "Yesterday"
        else -> format("EEE d MMM", seconds, zone)
    }

    /** « 21/12/2026 08:05 », pour un nom qui reste juste avec le temps. En anglais, l'ordre jour-mois serait ambigu. */
    fun stamp(seconds: Double, zone: TimeZone = TimeZone.getDefault()): String =
        format(if (french) "dd/MM/yyyy HH:mm" else "yyyy-MM-dd HH:mm", seconds, zone)

    private fun format(pattern: String, seconds: Double, zone: TimeZone) =
        SimpleDateFormat(pattern, if (french) Locale.FRENCH else Locale.ENGLISH).also { it.timeZone = zone }.format(Date((seconds * 1000).toLong()))

    /** Comme [day], avec les secondes. */
    fun precise(seconds: Double, now: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault()) =
        day(seconds, now, zone) + String.format(Locale.ROOT, ":%02d", seconds.toLong() % 60)

    /** « il y a 40 s », « il y a 12 min », « il y a 3 h 05 ». */
    fun ago(seconds: Double, now: Long = System.currentTimeMillis()): String {
        val gap = (now / 1000 - seconds.toLong()).coerceAtLeast(0)
        val text = when {
            gap < 60 -> "$gap s"
            gap < 3600 -> "${gap / 60} min"
            else -> String.format(Locale.ROOT, "%d h %02d", gap / 3600, gap / 60 % 60)
        }
        return if (french) "il y a $text" else "$text ago"
    }

    /** « 8 s », « 2 min 05 », null si l'événement est en cours, ou vide si elle n'est pas connue. */
    fun duration(event: Event): String? {
        if (event.video != null) return if (event.end == null) null else ""
        val seconds = ((event.end ?: return null) - event.start).toLong().coerceAtLeast(1)
        return if (seconds < 60) "$seconds s" else String.format(Locale.ROOT, "%d min %02d", seconds / 60, seconds % 60)
    }
}

/**
 * Remplace les événements récents par ceux que Frigate vient de renvoyer, sans perdre les plus
 * anciens déjà chargés, sauf si trop d'événements ont eu lieu entre-temps pour recoller les deux.
 */
fun mergeEvents(known: List<Event>, recent: List<Event>): List<Event> {
    val ids = recent.mapTo(HashSet()) { it.id }
    if (known.none { it.id in ids }) return recent
    return recent + known.filter { it.id !in ids && it.start < recent.last().start }
}

private val french get() = Language.current == Language.FRENCH

internal fun prettyName(id: String) = id.replace('_', ' ').trim().replaceFirstChar { it.uppercase() }

internal fun JSONObject.text(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

internal fun JSONObject?.strings(key: String): List<String> {
    val array = this?.optJSONArray(key) ?: return emptyList()
    return (0 until array.length()).map(array::getString)
}
