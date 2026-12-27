package dev.philmos.frigatetotv

import android.graphics.Bitmap
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.Event

/** Un écran sur lequel les alertes peuvent apparaître. */
abstract class AlertActivity : ComponentActivity(), AlertHost {
    private val banner by lazy {
        AlertBanner(
            this,
            { addContentView(it, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.END)) },
            { (it.parent as? ViewGroup)?.removeView(it) },
        )
    }

    override fun showAlert(camera: Camera, alert: Event, picture: Bitmap?) = banner.show(camera, alert, picture)

    override fun onResume() {
        super.onResume()
        app.alerts.screen = this
        // L'application reprend l'écran : la petite fenêtre n'a plus lieu d'être.
        app.alerts.service?.closeMini()
    }

    override fun onPause() {
        super.onPause()
        banner.hide()
        if (app.alerts.screen === this) app.alerts.screen = null
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean = banner.onKey(event) || super.dispatchKeyEvent(event)
}
