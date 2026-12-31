package dev.philmos.frigatetotv

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.CameraState
import dev.philmos.frigatetotv.core.FrigateClient
import dev.philmos.frigatetotv.core.FrigateException
import dev.philmos.frigatetotv.core.Language
import dev.philmos.frigatetotv.core.SystemStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException
import java.text.NumberFormat
import kotlin.math.roundToInt

/** Les caméras en panne, le disque et la charge de Frigate. OK sur une caméra l'ouvre. */
class StatusActivity : AlertActivity() {
    private lateinit var summary: TextView
    private lateinit var cameraList: ViewGroup
    private lateinit var figures: ViewGroup
    private var cameras: List<Camera> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_status)
        summary = findViewById(R.id.summary)
        cameraList = findViewById(R.id.cameras)
        figures = findViewById(R.id.figures)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { app.client()?.let { keepFresh(it) } }
        }
    }

    private suspend fun keepFresh(client: FrigateClient) {
        while (true) {
            try {
                // Relue aussi : une caméra éteinte dans Frigate ne reçoit rien, sans être en panne.
                app.allCameras = reading { client.cameras() }
                show(reading { client.status() })
            } catch (e: FrigateException) {
                say(describe(e, client.baseUrl), isError = true)
            } catch (_: IOException) {
                say(getString(R.string.status_failed), isError = true)
            }
            delay(REFRESH_MS)
        }
    }

    private fun say(text: String, isError: Boolean) {
        summary.text = text
        summary.setTextColor(getColor(if (isError) R.color.error else R.color.text_dim))
    }

    private fun show(status: SystemStatus) {
        showCameras(status)
        figures.removeAllViews()
        status.disk?.let {
            val free = getString(R.string.status_disk_free, size(it.free), size(it.total))
            figure(R.string.status_disk, free, it.used / it.total * 100)
        }
        status.cpu?.let { figure(R.string.status_cpu, percent(it), it) }
        status.memory?.let { figure(R.string.status_memory, percent(it), it) }
        if (status.gpus.isNotEmpty()) figure(R.string.status_gpu, status.gpus.joinToString(" · ", transform = ::percent), status.gpus.max())
        if (status.detectors.isNotEmpty()) {
            figure(R.string.status_detector, status.detectors.joinToString(" · ") { "${it.roundToInt()} ms" })
        }
        status.uptime?.let { figure(R.string.status_uptime, duration(it)) }
        status.version?.let { figure(R.string.status_version, it) }
    }

    private fun showCameras(status: SystemStatus) {
        val latest = app.cameras
        if (latest.map { it.id } != cameras.map { it.id }) {
            val focused = cameraList.indexOfChild(cameraList.focusedChild).coerceAtLeast(0)
            cameraList.removeAllViews()
            for (camera in latest) cameraList.addView(row(camera))
            cameraList.getChildAt(focused.coerceAtMost(latest.size - 1))?.requestFocus()
        }
        cameras = latest
        val states = latest.map { status.state(it.id) }
        latest.forEachIndexed { i, camera ->
            val row = cameraList.getChildAt(i)
            row.findViewById<TextView>(R.id.title).text = camera.name
            row.findViewById<TextView>(R.id.value).apply {
                text = when (states[i]) {
                    CameraState.WORKING -> getString(R.string.status_rate, status.rates.getValue(camera.id).roundToInt().coerceAtLeast(1))
                    CameraState.OFFLINE -> getString(R.string.offline)
                    CameraState.STARTING -> getString(R.string.status_starting)
                    CameraState.UNKNOWN -> getString(R.string.status_unknown)
                }
                setTextColor(getColor(if (states[i] == CameraState.OFFLINE) R.color.error else R.color.text_dim))
            }
        }
        val offline = latest.filterIndexed { i, _ -> states[i] == CameraState.OFFLINE }
        when {
            offline.isNotEmpty() ->
                say(resources.getQuantityString(R.plurals.status_offline, offline.size, offline.size, offline.joinToString(", ") { it.name }), isError = true)
            latest.isEmpty() -> say(getString(if (app.allCameras.isEmpty()) R.string.cameras_none else R.string.cameras_all_hidden), isError = false)
            states.all { it == CameraState.WORKING } -> say(getString(R.string.status_ok), isError = false)
            else -> say("", isError = false)
        }
    }

    private fun row(camera: Camera): View = layoutInflater.inflate(R.layout.item_setting, cameraList, false).apply {
        setOnClickListener {
            startActivity(Intent(context, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_CAMERA, camera.id))
        }
    }

    /** Une valeur, avec une barre si c'est une part de quelque chose. */
    private fun figure(title: Int, value: String, share: Double? = null) {
        val view = layoutInflater.inflate(R.layout.item_status, figures, false)
        view.findViewById<TextView>(R.id.title).setText(title)
        view.findViewById<TextView>(R.id.value).text = value
        view.findViewById<ProgressBar>(R.id.bar).apply {
            visibility = if (share == null) View.GONE else View.VISIBLE
            progress = share?.roundToInt() ?: 0
        }
        figures.addView(view)
    }

    private fun percent(value: Double): String = NumberFormat.getPercentInstance(Language.current.locale).format(value / 100)

    private fun size(gigabytes: Double): String {
        val large = gigabytes >= 1000
        val number = NumberFormat.getNumberInstance(Language.current.locale)
        number.maximumFractionDigits = if (large || gigabytes < 10) 1 else 0
        return getString(if (large) R.string.terabytes else R.string.gigabytes, number.format(if (large) gigabytes / 1024 else gigabytes))
    }

    private fun duration(seconds: Long): String {
        val minutes = seconds / 60
        val hours = minutes / 60
        return if (hours < 24) getString(R.string.status_hours, hours, minutes % 60) else getString(R.string.status_days, hours / 24, hours % 24)
    }

    private companion object {
        /** Frigate refait ses mesures toutes les 15 secondes. */
        const val REFRESH_MS = 15_000L
    }
}
