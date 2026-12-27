package dev.philmos.frigatetotv

import android.graphics.Bitmap
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.PowerManager
import dev.philmos.frigatetotv.core.AlertTracker
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.Event
import dev.philmos.frigatetotv.core.FrigateClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.io.IOException
import java.util.Calendar

enum class AlertMode { OFF, IN_APP, EVERYWHERE }

/** Un endroit où afficher le bandeau : un écran de l'application, ou [RemoteService] au-dessus des autres. */
interface AlertHost {
    /** Caméra déjà en plein écran : ses alertes n'ont pas besoin d'être annoncées. */
    val watchedCamera: String? get() = null

    fun showAlert(camera: Camera, alert: Event, picture: Bitmap?)
}

/** Demande régulièrement à Frigate s'il y a une nouvelle alerte, et l'affiche là où l'on regarde. */
class AlertCenter(private val app: App) {
    private val tracker = AlertTracker()
    private var job: Job? = null

    var screen: AlertHost? = null
        set(value) {
            field = value
            update()
        }

    var service: RemoteService? = null
        set(value) {
            field = value
            update()
        }

    fun reset() = tracker.reset()

    /** Lance ou arrête la surveillance selon les réglages et ce qui est affiché. */
    fun update() {
        val wanted = when (app.alertMode) {
            AlertMode.OFF -> false
            AlertMode.IN_APP -> screen != null
            AlertMode.EVERYWHERE -> screen != null || service != null
        }
        if (wanted && job == null) {
            job = app.scope.launch { watch() }
        } else if (!wanted) {
            job?.cancel()
            job = null
        }
    }

    private suspend fun watch() {
        val power = app.getSystemService(PowerManager::class.java)
        while (true) {
            val client = app.client()
            if (client != null && power.isInteractive) {
                try {
                    check(client)
                } catch (_: IOException) {
                    // Frigate injoignable : nouvel essai au prochain tour.
                }
            }
            delay(PERIOD_MS)
        }
    }

    private suspend fun check(client: FrigateClient) {
        if (app.allCameras.isEmpty()) app.allCameras = runInterruptible(Dispatchers.IO) { client.cameras() }
        val cameras = app.cameras
        if (cameras.isEmpty()) return
        val filter = app.alertFilter
        val hour = Calendar.getInstance()[Calendar.HOUR_OF_DAY]
        val alerts = runInterruptible(Dispatchers.IO) { client.lastAlerts(COUNT, cameras) }
        val alert = tracker.update(alerts, System.nanoTime() / 1_000_000) {
            filter.accepts(it, hour)
        } ?: return
        val camera = cameras.find { it.id == alert.camera } ?: return
        // La vignette peut manquer au tout début d'une alerte.
        val picture = app.images.thumbnail(client, alert) ?: app.images.load(client, camera, PICTURE_HEIGHT)?.bitmap
        val host = screen ?: service?.takeIf { app.alertMode == AlertMode.EVERYWHERE } ?: return
        if (host.watchedCamera == camera.id) return
        host.showAlert(camera, alert, picture)
        if (app.alertSound) beep()
    }

    private fun beep() {
        app.scope.launch {
            // Une télévision sans sortie audio libre refuse le son : le bandeau suffit.
            val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 70) }.getOrNull() ?: return@launch
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2)
            delay(500)
            tone.release()
        }
    }

    private companion object {
        const val PERIOD_MS = 5_000L
        const val COUNT = 10
        const val PICTURE_HEIGHT = 360
    }
}
