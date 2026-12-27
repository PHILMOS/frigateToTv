package dev.philmos.frigatetotv

import android.view.Gravity
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import dev.philmos.frigatetotv.core.ZoomAxis
import kotlin.math.roundToInt

/**
 * Agrandit une vidéo en plein écran : les flèches déplacent l'image, OK change l'agrandissement et retour
 * revient à l'image entière. [image] est l'image fixe qui remplace parfois la vidéo.
 */
class ZoomControl(activity: ComponentActivity, private val root: View, private val video: SurfaceView, private val image: View? = null) {
    private val hint: TextView = activity.findViewById(R.id.zoom_hint)
    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = stop()
    }
    private var level = 1
    private var x = ZoomAxis()
    private var y = ZoomAxis()
    /** Largeur sur hauteur de la vidéo, ou null tant qu'elle n'est pas connue. */
    private var ratio: Float? = null

    val active get() = level > 1

    init {
        activity.onBackPressedDispatcher.addCallback(activity, back)
    }

    fun videoSize(width: Int, height: Int, pixelRatio: Float) {
        ratio = width * pixelRatio / height
        apply()
    }

    fun start() {
        level = 2
        x = ZoomAxis()
        y = ZoomAxis()
        back.isEnabled = true
        apply()
        showHint()
    }

    fun stop() {
        if (!active) return
        level = 1
        back.isEnabled = false
        apply()
        hint.removeCallbacks(hideHint)
        hint.visibility = View.GONE
    }

    /** Renvoie vrai si la touche sert au zoom. */
    fun onKey(event: KeyEvent): Boolean {
        if (!active) return false
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> x = x.moved(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> x = x.moved(1)
            KeyEvent.KEYCODE_DPAD_UP -> y = y.moved(-1)
            KeyEvent.KEYCODE_DPAD_DOWN -> y = y.moved(1)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER ->
                if (event.repeatCount == 0) level = if (level == MAX) 2 else level + 1
            else -> return false
        }
        apply()
        showHint()
        return true
    }

    private fun apply() {
        val frameWidth = root.width.toDouble()
        val frameHeight = root.height.toDouble()
        if (frameWidth == 0.0 || frameHeight == 0.0) return
        val ratio = ratio?.toDouble() ?: (frameWidth / frameHeight)
        val width = minOf(frameWidth, frameHeight * ratio) * level
        val height = width / ratio
        x = x.resized(frameWidth, width)
        y = y.resized(frameHeight, height)
        // Une vraie taille plutôt qu'une échelle : c'est ce que les télévisions gèrent le mieux pour une vidéo.
        video.layoutParams = FrameLayout.LayoutParams(width.roundToInt(), height.roundToInt(), Gravity.CENTER)
        video.translationX = x.offset(width).toFloat()
        video.translationY = y.offset(height).toFloat()
        image?.let {
            it.scaleX = level.toFloat()
            it.scaleY = level.toFloat()
            it.translationX = video.translationX
            it.translationY = video.translationY
        }
    }

    private val hideHint = Runnable { hint.visibility = View.GONE }

    private fun showHint() {
        hint.text = hint.context.getString(R.string.zoom_hint, level)
        hint.visibility = View.VISIBLE
        hint.removeCallbacks(hideHint)
        hint.postDelayed(hideHint, HINT_MS)
    }

    private companion object {
        const val MAX = 4
        const val HINT_MS = 5_000L
    }
}
