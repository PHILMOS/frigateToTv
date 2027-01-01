package dev.philmos.frigatetotv

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import dev.philmos.frigatetotv.core.Event
import dev.philmos.frigatetotv.core.EventTime
import dev.philmos.frigatetotv.core.Motion
import kotlin.math.ceil

/**
 * La frise qui défile sous l'heure de la lecture, toujours au milieu : les heures, le mouvement en barres, puis les
 * alertes en couleur et les détections en gris.
 */
class TimelineView(context: Context, attributes: AttributeSet?) : View(context, attributes) {
    var time = 0.0
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** Durée visible, en secondes. */
    var span = HOUR_S
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** Les alertes en dernier, pour être dessinées par-dessus les détections. */
    var activities: List<Event> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    var motion: List<Motion> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    private val unit = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hours = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.text_dim)
        textAlign = Paint.Align.CENTER
        textSize = 13 * unit
    }

    override fun onDraw(canvas: Canvas) {
        val now = System.currentTimeMillis() / 1000.0
        val first = time - span / 2
        val last = time + span / 2
        fun x(time: Double) = ((time - first) / span * width).toFloat()
        val top = 20 * unit
        val bottom = height - 4 * unit
        val band = bottom - 12 * unit

        paint.color = context.getColor(R.color.surface)
        canvas.drawRect(0f, top, x(now).coerceIn(0f, width.toFloat()), bottom, paint)

        val step = if (span > HOUR_S) 1800 else 600
        var tick = ceil(first / step) * step
        while (tick <= last) {
            paint.color = context.getColor(R.color.detection)
            canvas.drawRect(x(tick) - unit / 2, top - 4 * unit, x(tick) + unit / 2, band, paint)
            canvas.drawText(EventTime.hour(tick), x(tick), top - 7 * unit, hours)
            tick += step
        }

        val visible = activities.filter { it.start < last && (it.end ?: now) > first }
        val alerts = visible.filter { it.isAlert }
        for (moment in motion) {
            val end = moment.start + Motion.SCALE_S
            if (end < first || moment.start > last) continue
            val alert = alerts.any { it.start < end && (it.end ?: now) > moment.start }
            paint.color = context.getColor(if (alert) R.color.level_3 else R.color.text_dim)
            val from = x(moment.start)
            val tall = maxOf(moment.level / 100 * (band - top - 4 * unit), unit)
            canvas.drawRect(from, band - 2 * unit - tall, maxOf(x(end) - unit, from + unit), band - 2 * unit, paint)
        }
        for (activity in visible) {
            paint.color = context.getColor(if (activity.isAlert) R.color.focus else R.color.detection)
            val from = x(activity.start)
            canvas.drawRect(from, band, maxOf(x(activity.end ?: now), from + 3 * unit), bottom, paint)
        }

        paint.color = context.getColor(R.color.text)
        canvas.drawRect(width / 2f - 1.5f * unit, top - 4 * unit, width / 2f + 1.5f * unit, height.toFloat(), paint)
    }

    companion object {
        const val HOUR_S = 3600.0
    }
}
