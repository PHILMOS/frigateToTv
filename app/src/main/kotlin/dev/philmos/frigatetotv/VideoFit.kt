package dev.philmos.frigatetotv

import android.view.Gravity
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import kotlin.math.roundToInt

/** Centre la vidéo dans [frame] au plus grand, sans la déformer. */
fun SurfaceView.fitIn(frame: View, width: Int, height: Int, pixelRatio: Float) {
    val ratio = width * pixelRatio / height
    val fitWidth = minOf(frame.width.toFloat(), frame.height * ratio)
    layoutParams = FrameLayout.LayoutParams(fitWidth.roundToInt(), (fitWidth / ratio).roundToInt(), Gravity.CENTER)
}
