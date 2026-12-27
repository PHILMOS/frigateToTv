package dev.philmos.frigatetotv

import android.content.Intent
import androidx.lifecycle.lifecycleScope
import dev.philmos.frigatetotv.core.CameraChoice
import dev.philmos.frigatetotv.core.GridColumns
import kotlinx.coroutines.launch

class SettingsActivity : SettingsPage(R.string.settings_title) {
    private lateinit var columns: Row
    private lateinit var multi: Row
    private lateinit var server: Row
    private lateinit var alerts: Row
    private lateinit var cameras: Row
    private lateinit var version: Row

    override fun addRows() {
        alerts = Row(R.string.settings_alerts) { startActivity(Intent(this, AlertSettingsActivity::class.java)) }
        cameras = Row(R.string.settings_cameras) { startActivity(Intent(this, CameraChoiceActivity::class.java)) }
        columns = Row(R.string.settings_columns) { app.columns = GridColumns.next(app.columns) }
        multi = Row(R.string.settings_multi) { app.multiCount = if (app.multiCount == 4) 2 else 4 }
        server = Row(R.string.settings_server) { startActivity(Intent(this, SetupActivity::class.java)) }
        version = Row(R.string.settings_version) { checkVersion() }
    }

    override fun show() {
        alerts.value(alertModeName())
        columns.value(if (app.columns == GridColumns.AUTO) getString(R.string.columns_auto) else app.columns.toString())
        multi.value(getString(R.string.multi_count, app.multiCount))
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
}
