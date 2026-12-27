package dev.philmos.frigatetotv

import android.app.AlertDialog
import android.content.Intent
import androidx.lifecycle.lifecycleScope
import dev.philmos.frigatetotv.core.CameraChoice
import dev.philmos.frigatetotv.core.GridColumns
import dev.philmos.frigatetotv.core.Language
import kotlinx.coroutines.launch

class SettingsActivity : SettingsPage(R.string.settings_title) {
    private lateinit var columns: Row
    private lateinit var multi: Row
    private lateinit var start: Row
    private lateinit var tour: Row
    private lateinit var language: Row
    private lateinit var pin: Row
    private lateinit var server: Row
    private lateinit var alerts: Row
    private lateinit var cameras: Row
    private lateinit var version: Row

    override fun addRows() {
        alerts = Row(R.string.settings_alerts) { startActivity(Intent(this, AlertSettingsActivity::class.java)) }
        cameras = Row(R.string.settings_cameras) { startActivity(Intent(this, CameraChoiceActivity::class.java)) }
        columns = Row(R.string.settings_columns) { app.columns = GridColumns.next(app.columns) }
        multi = Row(R.string.settings_multi) { app.multiCount = if (app.multiCount == 4) 2 else 4 }
        tour = Row(R.string.settings_tour) {
            val choices = App.TOUR_SECONDS
            app.tourSeconds = choices[(choices.indexOf(app.tourSeconds) + 1) % choices.size]
        }
        start = Row(R.string.settings_start) { chooseStart() }
        language = Row(R.string.settings_language) { chooseLanguage() }
        pin = Row(R.string.settings_pin) { choosePin() }
        server = Row(R.string.settings_server) { startActivity(Intent(this, SetupActivity::class.java)) }
        version = Row(R.string.settings_version) { checkVersion() }
    }

    override fun show() {
        alerts.value(alertModeName())
        columns.value(if (app.columns == GridColumns.AUTO) getString(R.string.columns_auto) else app.columns.toString())
        multi.value(getString(R.string.multi_count, app.multiCount))
        tour.value(getString(R.string.tour_seconds, app.tourSeconds))
        start.value(starts().let { all -> (all.find { it.first == app.start } ?: all.first()).second })
        language.value(nameOf(app.language))
        pin.value(getString(if (app.pin == null) R.string.pin_off else R.string.pin_on))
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

    /** Une caméra masquée ou retirée de Frigate n'est plus proposée : la mosaïque la remplace. */
    private fun starts(): List<Pair<String?, String>> = listOf(
        null to getString(R.string.start_grid),
        App.START_MULTI to getString(R.string.multi_button),
        App.START_TOUR to getString(R.string.action_tour),
    ) + app.cameras.map { App.START_CAMERA + it.id to it.name }

    private fun chooseStart() {
        val all = starts()
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_start)
            .setSingleChoiceItems(all.map { it.second }.toTypedArray(), all.indexOfFirst { it.first == app.start }) { dialog, i ->
                dialog.dismiss()
                app.start = all[i].first
                show()
            }
            .show()
    }

    private fun nameOf(language: Language?) = getString(
        when (language) {
            null -> R.string.language_tv
            Language.FRENCH -> R.string.language_french
            Language.ENGLISH -> R.string.language_english
        }
    )

    private fun chooseLanguage() {
        val all = listOf(null) + Language.entries
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_language)
            .setSingleChoiceItems(all.map(::nameOf).toTypedArray(), all.indexOf(app.language)) { dialog, i ->
                dialog.dismiss()
                if (app.language != all[i]) {
                    app.language = all[i]
                    recreate()
                }
            }
            .show()
    }

    private fun choosePin() {
        if (app.pin == null) {
            startActivity(PinSettingActivity.intent(this))
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_pin)
            .setItems(arrayOf(getString(R.string.pin_change), getString(R.string.pin_remove))) { _, i ->
                startActivity(PinSettingActivity.intent(this, remove = i == 1))
            }
            .show()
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
