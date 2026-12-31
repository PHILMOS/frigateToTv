package dev.philmos.frigatetotv

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.Event

/** Un écran sur lequel les alertes peuvent apparaître. */
abstract class AlertActivity : LocalizedActivity(), AlertHost {
    private val banner by lazy {
        AlertBanner(
            this,
            { addContentView(it, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.END)) },
            { (it.parent as? ViewGroup)?.removeView(it) },
        )
    }

    /** Vrai si une alerte peut prendre la place de cet écran, quand ce réglage est actif. */
    protected open val givesWay get() = false

    /** Quelqu'un qui se sert de la télécommande garde son écran : le bandeau lui suffit. */
    private val inUse get() = app.alerts.lastKey?.let { SystemClock.uptimeMillis() - it < IN_USE_MS } ?: false

    override fun showAlert(camera: Camera, alert: Event, picture: Bitmap?) {
        if (app.alertOpenSeconds > 0 && givesWay && !inUse) visit(camera, alert) else banner.show(camera, alert, picture)
    }

    /** Montre la caméra d'une alerte pour un moment. */
    protected open fun visit(camera: Camera, alert: Event) {
        banner.hide()
        startActivity(PlayerActivity.visit(this, camera, alert))
    }

    override fun onResume() {
        super.onResume()
        app.alerts.screen = this
    }

    override fun onPause() {
        super.onPause()
        banner.hide()
        if (app.alerts.screen === this) app.alerts.screen = null
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        app.alerts.lastKey = SystemClock.uptimeMillis()
        return banner.onKey(event) || super.dispatchKeyEvent(event)
    }

    private companion object {
        const val IN_USE_MS = 5_000L
    }
}
