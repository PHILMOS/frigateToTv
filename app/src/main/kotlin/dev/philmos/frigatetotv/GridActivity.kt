package dev.philmos.frigatetotv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.philmos.frigatetotv.core.Activity
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.Event
import dev.philmos.frigatetotv.core.FrigateClient
import dev.philmos.frigatetotv.core.FrigateException
import dev.philmos.frigatetotv.core.GridColumns
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

/** Mosaïque de toutes les caméras, sous les dernières alertes, avec le menu à gauche. */
class GridActivity : AlertActivity() {
    private lateinit var grid: RecyclerView
    private lateinit var title: TextView
    private lateinit var message: TextView
    private lateinit var adapter: CameraAdapter
    private lateinit var menu: SideMenu
    private lateinit var multi: View
    private lateinit var tour: View
    private lateinit var activityCount: TextView
    private lateinit var alertList: RecyclerView
    private lateinit var alertToggle: TextView
    private lateinit var alertAdapter: EventAdapter
    private lateinit var summary: TextView
    private var summaryLoading: Job? = null
    /** Vrai jusqu'à ce que l'écran choisi pour le démarrage soit ouvert. */
    private var starting = false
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

    override val givesWay get() = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_grid)
        grid = findViewById(R.id.grid)
        title = findViewById(R.id.title)
        message = findViewById(R.id.message)

        adapter = CameraAdapter(this) { openCamera(it) }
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

        alertToggle = findViewById(R.id.toggle_alerts)
        alertToggle.setOnClickListener {
            app.alertsInGrid = !app.alertsInGrid
            showAlertList()
        }

        summary = findViewById(R.id.summary)
        menu = findViewById(R.id.menu)
        menu.exit = grid
        multi = findViewById(R.id.multi)
        tour = findViewById(R.id.tour)
        val update = findViewById<View>(R.id.update)
        onMenu(summary) { openSummary() }
        onMenu(findViewById(R.id.open_events)) { open<EventsActivity>() }
        onMenu(findViewById(R.id.open_day)) { open<DaySummaryActivity>() }
        onMenu(multi) { open<MultiActivity>() }
        onMenu(tour) { app.cameras.firstOrNull()?.let { openCamera(it, tour = true) } }
        onMenu(update) { open<UpdateActivity>() }
        onMenu(findViewById(R.id.open_status)) { open<StatusActivity>() }
        onMenu(findViewById(R.id.settings)) { open<SettingsActivity>() }
        lifecycleScope.launch {
            app.updater.available.collect { update.visibility = if (it == null) View.GONE else View.VISIBLE }
        }

        showCameras()
        if (savedInstanceState == null) opened(intent)
        if (app.showsOnHome) app.homeChannel.settingChanged()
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

    /** Le menu se replie avant d'ouvrir un écran : au retour, on retrouve la mosaïque. */
    private fun onMenu(item: View, open: () -> Unit) = item.setOnClickListener {
        menu.close()
        open()
    }

    private inline fun <reified T : android.app.Activity> open() = startActivity(Intent(this, T::class.java))

    // Les réglages ont pu changer les caméras à montrer.
    override fun onStart() {
        super.onStart()
        showCameras()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        opened(intent)
    }

    /** L'application vient d'être ouverte, depuis sa propre icône ou une alerte de l'écran d'accueil. */
    private fun opened(intent: Intent) {
        starting = intent.data == null && app.address != null
        openAlert(intent)
        openStart()
    }

    /** Ouvre l'écran choisi pour le démarrage, dès que les caméras sont connues. */
    private fun openStart() {
        val cameras = app.cameras
        if (!starting || cameras.isEmpty()) return
        starting = false
        val start = app.start ?: return
        when {
            start == App.START_MULTI -> if (cameras.size > 1) startActivity(Intent(this, MultiActivity::class.java))
            start == App.START_TOUR -> openCamera(cameras.first(), tour = true)
            else -> cameras.find { App.START_CAMERA + it.id == start }?.let { openCamera(it) }
        }
    }

    private fun openCamera(camera: Camera, tour: Boolean = false) = player.launch(
        Intent(this, PlayerActivity::class.java)
            .putExtra(PlayerActivity.EXTRA_CAMERA, camera.id)
            .putExtra(PlayerActivity.EXTRA_TOUR, tour)
    )

    /** Ouvre l'alerte choisie sur l'écran d'accueil de la télévision. */
    private fun openAlert(intent: Intent) {
        val data = intent.data?.takeIf { it.scheme == ALERT_SCHEME && it.isHierarchical } ?: return
        val client = app.client() ?: return
        val id = data.getQueryParameter("id").orEmpty()
        val alert = Event(
            id = id,
            camera = data.getQueryParameter("camera") ?: return,
            title = data.getQueryParameter("title").orEmpty(),
            start = data.getQueryParameter("start")?.toDoubleOrNull() ?: return,
            end = data.getQueryParameter("end")?.toDoubleOrNull(),
            hasClip = true,
            thumbnail = data.getQueryParameter("image").orEmpty(),
            unseen = id.isNotEmpty(),
        )
        lifecycleScope.launch {
            startActivity(ClipActivity.intent(this@GridActivity, client, ended(client, alert), data.getQueryParameter("name").orEmpty()))
        }
    }

    /** L'accueil a pu garder une alerte en cours, finie depuis : sans sa fin, la vidéo irait jusqu'à maintenant. */
    private suspend fun ended(client: FrigateClient, alert: Event): Event {
        if (alert.end != null) return alert
        return try {
            val latest = reading { client.alerts(null, before = alert.start + 1, limit = SAME_TIME) }
            alert.copy(end = latest.find { it.id == alert.id }?.end)
        } catch (_: IOException) {
            alert
        }
    }

    /** Lit à la suite toutes les alertes non vues, celles que compte le bouton. */
    private fun openSummary() {
        val client = app.client() ?: return
        if (summaryLoading?.isActive == true) return
        summaryLoading = lifecycleScope.launch {
            try {
                val alerts = reading { client.unseenAlerts(activitySince(), app.shownCameras) }.filter { !app.isSeen(it.id) }
                // Elles ont pu être vues ailleurs depuis le dernier compte.
                if (alerts.isEmpty()) showSummary(0)
                else startActivity(ClipActivity.intent(this@GridActivity, client, alerts, ::cameraName))
            } catch (_: IOException) {
                Toast.makeText(this@GridActivity, R.string.events_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showSummary(unseen: Int) {
        // Le bouton va disparaître : la télécommande ne doit pas sortir du menu.
        if (unseen == 0 && summary.isFocused) findViewById<View>(R.id.open_events).requestFocus()
        summary.visibility = if (unseen > 0) View.VISIBLE else View.GONE
        summary.text = resources.getQuantityString(R.plurals.summary_button, unseen, unseen)
        summary.contentDescription = "${summary.text}. ${getString(R.string.summary_description)}"
    }

    private fun activitySince() = System.currentTimeMillis() / 1000.0 - ACTIVITY_DAYS * 86_400

    private fun openSetup() = setup.launch(Intent(this, SetupActivity::class.java))

    /** Relit la liste : une caméra ajoutée dans Frigate apparaît sans relancer l'application. */
    private suspend fun keepCamerasFresh(client: FrigateClient) {
        while (true) {
            try {
                val latest = reading { client.cameras() }
                message.visibility = View.GONE
                // La surveillance des alertes a pu lire la liste avant : seul compte ce qui est à l'écran.
                val stale = latest != app.allCameras || adapter.cameras != app.cameras
                if (stale || latest.isEmpty()) {
                    val first = adapter.itemCount == 0
                    app.allCameras = latest
                    showCameras()
                    if (first) focusTile(0)
                }
                openStart()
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
                val shown = app.shownCameras
                val (activity, alerts) = reading {
                    client.activity(activitySince(), shown) to client.lastAlerts(ALERTS, shown)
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
        val unseen = activity.unseen.count { !app.isSeen(it) }
        activityCount.text = getString(R.string.activity_summary, total, ACTIVITY_DAYS, urgent) +
            if (unseen > 0) resources.getQuantityString(R.plurals.unseen_count, unseen, unseen) else ""
        showSummary(unseen)
        alertAdapter.show(app.withSeen(alerts))
        lifecycleScope.launch { app.homeChannel.publish(alerts) }
        alertToggle.visibility = if (alerts.isEmpty()) View.GONE else View.VISIBLE
        showAlertList()
        // La plus récente reste en vue, sauf si on est en train de parcourir la bande.
        if (!alertList.hasFocus()) alertList.post { alertList.scrollToPosition(0) }
    }

    private fun showAlertList() {
        val shown = app.alertsInGrid
        alertList.visibility = if (shown && alertToggle.visibility == View.VISIBLE) View.VISIBLE else View.GONE
        alertToggle.setText(if (shown) R.string.alerts_hide else R.string.alerts_show)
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
        layout.spanCount = GridColumns.resolve(app.columns, adapter.itemCount)
        val several = if (adapter.itemCount > 1) View.VISIBLE else View.GONE
        multi.visibility = several
        tour.visibility = several
    }

    private fun focusTile(position: Int) {
        if (position !in 0 until adapter.itemCount) return
        grid.scrollToPosition(position)
        grid.post { grid.findViewHolderForAdapterPosition(position)?.itemView?.requestFocus() }
    }

    companion object {
        private const val ALERT_SCHEME = "frigatetv"

        fun alertIntent(context: Context, alert: Event, cameraName: String): Intent =
            Intent(context, GridActivity::class.java).setAction(Intent.ACTION_VIEW).setData(
                Uri.Builder().scheme(ALERT_SCHEME).authority("alert")
                    .appendQueryParameter("id", alert.id)
                    .appendQueryParameter("camera", alert.camera)
                    .appendQueryParameter("name", cameraName)
                    .appendQueryParameter("title", alert.title)
                    .appendQueryParameter("start", alert.start.toString())
                    .appendQueryParameter("end", alert.end?.toString().orEmpty())
                    .appendQueryParameter("image", alert.thumbnail)
                    .build()
            )

        private const val REFRESH_MS = 60_000L
        private const val RETRY_MS = 5_000L
        private const val UPDATE_MS = 3_600_000L
        private const val ALERTS_MS = 30_000L
        private const val ALERTS = 10
        /** Plusieurs caméras peuvent donner une alerte au même instant. */
        private const val SAME_TIME = 20
        private const val ACTIVITY_DAYS = 2
    }
}
