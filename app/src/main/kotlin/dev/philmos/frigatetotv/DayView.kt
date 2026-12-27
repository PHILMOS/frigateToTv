package dev.philmos.frigatetotv

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import dev.philmos.frigatetotv.core.Day
import dev.philmos.frigatetotv.core.Event

/** Une journée en une ligne : les détections en gris, les alertes en couleur, et l'heure de la lecture. */
class DayView(context: Context, attributes: AttributeSet?) : View(context, attributes) {
    var day: Day? = null
        private set
    var activities: List<Event> = emptyList()
        private set
    var time = 0.0
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private val unit = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hours = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.text_dim)
        textSize = 13 * unit
    }

    fun show(day: Day, activities: List<Event>) {
        this.day = day
        // Les alertes sont dessinées par-dessus les détections.
        this.activities = activities.sortedBy { it.isAlert }
        invalidate()
    }

    /** Ce qui se passe à cette heure, une alerte de préférence. */
    fun activityAt(time: Double): Event? =
        activities.lastOrNull { time >= it.start && time <= (it.end ?: Double.MAX_VALUE) }

    override fun onDraw(canvas: Canvas) {
        val day = day ?: return
        val top = 4 * unit
        val bottom = 22 * unit
        fun x(time: Double) = day.fraction(time) * width

        paint.color = context.getColor(R.color.surface)
        canvas.drawRect(0f, top, x(System.currentTimeMillis() / 1000.0), bottom, paint)
        for (activity in activities) {
            paint.color = context.getColor(if (activity.isAlert) R.color.focus else R.color.detection)
            val from = x(activity.start)
            val to = x(activity.end ?: (System.currentTimeMillis() / 1000.0))
            canvas.drawRect(from, top, maxOf(to, from + 3 * unit), bottom, paint)
        }
        for (hour in 0..21 step 3) canvas.drawText("$hour h", x(day.hour(hour)), height - 4 * unit, hours)

        paint.color = context.getColor(R.color.text)
        val now = x(time)
        canvas.drawRect(now - 1.5f * unit, 0f, now + 1.5f * unit, bottom + 4 * unit, paint)
    }
}
