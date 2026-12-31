package dev.philmos.frigatetotv

import android.app.AlertDialog
import dev.philmos.frigatetotv.core.EventParser

fun AlertActivity.alertModeName(): String = getString(
    when (app.alertMode) {
        AlertMode.OFF -> R.string.alerts_off
        AlertMode.IN_APP -> R.string.alerts_in_app
    }
)

/** Choisit quelles alertes s'affichent, et quand. */
class AlertSettingsActivity : SettingsPage(R.string.settings_alerts) {
    private lateinit var mode: Row
    private lateinit var cameras: Row
    private lateinit var objects: Row
    private lateinit var quiet: Row
    private lateinit var open: Row
    private lateinit var sound: Row
    private lateinit var home: Row

    private val objectIds get() = app.cameras.flatMap { it.objects }.distinct().sortedBy(EventParser::objectName)

    override fun addRows() {
        mode = Row(R.string.alerts_where) { nextMode() }
        cameras = Row(R.string.alerts_cameras) { chooseCameras() }
        objects = Row(R.string.alerts_objects) { chooseObjects() }
        quiet = Row(R.string.alerts_quiet) { chooseQuietStart() }
        open = Row(R.string.alerts_open) {
            val choices = App.ALERT_OPEN_SECONDS
            app.alertOpenSeconds = choices[(choices.indexOf(app.alertOpenSeconds) + 1) % choices.size]
        }
        sound = Row(R.string.alerts_sound) { app.alertSound = !app.alertSound }
        home = Row(R.string.alerts_home) {
            if (app.pin == null) {
                app.onHomeScreen = !app.onHomeScreen
                app.homeChannel.settingChanged()
            }
        }
    }

    override fun show() {
        val filter = app.alertFilter
        mode.value(alertModeName())
        cameras.value(chosen(app.cameras.map { it.id to it.name }, filter.mutedCameras))
        objects.value(chosen(objectIds.map { it to EventParser.objectName(it) }, filter.mutedObjects))
        quiet.value(
            filter.quietFrom?.let { getString(R.string.quiet_range, it, filter.quietTo) } ?: getString(R.string.quiet_none)
        )
        open.value(app.alertOpenSeconds.let { if (it == 0) getString(R.string.no) else getString(R.string.alerts_open_for, it) })
        sound.value(getString(if (app.alertSound) R.string.yes else R.string.no))
        home.value(
            getString(if (app.pin != null) R.string.alerts_home_pin else if (app.onHomeScreen) R.string.yes else R.string.no)
        )
    }

    private fun chosen(all: List<Pair<String, String>>, muted: Set<String>): String {
        val kept = all.filter { it.first !in muted }
        return when {
            kept.size == all.size -> getString(R.string.choice_all)
            kept.isEmpty() -> getString(R.string.choice_none)
            kept.size <= 3 -> kept.joinToString(", ") { it.second }
            else -> getString(R.string.choice_some, kept.size, all.size)
        }
    }

    private fun nextMode() {
        app.alertMode = AlertMode.entries[(app.alertMode.ordinal + 1) % AlertMode.entries.size]
    }

    private fun chooseCameras() = choose(R.string.alerts_cameras, app.cameras.map { it.id to it.name }, app.alertFilter.mutedCameras) {
        app.alertFilter = app.alertFilter.copy(mutedCameras = it)
    }

    private fun chooseObjects() = choose(
        R.string.alerts_objects, objectIds.map { it to EventParser.objectName(it) }, app.alertFilter.mutedObjects
    ) {
        app.alertFilter = app.alertFilter.copy(mutedObjects = it)
    }

    /** Chaque case agit tout de suite : il n'y a rien à valider en quittant. */
    private fun choose(title: Int, all: List<Pair<String, String>>, muted: Set<String>, save: (Set<String>) -> Unit) {
        var current = muted
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMultiChoiceItems(all.map { it.second }.toTypedArray(), BooleanArray(all.size) { all[it].first !in muted }) { _, i, on ->
                current = if (on) current - all[i].first else current + all[i].first
                save(current)
                show()
            }
            .setPositiveButton(R.string.done, null)
            .show()
    }

    private fun chooseQuietStart() {
        val hours = Array(24) { getString(R.string.hour, it) }
        AlertDialog.Builder(this)
            .setTitle(R.string.quiet_start)
            .setSingleChoiceItems(arrayOf(getString(R.string.quiet_none), *hours), (app.alertFilter.quietFrom ?: -1) + 1) { dialog, i ->
                dialog.dismiss()
                app.alertFilter = app.alertFilter.copy(quietFrom = (i - 1).takeIf { it >= 0 })
                show()
                if (i > 0) chooseQuietEnd(hours)
            }
            .show()
    }

    private fun chooseQuietEnd(hours: Array<String>) {
        AlertDialog.Builder(this)
            .setTitle(R.string.quiet_end)
            .setSingleChoiceItems(hours, app.alertFilter.quietTo) { dialog, i ->
                dialog.dismiss()
                app.alertFilter = app.alertFilter.copy(quietTo = i)
                show()
            }
            .show()
    }
}
