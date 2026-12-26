package dev.philmos.frigatetotv

import android.app.AlertDialog
import android.content.Intent
import android.view.KeyEvent
import androidx.lifecycle.lifecycleScope
import dev.philmos.frigatetotv.core.CameraChoice
import dev.philmos.frigatetotv.core.GridColumns
import dev.philmos.frigatetotv.core.RemoteKey
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SettingsActivity : SettingsPage(R.string.settings_title) {
    private lateinit var columns: Row
    private lateinit var multi: Row
    private lateinit var server: Row
    private lateinit var alerts: Row
    private lateinit var key: Row
    private lateinit var cameras: Row
    private lateinit var version: Row
    private var learning: AlertDialog? = null
    private var timeout: Job? = null

    override fun addRows() {
        alerts = Row(R.string.settings_alerts) { startActivity(Intent(this, AlertSettingsActivity::class.java)) }
        key = Row(R.string.settings_key) { chooseKey() }
        cameras = Row(R.string.settings_cameras) { startActivity(Intent(this, CameraChoiceActivity::class.java)) }
        columns = Row(R.string.settings_columns) { app.columns = GridColumns.next(app.columns) }
        multi = Row(R.string.settings_multi) { app.multiCount = if (app.multiCount == 4) 2 else 4 }
        server = Row(R.string.settings_server) { startActivity(Intent(this, SetupActivity::class.java)) }
        version = Row(R.string.settings_version) { checkVersion() }
    }

    override fun onPause() {
        super.onPause()
        learning?.dismiss()
    }

    override fun show() {
        val allowed = app.alerts.service != null
        alerts.value(alertModeName())
        columns.value(if (app.columns == GridColumns.AUTO) getString(R.string.columns_auto) else app.columns.toString())
        multi.value(getString(R.string.multi_count, app.multiCount))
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

    private fun chooseKey() {
        when {
            app.alerts.service == null -> askAccessibility()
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

    private fun checkVersion() {
        lifecycleScope.launch {
            version.value(getString(R.string.version_checking))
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

    private companion object {
        const val LEARN_MS = 15_000L
    }
}
