package dev.philmos.frigatetotv.core

import org.json.JSONException
import org.json.JSONObject

enum class CameraState { WORKING, OFFLINE, STARTING, UNKNOWN }

/** Espace d'un disque, en Go. */
data class Disk(val total: Double, val used: Double, val free: Double)

/** Ce que Frigate dit de lui-même. Une valeur qu'il ne donne pas vaut null. */
data class SystemStatus(
    /** Images reçues par seconde, par caméra. */
    val rates: Map<String, Double>,
    /** Disque des enregistrements. */
    val disk: Disk?,
    /** Part utilisée du processeur, de la mémoire et de chaque carte graphique, en pour cent. */
    val cpu: Double?,
    val memory: Double?,
    val gpus: List<Double>,
    /** Temps de chaque détecteur pour analyser une image, en millisecondes. */
    val detectors: List<Double>,
    /** Secondes depuis le démarrage de Frigate. */
    val uptime: Long?,
    val version: String?,
) {
    /** Comme la page « Système » de Frigate, ne s'inquiète pas d'une caméra muette juste après le démarrage. */
    fun state(camera: String): CameraState {
        val rate = rates[camera] ?: return CameraState.UNKNOWN
        return when {
            rate > 0 -> CameraState.WORKING
            uptime != null && uptime < STARTING_S -> CameraState.STARTING
            else -> CameraState.OFFLINE
        }
    }

    companion object {
        private const val STARTING_S = 120
        private const val RECORDINGS = "/media/frigate/recordings"

        /** Lit la réponse de `/api/stats`. */
        @Throws(JSONException::class)
        fun parse(json: String): SystemStatus {
            val stats = JSONObject(json)
            val service = stats.optJSONObject("service")
            val system = stats.optJSONObject("cpu_usages")?.optJSONObject("frigate.full_system")
            return SystemStatus(
                rates = stats.children("cameras").mapNotNull { (id, camera) -> camera.number("camera_fps")?.let { id to it } }.toMap(),
                disk = service?.optJSONObject("storage")?.optJSONObject(RECORDINGS)?.let(::disk),
                cpu = system?.number("cpu"),
                memory = system?.number("mem"),
                gpus = stats.children("gpu_usages").mapNotNull { (_, gpu) -> gpu.number("gpu") },
                detectors = stats.children("detectors").mapNotNull { (_, detector) -> detector.number("inference_speed") },
                uptime = service?.number("uptime")?.toLong(),
                version = service?.text("version"),
            )
        }

        private fun disk(json: JSONObject): Disk? {
            val total = json.number("total")?.takeIf { it > 0 } ?: return null
            return Disk(total / 1024, (json.number("used") ?: return null) / 1024, (json.number("free") ?: return null) / 1024)
        }

        private fun JSONObject.children(key: String): List<Pair<String, JSONObject>> {
            val parent = optJSONObject(key) ?: return emptyList()
            return parent.keys().asSequence().toList().sorted().mapNotNull { id -> parent.optJSONObject(id)?.let { id to it } }
        }

        /** Frigate donne tantôt 12.5, tantôt « 12.5 » ou « 12.5% », et « -% » ou rien quand il ne sait pas. */
        private fun JSONObject.number(key: String): Double? =
            text(key)?.removeSuffix("%")?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }
    }
}
