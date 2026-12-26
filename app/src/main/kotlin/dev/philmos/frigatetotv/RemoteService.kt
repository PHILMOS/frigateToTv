package dev.philmos.frigatetotv

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.accessibility.AccessibilityEvent
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.Event
import dev.philmos.frigatetotv.core.FrigateClient
import dev.philmos.frigatetotv.core.RemoteKey

/**
 * Service d'accessibilité facultatif. C'est le seul moyen, sur Android, de réagir à une touche de la
 * télécommande et d'afficher une alerte ou une caméra quand une autre application est à l'écran. Il n'a pas accès au
 * contenu de l'écran, et ne filtre les touches que lorsqu'il en a besoin.
 */
class RemoteService : AccessibilityService(), AlertHost {
    private val banner by lazy {
        val windows = getSystemService(WindowManager::class.java)
        AlertBanner(
            ContextThemeWrapper(this, R.style.AppTheme),
            { windows.addView(it, bannerPosition()) },
            {
                windows.removeView(it)
                updateKeys()
            },
        )
    }
    private var heldKey: RemoteKey? = null
    private var mini: LivePane? = null
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = closeMini()
    }

    override val watchedCamera get() = mini?.camera?.id

    /** Reçoit la prochaine touche, pendant que l'on choisit celle qui ouvre l'application. */
    var learn: ((RemoteKey) -> Unit)? = null
        set(value) {
            field = value
            updateKeys()
        }

    override fun onServiceConnected() {
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
        app.alerts.service = this
        updateKeys()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        banner.hide()
        closeMini()
        unregisterReceiver(screenOff)
        if (app.alerts.service === this) app.alerts.service = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun showAlert(camera: Camera, alert: Event, picture: Bitmap?) {
        banner.show(camera, alert, picture)
        updateKeys()
    }

    /** Garde une caméra dans un coin de l'écran, jusqu'au retour dans l'application ou à la mise en veille. */
    fun openMini(client: FrigateClient, camera: Camera) {
        closeMini()
        val context = ContextThemeWrapper(this, R.style.AppTheme)
        val view = LayoutInflater.from(context).inflate(R.layout.mini_window, null)
        getSystemService(WindowManager::class.java).addView(view, bannerPosition().apply {
            gravity = Gravity.BOTTOM or Gravity.END
            width = resources.getDimensionPixelSize(R.dimen.mini_width)
            height = width * 9 / 16
            x = resources.getDimensionPixelSize(R.dimen.mini_margin)
            y = x
        })
        mini = LivePane(context, app.scope, view).also { it.play(client, camera) }
    }

    fun closeMini() {
        val pane = mini ?: return
        mini = null
        pane.stop()
        getSystemService(WindowManager::class.java).removeView(pane.view)
    }

    /** Filtrer les touches ralentit un peu la télécommande : seulement si c'est utile. */
    fun updateKeys() {
        val info = serviceInfo ?: return
        val filter = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        val wanted = app.remoteKey != null || learn != null || heldKey != null || banner.needsKeys
        val flags = if (wanted) info.flags or filter else info.flags and filter.inv()
        if (flags != info.flags) serviceInfo = info.also { it.flags = flags }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val used = handle(event)
        if (event.action == KeyEvent.ACTION_UP) updateKeys()
        return used
    }

    private fun handle(event: KeyEvent): Boolean {
        val key = RemoteKey(event.keyCode, event.scanCode)
        if (key == heldKey) {
            if (event.action == KeyEvent.ACTION_UP) heldKey = null
            return true
        }
        if (event.action != KeyEvent.ACTION_DOWN) return banner.onKey(event)
        learn?.let { listener ->
            if (event.keyCode in RESERVED) return false
            heldKey = key
            listener(key)
            return true
        }
        if (key == app.remoteKey) {
            heldKey = key
            startActivity(Intent(this, GridActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        }
        return banner.onKey(event)
    }

    private fun bannerPosition() = LayoutParams(
        LayoutParams.WRAP_CONTENT,
        LayoutParams.WRAP_CONTENT,
        LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.END }

    companion object {
        /** Sans elles, la télévision ne serait plus utilisable. */
        private val RESERVED = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE,
            KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_SLEEP, KeyEvent.KEYCODE_WAKEUP, KeyEvent.KEYCODE_TV_POWER,
        )
    }
}
