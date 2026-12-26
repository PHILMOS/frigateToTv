package dev.philmos.frigatetotv

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout

/** Vignette toujours au format 16:9, quelle que soit la largeur de la colonne. */
class TileLayout(context: Context, attrs: AttributeSet?) : FrameLayout(context, attrs) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val height = MeasureSpec.getSize(widthMeasureSpec) * 9 / 16
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
    }
}
