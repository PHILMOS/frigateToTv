package dev.philmos.frigatetotv.core

import org.json.JSONArray
import org.json.JSONException

/** Un morceau d'enregistrement continu. Les heures sont en secondes depuis 1970. */
data class Recording(val start: Double, val end: Double)

/**
 * Fait correspondre la position dans la vidéo et l'heure réelle. Frigate colle les morceaux bout à
 * bout : quand il en manque, la vidéo saute l'interruption mais pas l'horloge.
 */
class Timeline(private val recordings: List<Recording>) {
    val start = recordings.first().start
    val end = recordings.last().end

    fun timeAt(positionMs: Long): Double {
        var left = positionMs / 1000.0
        for (part in recordings) {
            val length = part.end - part.start
            if (left < length) return part.start + left
            left -= length
        }
        return end
    }

    fun positionAt(time: Double): Long {
        var before = 0.0
        for (part in recordings) {
            if (time < part.end) return ((before + (time - part.start).coerceAtLeast(0.0)) * 1000).toLong()
            before += part.end - part.start
        }
        return (before * 1000).toLong()
    }

    companion object {
        /** Lit la réponse de `/api/<caméra>/recordings`. */
        @Throws(JSONException::class)
        fun parse(json: String): List<Recording> {
            val array = JSONArray(json)
            return (0 until array.length()).map(array::getJSONObject)
                .map { Recording(it.getDouble("start_time"), it.getDouble("end_time")) }
                .filter { it.end - it.start >= SHORTEST_S }
                .sortedBy { it.start }
        }

        /**
         * L'heure enregistrée la plus proche de [time], en franchissant une interruption dans le sens du
         * déplacement. Null s'il n'y a rien de ce côté.
         */
        fun snap(recordings: List<Recording>, time: Double, forward: Boolean): Double? = when {
            recordings.any { time >= it.start && time < it.end } -> time
            forward -> recordings.firstOrNull { it.start > time }?.start
            else -> recordings.lastOrNull { it.end <= time }?.let { maxOf(it.start, it.end - BEFORE_END_S) }
        }

        private const val SHORTEST_S = 0.1
        private const val BEFORE_END_S = 5
    }
}
