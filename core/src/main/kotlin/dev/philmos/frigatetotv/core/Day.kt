package dev.philmos.frigatetotv.core

import java.util.Calendar
import java.util.TimeZone

/** Une journée locale, en secondes depuis 1970. Elle dure 23 ou 25 heures aux changements d'heure. */
data class Day(val start: Double, val end: Double) {
    operator fun contains(time: Double) = time >= start && time < end

    /** Place d'une heure dans la journée, de 0 à 1. */
    fun fraction(time: Double) = ((time - start) / (end - start)).coerceIn(0.0, 1.0).toFloat()

    fun hour(hour: Int, zone: TimeZone = TimeZone.getDefault()): Double =
        midnight(start, zone).apply { set(Calendar.HOUR_OF_DAY, hour) }.seconds()

    companion object {
        fun of(time: Double, zone: TimeZone = TimeZone.getDefault()): Day = from(midnight(time, zone))

        /** La journée d'il y a [days] jours : 0 pour aujourd'hui. */
        fun ago(days: Int, now: Double = System.currentTimeMillis() / 1000.0, zone: TimeZone = TimeZone.getDefault()): Day =
            from(midnight(now, zone).apply { add(Calendar.DAY_OF_YEAR, -days) })

        private fun from(midnight: Calendar): Day {
            val start = midnight.seconds()
            midnight.add(Calendar.DAY_OF_YEAR, 1)
            return Day(start, midnight.seconds())
        }

        private fun midnight(time: Double, zone: TimeZone) = Calendar.getInstance(zone).apply {
            timeInMillis = (time * 1000).toLong()
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        private fun Calendar.seconds() = timeInMillis / 1000.0
    }
}
