package dev.philmos.frigatetotv

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import dev.philmos.frigatetotv.core.DaySummary

/** Une ligne de 24 cases, d'autant plus claires qu'il s'est passé de choses, ou les heures au-dessus du tableau. */
class HoursView(context: Context, attributes: AttributeSet?) : View(context, attributes) {
    private var counts: List<Int>? = null
    private var busiest = 0
    private var last = DaySummary.HOURS - 1

    /** Heure choisie, ou null pour la journée entière. */
    var hour: Int? = null
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private val unit = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * unit
        color = context.getColor(R.color.text)
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 13 * unit
    }

    /** [busiest] donne la case la plus claire ; 0 laisse les nombres sans couleur. Rien après l'heure [last]. */
    fun show(counts: List<Int>, busiest: Int, last: Int) {
        this.counts = counts
        this.busiest = busiest
        this.last = last
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val counts = counts
        val cell = width / DaySummary.HOURS.toFloat()
        val middle = height / 2f - (text.ascent() + text.descent()) / 2
        for (hour in 0 until DaySummary.HOURS) {
            val left = hour * cell
            val count = counts?.get(hour) ?: 0
            val level = if (count == 0 || busiest == 0) 0 else (count * LEVELS.size + busiest - 1) / busiest
            if (counts != null && hour <= last) {
                fill.color = context.getColor(if (level == 0) R.color.surface else LEVELS[level - 1])
                canvas.drawRect(left + unit, unit, left + cell - unit, height - unit, fill)
            }
            val label = if (counts == null) "$hour" else if (count > 0) "$count" else null
            text.color = context.getColor(if (counts == null) R.color.text_dim else if (level > 2) R.color.on_focus else R.color.text)
            if (label != null) canvas.drawText(label, left + cell / 2, middle, text)
            if (hour == this.hour) canvas.drawRect(left + unit, unit, left + cell - unit, height - unit, frame)
        }
    }

    private companion object {
        val LEVELS = listOf(R.color.level_1, R.color.level_2, R.color.level_3, R.color.focus)
    }
}
