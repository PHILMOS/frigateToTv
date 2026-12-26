package dev.philmos.frigatetotv

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.philmos.frigatetotv.core.Activity
import dev.philmos.frigatetotv.core.Event
import dev.philmos.frigatetotv.core.FrigateClient
import dev.philmos.frigatetotv.core.FrigateException
import dev.philmos.frigatetotv.core.GridColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.io.IOException

/** Mosaïque de toutes les caméras, sous une barre avec le nombre d'activités et les dernières alertes. */
class GridActivity : AlertActivity() {
    private lateinit var grid: RecyclerView
    private lateinit var title: TextView
    private lateinit var message: TextView
    private lateinit var columns: TextView
    private lateinit var adapter: CameraAdapter
    private lateinit var activityCount: TextView
    private lateinit var alertList: RecyclerView
    private lateinit var alertAdapter: EventAdapter
    private val layout by lazy { GridLayoutManager(this, 1) }

    private val setup = registerForActivityResult(StartActivityForResult()) { result ->
        when {
            result.resultCode == RESULT_OK -> {
                showCameras()
                focusTile(0)
            }
            app.address == null -> finish()
        }
    }

    private val player = registerForActivityResult(StartActivityForResult()) { result ->
        val id = result.data?.getStringExtra(PlayerActivity.EXTRA_CAMERA) ?: return@registerForActivityResult
        focusTile(adapter.cameras.indexOfFirst { it.id == id })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_grid)
        grid = findViewById(R.id.grid)
        title = findViewById(R.id.title)
        message = findViewById(R.id.message)
        columns = findViewById(R.id.columns)

        adapter = CameraAdapter(this) { camera ->
            player.launch(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_CAMERA, camera.id))
        }
        grid.layoutManager = layout
        grid.itemAnimator = null
        grid.adapter = adapter

        activityCount = findViewById(R.id.activity)
        alertList = findViewById(R.id.alerts)
        alertAdapter = EventAdapter(this, { "${cameraName(it)} · ${it.title}" }) { alert ->
            app.client()?.let { startActivity(ClipActivity.intent(this, it, alert, cameraName(alert))) }
        }
        alertList.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        alertList.itemAnimator = null
        alertList.adapter = alertAdapter

        columns.setOnClickListener {
            app.columns = GridColumns.next(app.columns)
            applyColumns()
        }
        findViewById<View>(R.id.settings).setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        val update = findViewById<View>(R.id.update)
        update.setOnClickListener { startActivity(Intent(this, UpdateActivity::class.java)) }
        lifecycleScope.launch {
            app.updater.available.collect { update.visibility = if (it == null) View.GONE else View.VISIBLE }
        }

        showCameras()
        if (app.client() == null) {
            if (savedInstanceState == null) openSetup()
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { app.client()?.let { keepCamerasFresh(it) } }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { app.client()?.let { keepAlertsFresh(it) } }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    app.updater.check()
                    delay(UPDATE_MS)
                }
            }
        }
    }

    // Les réglages ont pu changer les caméras à montrer.
    override fun onStart() {
        super.onStart()
        showCameras()
    }

    private fun openSetup() = setup.launch(Intent(this, SetupActivity::class.java))

    /** Relit la liste : une caméra ajoutée dans Frigate apparaît sans relancer l'application. */
    private suspend fun keepCamerasFresh(client: FrigateClient) {
        while (true) {
            try {
                val latest = runInterruptible(Dispatchers.IO) { client.cameras() }
                message.visibility = View.GONE
                if (latest != app.allCameras || latest.isEmpty()) {
                    val first = app.cameras.isEmpty()
                    app.allCameras = latest
                    showCameras()
                    if (first) focusTile(0)
                }
                delay(REFRESH_MS)
            } catch (e: FrigateException) {
                message.text = getString(R.string.error_retry).let { "${describe(e, client.baseUrl)} $it" }
                message.visibility = View.VISIBLE
                if (app.allCameras.isEmpty()) title.setText(R.string.app_name)
                delay(RETRY_MS)
            }
        }
    }

    /** Une coupure laisse la barre telle quelle : [keepCamerasFresh] affiche déjà l'erreur. */
    private suspend fun keepAlertsFresh(client: FrigateClient) {
        // Tant que la liste n'est pas lue, on ne sait pas quelles caméras sont à montrer.
        while (app.allCameras.isEmpty()) delay(200)
        while (true) {
            try {
                val shown = app.cameras.takeIf { it.size < app.allCameras.size }
                val since = System.currentTimeMillis() / 1000.0 - ACTIVITY_DAYS * 86_400
                val (activity, alerts) = runInterruptible(Dispatchers.IO) {
                    client.activity(since, shown) to client.lastAlerts(ALERTS, shown)
                }
                showAlerts(activity, alerts)
            } catch (_: IOException) {
            }
            delay(ALERTS_MS)
        }
    }

    private fun showAlerts(activity: Activity, alerts: List<Event>) {
        val total = resources.getQuantityString(R.plurals.activity_count, activity.total, activity.total)
        val urgent = resources.getQuantityString(R.plurals.alert_count, activity.alerts, activity.alerts)
        activityCount.text = getString(R.string.activity_summary, total, ACTIVITY_DAYS, urgent)
        alertAdapter.show(alerts)
        alertList.visibility = if (alerts.isEmpty()) View.GONE else View.VISIBLE
        // La plus récente reste en vue, sauf si on est en train de parcourir la bande.
        if (!alertList.hasFocus()) alertList.post { alertList.scrollToPosition(0) }
    }

    private fun cameraName(event: Event) = app.cameras.find { it.id == event.camera }?.name ?: event.camera

    private fun showCameras() {
        val cameras = app.cameras
        adapter.cameras = cameras
        title.text = when {
            cameras.isNotEmpty() -> resources.getQuantityString(R.plurals.cameras_count, cameras.size, cameras.size)
            app.allCameras.isNotEmpty() -> getString(R.string.cameras_all_hidden)
            title.text.isEmpty() -> getString(R.string.cameras_loading)
            else -> getString(R.string.cameras_none)
        }
        applyColumns()
    }

    private fun applyColumns() {
        val choice = app.columns
        columns.text =
            if (choice == GridColumns.AUTO) getString(R.string.columns_auto) else getString(R.string.columns_n, choice)
        layout.spanCount = GridColumns.resolve(choice, adapter.itemCount)
    }

    private fun focusTile(position: Int) {
        if (position !in 0 until adapter.itemCount) return
        grid.scrollToPosition(position)
        grid.post { grid.findViewHolderForAdapterPosition(position)?.itemView?.requestFocus() }
    }

    private companion object {
        const val REFRESH_MS = 60_000L
        const val RETRY_MS = 5_000L
        const val UPDATE_MS = 3_600_000L
        const val ALERTS_MS = 30_000L
        const val ALERTS = 10
        const val ACTIVITY_DAYS = 2
    }
}
