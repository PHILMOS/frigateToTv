package dev.philmos.frigatetotv

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.Event

/**
 * Le bandeau d'une alerte : OK ouvre la caméra, retour le ferme, et les autres touches ne sont pas
 * touchées. Il ne prend jamais le focus. [attach] et [detach] le posent dans la bonne fenêtre.
 */
class AlertBanner(
    private val context: Context,
    private val attach: (View) -> Unit,
    private val detach: (View) -> Unit,
) {
    @SuppressLint("InflateParams")
    private val view = LayoutInflater.from(context).inflate(R.layout.banner_alert, null)
    private val handler = Handler(Looper.getMainLooper())
    private var camera: Camera? = null
    private var shownAt = 0L
    private var heldKey: Int? = null

    /** Vrai tant que le bandeau doit recevoir les touches. */
    val needsKeys get() = camera != null || heldKey != null

    fun show(camera: Camera, alert: Event, picture: Bitmap?) {
        view.findViewById<ImageView>(R.id.image).setImageBitmap(picture)
        view.findViewById<TextView>(R.id.title).text = camera.name
        view.findViewById<TextView>(R.id.label).text = alert.title
        if (this.camera == null) attach(view)
        this.camera = camera
        shownAt = SystemClock.uptimeMillis()
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed(::hide, SHOW_MS)
    }

    fun hide() {
        handler.removeCallbacksAndMessages(null)
        if (camera == null) return
        camera = null
        detach(view)
    }

    /** Renvoie vrai si la touche est pour le bandeau. */
    fun onKey(event: KeyEvent): Boolean {
        // La fin d'un appui déjà pris ne doit pas arriver à l'application du dessous.
        if (event.keyCode == heldKey && (event.action == KeyEvent.ACTION_UP || event.repeatCount > 0)) {
            if (event.action == KeyEvent.ACTION_UP) heldKey = null
            return true
        }
        val camera = camera ?: return false
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return false
        // Un appui fait au moment où le bandeau surgit visait autre chose.
        if (SystemClock.uptimeMillis() - shownAt < GRACE_MS) return false
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> context.startActivity(PlayerActivity.intent(context, camera.id))
            KeyEvent.KEYCODE_BACK -> Unit
            else -> return false
        }
        heldKey = event.keyCode
        hide()
        return true
    }

    private companion object {
        const val SHOW_MS = 12_000L
        const val GRACE_MS = 1_000L
    }
}
