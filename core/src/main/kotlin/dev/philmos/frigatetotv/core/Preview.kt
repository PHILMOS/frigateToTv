package dev.philmos.frigatetotv.core

import org.json.JSONArray
import org.json.JSONException

/**
 * Une petite vidéo d'aperçu, d'une heure au plus, ou une image seule quand [end] égale [start] : Frigate ne fait
 * la vidéo qu'à la fin de l'heure. [path] part de l'adresse de Frigate.
 */
data class Preview(val start: Double, val end: Double, val path: String) {
    companion object {
        /** Lit la réponse de `/api/preview/<caméra>/start/<début>/end/<fin>`. */
        @Throws(JSONException::class)
        fun clips(json: String): List<Preview> {
            val array = JSONArray(json)
            return (0 until array.length()).map(array::getJSONObject)
                .map { Preview(it.getDouble("start"), it.getDouble("end"), it.getString("src").removePrefix("/")) }
        }

        /** Lit les noms donnés par `.../frames`, par exemple `preview_jardin-1798836000.5.webp`. */
        @Throws(JSONException::class)
        fun frames(json: String): List<Preview> {
            val array = JSONArray(json)
            return (0 until array.length()).map(array::getString).mapNotNull { name ->
                val time = name.substringAfterLast('-').substringBeforeLast('.').toDoubleOrNull() ?: return@mapNotNull null
                Preview(time, time, "api/preview/$name/thumbnail.webp")
            }.sortedBy { it.start }
        }

        /** L'image à montrer pour [time] : la dernière prise avant. Frigate en garde au moins deux par minute. */
        fun frameAt(frames: List<Preview>, time: Double): Preview? =
            (frames.lastOrNull { it.start <= time } ?: frames.firstOrNull())?.takeIf { Math.abs(it.start - time) < FRAME_GAP_S }

        private const val FRAME_GAP_S = 90
    }
}
