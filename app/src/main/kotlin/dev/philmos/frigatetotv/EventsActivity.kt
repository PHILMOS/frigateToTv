package dev.philmos.frigatetotv

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.Day
import dev.philmos.frigatetotv.core.Event
import dev.philmos.frigatetotv.core.EventParser
import dev.philmos.frigatetotv.core.EventTime
import dev.philmos.frigatetotv.core.FrigateClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException

/** Les événements, les alertes ou les vidéos gardées, à trier par caméra, par objet et par jour. */
class EventsActivity : AlertActivity() {
    private enum class Kind(val title: Int) {
        EVENTS(R.string.filter_events), ALERTS(R.string.filter_alerts), UNSEEN(R.string.filter_unseen), KEPT(R.string.filter_kept)
    }

    private lateinit var kindButton: TextView
    private lateinit var cameraButton: TextView
    private lateinit var objectButton: TextView
    private lateinit var dayButton: TextView
    private lateinit var markSeen: View
    private lateinit var message: TextView
    private lateinit var list: RecyclerView
    private lateinit var adapter: EventAdapter
    private lateinit var client: FrigateClient

    private var kind = Kind.EVENTS
    private var camera: Camera? = null
    private var label: String? = null
    private var day: Day? = null

    private var events: List<Event> = emptyList()
    private var complete = false
    private var loading: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        client = app.client() ?: return finish()
        setContentView(R.layout.activity_events)
        kindButton = findViewById(R.id.filter_kind)
        cameraButton = findViewById(R.id.filter_camera)
        objectButton = findViewById(R.id.filter_object)
        dayButton = findViewById(R.id.filter_day)
        markSeen = findViewById(R.id.mark_seen)
        message = findViewById(R.id.message)
        list = findViewById(R.id.events)

        kindButton.setOnClickListener {
            choose(Kind.entries.map { getString(it.title) }, kind.ordinal) { kind = Kind.entries[it] }
        }
        cameraButton.setOnClickListener {
            val cameras = listOf(null) + app.cameras
            choose(cameras.map(::nameOf), cameras.indexOf(camera)) {
                camera = cameras[it]
                if (label !in objects()) label = null
            }
        }
        objectButton.setOnClickListener {
            val objects = listOf(null) + objects()
            choose(objects.map(::nameOf), objects.indexOf(label)) { label = objects[it] }
        }
        dayButton.setOnClickListener {
            val days = listOf(null) + (0 until DAYS).map { Day.ago(it) }
            choose(days.map(::nameOf), days.indexOf(day)) { day = days[it] }
        }
        markSeen.setOnClickListener { askMarkSeen() }
        findViewById<View>(R.id.open_day).setOnClickListener { startActivity(Intent(this, DaySummaryActivity::class.java)) }

        adapter = EventAdapter(this, { if (it.video != null) it.title else "${cameraName(it)} · ${it.title}" }, ::onFocused) {
            startActivity(ClipActivity.intent(this, client, it, cameraName(it)))
        }
        list.layoutManager = GridLayoutManager(this, COLUMNS)
        list.itemAnimator = null
        list.adapter = adapter
        kindButton.requestFocus()
        search()
    }

    // Au retour d'une lecture, l'alerte n'est plus nouvelle.
    override fun onStart() {
        super.onStart()
        if (!isFinishing) show(events)
    }

    private fun nameOf(camera: Camera?) = camera?.name ?: getString(R.string.filter_cameras)
    private fun nameOf(label: String?) = label?.let(EventParser::objectName) ?: getString(R.string.filter_objects)
    private fun nameOf(day: Day?) = day?.let { EventTime.date(it.start) } ?: getString(R.string.filter_days)
    private fun cameraName(event: Event) = app.cameras.find { it.id == event.camera }?.name ?: event.camera

    private fun objects() = (camera?.let(::listOf) ?: app.cameras).flatMap { it.objects }.distinct().sortedBy(EventParser::objectName)

    private fun choose(names: List<String>, current: Int, save: (Int) -> Unit) {
        AlertDialog.Builder(this)
            .setSingleChoiceItems(names.toTypedArray(), current) { dialog, i ->
                dialog.dismiss()
                save(i)
                search()
            }
            .show()
    }

    /** Lit la première page avec les choix du moment. */
    private fun search() {
        kindButton.setText(kind.title)
        cameraButton.text = nameOf(camera)
        objectButton.text = nameOf(label)
        dayButton.text = nameOf(day)
        // Frigate ne dit pas quel objet montre une vidéo gardée.
        objectButton.visibility = if (kind == Kind.KEPT) View.GONE else View.VISIBLE
        show(emptyList())
        complete = false
        message.setText(R.string.events_loading)
        load(before = null)
    }

    private fun load(before: Double?) {
        val kind = kind
        val cameras = camera?.let(::listOf) ?: app.shownCameras
        val label = label
        val day = day
        loading?.cancel()
        loading = lifecycleScope.launch {
            try {
                val page = reading {
                    when (kind) {
                        Kind.EVENTS -> client.events(cameras, label, day, before)
                        Kind.KEPT -> client.kept().filter { kept ->
                            (cameras == null || cameras.any { it.id == kept.camera }) && (day == null || kept.start in day)
                        }
                        else -> client.alerts(cameras, label, day, before, unseenOnly = kind == Kind.UNSEEN)
                    }
                }
                // Les vidéos gardées arrivent toutes d'un coup.
                complete = kind == Kind.KEPT || page.size < FrigateClient.EVENTS_PAGE
                message.setText(if (kind == Kind.KEPT) R.string.filter_kept_none else R.string.filter_none)
                show((events + page).distinctBy { it.id })
            } catch (_: IOException) {
                message.setText(R.string.events_failed)
            }
        }
    }

    private fun show(found: List<Event>) {
        events = app.withSeen(found)
        adapter.show(events)
        message.visibility = if (events.isEmpty()) View.VISIBLE else View.GONE
        markSeen.visibility = if (kind != Kind.EVENTS && events.any { it.unseen }) View.VISIBLE else View.GONE
    }

    /** Charge la suite quand on approche de la fin. */
    private fun onFocused(position: Int) {
        if (complete || loading?.isActive == true || position < events.size - AHEAD) return
        load(before = events.last().start)
    }

    private fun askMarkSeen() {
        AlertDialog.Builder(this)
            .setTitle(R.string.mark_seen)
            .setMessage(R.string.mark_seen_help)
            .setPositiveButton(R.string.mark_seen) { _, _ -> markAllSeen() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun markAllSeen() {
        val cameras = camera?.let(::listOf) ?: app.shownCameras
        val label = label
        val day = day
        // Le bouton va disparaître : le focus ne doit pas se perdre.
        kindButton.requestFocus()
        show(emptyList())
        message.setText(R.string.events_loading)
        loading?.cancel()
        loading = lifecycleScope.launch {
            val done = try {
                reading { client.markAllSeen(cameras, label, day) }
            } catch (_: IOException) {
                false
            }
            if (!done) Toast.makeText(this@EventsActivity, R.string.mark_seen_failed, Toast.LENGTH_LONG).show()
            search()
        }
    }

    private companion object {
        const val COLUMNS = 5
        const val AHEAD = 10
        /** Nombre de jours proposés. */
        const val DAYS = 14
    }
}
