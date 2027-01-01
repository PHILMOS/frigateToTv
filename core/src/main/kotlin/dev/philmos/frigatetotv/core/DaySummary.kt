package dev.philmos.frigatetotv.core

import java.util.Calendar
import java.util.TimeZone

/** Les alertes d'une journée, de la plus ancienne à la plus récente, à compter par caméra et par heure. */
class DaySummary(val day: Day, cameras: List<Camera>, alerts: List<Event>, private val zone: TimeZone = TimeZone.getDefault()) {
    private val ids = cameras.mapTo(HashSet()) { it.id }

    // Frigate renvoie aussi les alertes commencées la veille et encore en cours à minuit.
    val alerts = alerts.filter { it.start in day && it.camera in ids }.sortedBy { it.start }

    /** Les alertes d'une caméra, ou de toutes si elle vaut null, pour une heure de 0 à 23 ou pour la journée. */
    fun alerts(camera: String?, hour: Int? = null): List<Event> =
        alerts.filter { (camera == null || it.camera == camera) && (hour == null || hourOf(it) == hour) }

    /** Le nombre d'alertes de chacune des 24 heures. L'heure doublée en automne compte pour une. */
    fun hours(camera: String?): List<Int> {
        val counts = IntArray(HOURS)
        for (alert in alerts(camera)) counts[hourOf(alert)]++
        return counts.toList()
    }

    /** Le plus grand nombre d'alertes d'une caméra en une heure. */
    val busiest: Int = ids.maxOfOrNull { hours(it).max() } ?: 0

    /** Les objets et les sons reconnus, du plus fréquent au plus rare, avec leur nombre d'alertes. */
    fun objects(): List<Pair<String, Int>> = alerts.flatMap { it.labels.map(EventParser::objectName).distinct() }
        .groupingBy { it }.eachCount().toList().sortedByDescending { it.second }

    private fun hourOf(alert: Event) =
        Calendar.getInstance(zone).apply { timeInMillis = (alert.start * 1000).toLong() }[Calendar.HOUR_OF_DAY]

    companion object {
        const val HOURS = 24

        /** La prochaine heure où il s'est passé quelque chose ; null, la journée entière, vient avant la première. */
        fun nextHour(hours: List<Int>, from: Int?, forward: Boolean): Int? =
            if (forward) ((from ?: -1) + 1 until hours.size).firstOrNull { hours[it] > 0 } ?: from
            else from?.let { (it - 1 downTo 0).firstOrNull { hour -> hours[hour] > 0 } }
    }
}
