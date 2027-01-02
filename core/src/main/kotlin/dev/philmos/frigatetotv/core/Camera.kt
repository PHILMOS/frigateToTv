package dev.philmos.frigatetotv.core

import org.json.JSONException
import org.json.JSONObject

/** Un flux go2rtc proposé pour une caméra, par exemple « Principal » → « jardin_main ». */
data class LiveStream(val label: String, val source: String)

data class Camera(
    val id: String,
    val name: String,
    val detectHeight: Int,
    /** Vide si la caméra n'est pas déclarée dans go2rtc : seules les images sont alors disponibles. */
    val streams: List<LiveStream>,
    /** Objets et sons que Frigate suit sur cette caméra, par exemple `person`. */
    val objects: List<String> = emptyList(),
    /** L'état du moment, et non celui du fichier de configuration. */
    val detecting: Boolean = true,
    val recording: Boolean = true,
    /** Faux si l'enregistrement n'est pas prévu dans la configuration : Frigate refuse alors de le mettre en marche. */
    val canRecord: Boolean = true,
) {
    /** Le flux le plus léger, pour une petite image ou plusieurs vidéos à la fois. */
    val lightStream: LiveStream?
        get() = streams.find { LIGHT.containsMatchIn(it.label) || LIGHT.containsMatchIn(it.source) } ?: streams.lastOrNull()

    private companion object {
        val LIGHT = Regex("sub|second|low|bas|sd", RegexOption.IGNORE_CASE)
    }
}

object CameraParser {
    /** Lit la réponse de `/api/config`. Aucune limite sur le nombre de caméras. */
    @Throws(JSONException::class)
    fun parse(configJson: String): List<Camera> {
        val config = JSONObject(configJson)
        val cameras = config.getJSONObject("cameras")
        val restreams = config.optJSONObject("go2rtc")?.optJSONObject("streams")

        return cameras.keys().asSequence().toList()
            .map { it to cameras.getJSONObject(it) }
            .filter { (_, json) ->
                json.optBoolean("enabled", true) &&
                    json.optJSONObject("ui")?.optBoolean("dashboard", true) != false
            }
            .sortedBy { (_, json) -> json.optJSONObject("ui")?.optInt("order", 0) ?: 0 }
            .map { (id, json) ->
                Camera(
                    id = id,
                    name = json.text("friendly_name") ?: prettyName(id),
                    detectHeight = json.optJSONObject("detect")?.optInt("height", 0) ?: 0,
                    streams = streams(id, json, restreams),
                    objects = json.optJSONObject("objects").strings("track") +
                        json.optJSONObject("audio")?.takeIf { it.optBoolean("enabled") }.strings("listen"),
                    detecting = json.optJSONObject("detect")?.optBoolean("enabled", true) ?: true,
                    recording = json.optJSONObject("record")?.optBoolean("enabled", true) ?: true,
                    canRecord = json.optJSONObject("record")?.optBoolean("enabled_in_config", true) ?: true,
                )
            }
    }

    private fun streams(id: String, camera: JSONObject, restreams: JSONObject?): List<LiveStream> {
        if (restreams == null) return emptyList()
        val declared = camera.optJSONObject("live")?.optJSONObject("streams")
        val named = declared?.keys()?.asSequence()?.toList().orEmpty()
            .mapNotNull { label -> declared?.text(label)?.let { LiveStream(label, it) } }
            .filter { restreams.has(it.source) }
        if (named.isNotEmpty()) return named
        return if (restreams.has(id)) listOf(LiveStream(prettyName(id), id)) else emptyList()
    }
}
