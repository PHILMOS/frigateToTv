package dev.philmos.frigatetotv

import android.app.AlertDialog
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.CameraSwitch
import dev.philmos.frigatetotv.core.FrigateClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Coupe ou remet en marche la détection et l'enregistrement d'une caméra, pour tout Frigate. Chaque ligne montre
 * ce que Frigate a confirmé. [onChange] suit chaque nouvel état.
 */
class CameraControls(
    private val activity: ComponentActivity,
    private val client: FrigateClient,
    private val id: String,
    private val onChange: () -> Unit,
) {
    private val view = activity.layoutInflater.inflate(R.layout.dialog_controls, null) as ViewGroup
    private val message: TextView = view.findViewById(R.id.message)
    private val rows = mapOf(
        CameraSwitch.DETECTION to row(CameraSwitch.DETECTION, R.string.control_detection),
        CameraSwitch.RECORDING to row(CameraSwitch.RECORDING, R.string.control_recording),
    )
    /** Ce qui attend la réponse de Frigate. */
    private var asking: CameraSwitch? = null
    private var refresh: Job? = null

    private val camera: Camera? get() = activity.app.allCameras.find { it.id == id }

    val dialog: AlertDialog = AlertDialog.Builder(activity)
        .setTitle(camera?.name)
        .setView(view)
        .setPositiveButton(R.string.done, null)
        .create()

    fun show() {
        update()
        dialog.show()
        rows.getValue(CameraSwitch.DETECTION).requestFocus()
        // Quelqu'un d'autre a pu changer ces réglages depuis la dernière lecture.
        refresh = activity.lifecycleScope.launch {
            try {
                activity.app.allCameras = reading { client.cameras() }
                changed()
            } catch (_: IOException) {
                // L'état connu reste affiché, et une commande dira si Frigate ne répond plus.
            }
        }
    }

    private fun row(switch: CameraSwitch, title: Int): ViewGroup {
        val row = activity.layoutInflater.inflate(R.layout.item_setting, view, false) as ViewGroup
        row.findViewById<TextView>(R.id.title).setText(title)
        row.setOnClickListener { toggle(switch) }
        view.addView(row, view.indexOfChild(message))
        return row
    }

    private fun toggle(switch: CameraSwitch) {
        val camera = camera ?: return
        if (asking != null) return
        if (switch == CameraSwitch.RECORDING && !camera.canRecord) {
            message.setText(R.string.control_no_recording)
            return
        }
        val on = !switch.isOn(camera)
        // Une lecture partie avant la commande rapporterait l'ancien état.
        refresh?.cancel()
        asking = switch
        message.setText(R.string.control_help)
        update()
        // La commande va à son terme même si l'écran se ferme.
        activity.app.scope.launch {
            val done = try {
                reading { client.switch(camera, switch, on) }
                true
            } catch (_: IOException) {
                false
            }
            asking = null
            if (done) activity.app.allCameras = activity.app.allCameras.map { if (it.id == id) switch.set(it, on) else it }
            else message.setText(R.string.control_failed)
            changed()
        }
    }

    private fun changed() {
        update()
        if (!activity.isDestroyed) onChange()
    }

    private fun update() {
        val camera = camera ?: return
        for ((switch, row) in rows) {
            val value = row.findViewById<TextView>(R.id.value)
            val on = switch.isOn(camera)
            value.setText(if (asking == switch) R.string.control_asking else if (on) R.string.control_on else R.string.control_off)
            value.setTextColor(activity.getColor(if (on || asking == switch) R.color.text_dim else R.color.error))
        }
    }
}

/** « Détection coupée », « Enregistrement coupé », les deux, ou null si tout marche. */
fun ComponentActivity.switchedOff(camera: Camera): String? = listOfNotNull(
    if (camera.detecting) null else getString(R.string.detection_off),
    // Une caméra que Frigate n'a jamais enregistrée n'a rien de coupé.
    if (camera.recording || !camera.canRecord) null else getString(R.string.recording_off),
).joinToString(" · ").ifEmpty { null }
