package dev.philmos.frigatetotv

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import dev.philmos.frigatetotv.core.CameraChoice
import dev.philmos.frigatetotv.core.RemoteKey
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SettingsActivity : AlertActivity() {
    private lateinit var list: ViewGroup
    private lateinit var server: Row
    private lateinit var alerts: Row
    private lateinit var key: Row
    private lateinit var cameras: Row
    private lateinit var version: Row
    private var learning: AlertDialog? = null
    private var timeout: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        list = findViewById(R.id.list)
        alerts = Row(R.string.settings_alerts) { nextAlertMode() }
        key = Row(R.string.settings_key) { chooseKey() }
        cameras = Row(R.string.settings_cameras) { startActivity(Intent(this, CameraChoiceActivity::class.java)) }
        server = Row(R.string.settings_server) { startActivity(Intent(this, SetupActivity::class.java)) }
        version = Row(R.string.settings_version) { checkVersion() }
        alerts.view.requestFocus()
    }

    // La fenêtre est aussi reprise au retour des réglages d'accessibilité : l'état peut avoir changé.
    override fun onResume() {
        super.onResume()
        show()
    }

    override fun onPause() {
        super.onPause()
        learning?.dismiss()
    }

    private fun show() {
        val allowed = app.alerts.service != null
        alerts.value(
            when (app.alertMode) {
                AlertMode.OFF -> getString(R.string.alerts_off)
                AlertMode.IN_APP -> getString(R.string.alerts_in_app)
                AlertMode.EVERYWHERE -> getString(if (allowed) R.string.alerts_everywhere else R.string.alerts_not_allowed)
            }
        )
        key.value(
            app.remoteKey?.let { if (allowed) keyName(it) else getString(R.string.key_not_allowed, keyName(it)) }
                ?: getString(R.string.key_none)
        )
        val choice = app.cameraChoice
        val states = app.allCameras.groupingBy { choice.of(it.id) }.eachCount()
        cameras.value(
            getString(
                R.string.cameras_summary,
                app.cameras.size,
                states[CameraChoice.State.FIRST] ?: 0,
                states[CameraChoice.State.HIDDEN] ?: 0,
            )
        )
        server.value(app.address.orEmpty())
        version.value(
            app.updater.available.value?.let { getString(R.string.version_available, BuildConfig.VERSION_NAME, it.name) }
                ?: BuildConfig.VERSION_NAME
        )
    }

    private fun nextAlertMode() {
        app.alertMode = AlertMode.entries[(app.alertMode.ordinal + 1) % AlertMode.entries.size]
        show()
        if (app.alertMode == AlertMode.EVERYWHERE && app.alerts.service == null) askPermission()
    }

    private fun chooseKey() {
        when {
            app.alerts.service == null -> askPermission()
            app.remoteKey == null -> learnKey()
            else -> AlertDialog.Builder(this)
                .setTitle(R.string.settings_key)
                .setItems(arrayOf(getString(R.string.key_change), getString(R.string.key_remove))) { _, choice ->
                    if (choice == 0) learnKey() else app.remoteKey = null
                    show()
                }
                .show()
        }
    }

    private fun learnKey() {
        val service = app.alerts.service ?: return
        val dialog = AlertDialog.Builder(this).setTitle(R.string.key_learn_title).setMessage(R.string.key_learn).show()
        learning = dialog
        dialog.setOnDismissListener {
            service.learn = null
            timeout?.cancel()
            learning = null
        }
        service.learn = { pressed ->
            app.remoteKey = pressed
            dialog.dismiss()
            show()
        }
        timeout = lifecycleScope.launch {
            delay(LEARN_MS)
            dialog.setMessage(getString(R.string.key_nothing))
        }
    }

    private fun askPermission() {
        AlertDialog.Builder(this)
            .setTitle(R.string.permission_title)
            .setMessage(R.string.permission_help)
            .setPositiveButton(R.string.permission_open) { _, _ -> openAccessibility() }
            .setNegativeButton(R.string.permission_later, null)
            .show()
    }

    private fun openAccessibility() {
        for (action in listOf(Settings.ACTION_ACCESSIBILITY_SETTINGS, Settings.ACTION_SETTINGS)) {
            try {
                startActivity(Intent(action))
                return
            } catch (_: ActivityNotFoundException) {
                // Certaines télévisions n'ont pas ce raccourci : les réglages généraux y mènent aussi.
            }
        }
    }

    private fun checkVersion() {
        version.value(getString(R.string.version_checking))
        lifecycleScope.launch {
            val reached = app.updater.check(force = true)
            show()
            when {
                !reached -> version.value(getString(R.string.update_unreachable))
                app.updater.available.value == null -> version.value(getString(R.string.version_latest, BuildConfig.VERSION_NAME))
                else -> startActivity(Intent(this@SettingsActivity, UpdateActivity::class.java))
            }
        }
    }

    private fun keyName(key: RemoteKey) =
        if (key.keyCode == KeyEvent.KEYCODE_UNKNOWN) getString(R.string.key_number, key.scanCode)
        else KeyEvent.keyCodeToString(key.keyCode).removePrefix("KEYCODE_").replace('_', ' ')

    private inner class Row(title: Int, onClick: () -> Unit) {
        val view: View = LayoutInflater.from(this@SettingsActivity).inflate(R.layout.item_setting, list, false)

        init {
            view.findViewById<TextView>(R.id.title).setText(title)
            view.setOnClickListener { onClick() }
            list.addView(view)
        }

        fun value(text: String) {
            view.findViewById<TextView>(R.id.value).text = text
        }
    }

    private companion object {
        const val LEARN_MS = 15_000L
    }
}
