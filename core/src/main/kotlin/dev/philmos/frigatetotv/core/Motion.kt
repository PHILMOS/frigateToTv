package dev.philmos.frigatetotv.core

import org.json.JSONArray
import org.json.JSONException

/** Le mouvement vu pendant [SCALE_S] secondes, de 0 à 100 : Frigate compare chaque moment au reste de son heure. */
data class Motion(val start: Double, val level: Float) {
    companion object {
        const val SCALE_S = 30

        /** Lit la réponse de `/api/review/activity/motion`, sans les moments calmes. */
        @Throws(JSONException::class)
        fun parse(json: String): List<Motion> {
            val array = JSONArray(json)
            return (0 until array.length()).map(array::getJSONObject)
                .map { Motion(it.getDouble("start_time"), it.optDouble("motion", 0.0).toFloat()) }
                .filter { it.level > 0 }
        }
    }
}
