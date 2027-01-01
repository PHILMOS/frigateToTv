package dev.philmos.frigatetotv

import android.app.AlertDialog
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.Day
import dev.philmos.frigatetotv.core.DaySummary
import dev.philmos.frigatetotv.core.Event
import dev.philmos.frigatetotv.core.EventTime
import dev.philmos.frigatetotv.core.FrigateClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.Calendar

/** Les alertes d'une journée, par caméra et par heure, avec les images de la ligne ou de la case choisie. */
class DaySummaryActivity : AlertActivity() {
    private lateinit var client: FrigateClient
    private lateinit var dayButton: TextView
    private lateinit var objects: TextView
    private lateinit var message: TextView
    private lateinit var help: TextView
    private lateinit var rows: RecyclerView
    private lateinit var pictures: RecyclerView
    private lateinit var adapter: EventAdapter
    private val table = Table()

    private var day = Day.ago(0)
    /** Null tant que la journée n'est pas lue. */
    private var summary: DaySummary? = null
    private var loading: Job? = null

    /** La première ligne réunit toutes les caméras. */
    private var cameras: List<Camera?> = emptyList()
    private var row = 0
    private var hour: Int? = null

    /** Retour quitte les images avant de quitter l'écran. */
    private val browsing = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = focusRow()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        client = app.client() ?: return finish()
        setContentView(R.layout.activity_day)
        dayButton = findViewById(R.id.day)
        objects = findViewById(R.id.objects)
        message = findViewById(R.id.message)
        help = findViewById(R.id.help)
        rows = findViewById(R.id.rows)
        pictures = findViewById(R.id.events)

        dayButton.setOnClickListener { chooseDay() }
        rows.layoutManager = LinearLayoutManager(this)
        rows.itemAnimator = null
        rows.adapter = table
        adapter = EventAdapter(this, { "${cameraName(it)} · ${it.title}" }) {
            startActivity(ClipActivity.intent(this, client, it, cameraName(it)))
        }
        pictures.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        pictures.itemAnimator = null
        pictures.adapter = adapter
        onBackPressedDispatcher.addCallback(this, browsing)
        window.decorView.viewTreeObserver.addOnGlobalFocusChangeListener { _, _ -> showHelp() }

        dayButton.requestFocus()
        lifecycleScope.launch {
            // Au retour d'une lecture aussi : l'alerte n'est plus nouvelle, et la journée a pu continuer.
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    load()
                    delay(REFRESH_MS)
                }
            }
        }
    }

    private fun chooseDay() {
        val days = (0 until DAYS).map { Day.ago(it) }
        AlertDialog.Builder(this)
            .setSingleChoiceItems(days.map { EventTime.date(it.start) }.toTypedArray(), days.indexOf(day)) { dialog, i ->
                dialog.dismiss()
                day = days[i]
                summary = null
                row = 0
                hour = null
                load()
            }
            .show()
    }

    private fun load() {
        val day = day
        loading?.cancel()
        show()
        loading = lifecycleScope.launch {
            try {
                if (app.allCameras.isEmpty()) app.allCameras = reading { client.cameras() }
                val shown = app.cameras
                val alerts = reading { client.dayAlerts(day, app.shownCameras) }
                val first = summary == null
                summary = DaySummary(day, shown, alerts)
                show()
                // Le premier affichage mène au tableau, sans reprendre la télécommande à quelqu'un qui s'en sert.
                if (first && summary!!.alerts.isNotEmpty() && dayButton.isFocused) rows.post { focusRow() }
            } catch (_: IOException) {
                // Une coupure passagère laisse la journée déjà lue.
                if (summary == null) message.setText(R.string.events_failed)
            }
        }
    }

    private fun show() {
        dayButton.text = EventTime.date(day.start)
        val summary = summary
        if (summary == null || summary.alerts.isEmpty()) {
            if (rows.hasFocus() || pictures.hasFocus()) dayButton.requestFocus()
            cameras = emptyList()
            table.notifyDataSetChanged()
            adapter.show(emptyList())
            objects.text = ""
            message.setText(if (summary == null) R.string.day_loading else R.string.day_none)
            showHelp()
            return
        }
        objects.text = summary.objects().take(OBJECTS).joinToString(" · ") { (name, count) -> "$name $count" }
        val latest = listOf(null) + app.cameras
        if (latest.map { it?.id } == cameras.map { it?.id }) {
            cameras = latest
            table.notifyItemRangeChanged(0, latest.size)
        } else {
            cameras = latest
            row = row.coerceAtMost(latest.lastIndex)
            table.notifyDataSetChanged()
        }
        showPictures()
    }

    /** Montre les images de la ligne et de l'heure choisies. */
    private fun showPictures() {
        val summary = summary ?: return
        val camera = cameras.getOrNull(row)
        val found = summary.alerts(camera?.id, hour)
        adapter.show(app.withSeen(found))
        message.text = listOfNotNull(
            camera?.name ?: getString(R.string.filter_cameras),
            hour?.let { getString(R.string.hour, it) },
            resources.getQuantityString(R.plurals.alert_count, found.size, found.size),
        ).joinToString(" · ")
        showHelp()
    }

    private fun showHelp() {
        browsing.isEnabled = pictures.hasFocus()
        help.text = when {
            pictures.hasFocus() -> getString(R.string.day_help_pictures)
            rows.hasFocus() && adapter.itemCount > 0 -> getString(R.string.day_help_hours)
            else -> ""
        }
    }

    private fun cameraName(event: Event) = app.cameras.find { it.id == event.camera }?.name ?: event.camera

    private fun chooseRow(position: Int) {
        if (position == row) return
        (rows.findViewHolderForAdapterPosition(row) as? Table.Row)?.hours?.hour = null
        row = position
        chooseHour(null)
    }

    private fun chooseHour(value: Int?) {
        hour = value
        (rows.findViewHolderForAdapterPosition(row) as? Table.Row)?.hours?.hour = value
        showPictures()
        pictures.scrollToPosition(0)
    }

    private fun focusRow() = focus(rows, row)

    private fun focus(list: RecyclerView, position: Int) {
        if ((list.adapter?.itemCount ?: 0) <= position) return
        list.scrollToPosition(position)
        list.post { list.findViewHolderForAdapterPosition(position)?.itemView?.requestFocus() }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when {
            pictures.hasFocus() -> if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                focusRow()
                return true
            }
            rows.hasFocus() -> when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val hours = summary?.hours(cameras.getOrNull(row)?.id) ?: return true
                    val next = DaySummary.nextHour(hours, hour, keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
                    if (next != hour) chooseHour(next)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> if (row == cameras.lastIndex) {
                    focus(pictures, 0)
                    return true
                }
            }
            // Le bouton du jour est tout à droite : sans cela, bas pourrait mener aux images.
            keyCode == KeyEvent.KEYCODE_DPAD_DOWN && cameras.isNotEmpty() -> {
                focusRow()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private inner class Table : RecyclerView.Adapter<Table.Row>() {
        override fun getItemCount() = cameras.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Row(layoutInflater.inflate(R.layout.item_day, parent, false))

        override fun onBindViewHolder(holder: Row, position: Int) {
            val summary = summary ?: return
            val camera = cameras[position]
            val counts = summary.hours(camera?.id)
            val now = System.currentTimeMillis() / 1000.0
            val last = if (now in summary.day) Calendar.getInstance()[Calendar.HOUR_OF_DAY] else DaySummary.HOURS - 1
            holder.title.text = camera?.name ?: getString(R.string.filter_cameras)
            // Les totaux ne sont pas colorés : ils écraseraient les écarts entre les caméras.
            holder.hours.show(counts, if (camera == null) 0 else summary.busiest, last)
            holder.hours.hour = hour.takeIf { position == row }
            val total = counts.sum()
            holder.total.text = "$total"
            holder.itemView.alpha = if (total == 0) QUIET else 1f
            holder.itemView.contentDescription =
                "${holder.title.text}, ${resources.getQuantityString(R.plurals.alert_count, total, total)}"
        }

        inner class Row(view: View) : RecyclerView.ViewHolder(view) {
            val title: TextView = view.findViewById(R.id.title)
            val hours: HoursView = view.findViewById(R.id.hours)
            val total: TextView = view.findViewById(R.id.total)

            init {
                view.setOnClickListener { focus(pictures, 0) }
                view.setOnFocusChangeListener { _, focused ->
                    if (focused && bindingAdapterPosition != RecyclerView.NO_POSITION) chooseRow(bindingAdapterPosition)
                }
            }
        }
    }

    private companion object {
        const val REFRESH_MS = 60_000L
        /** Nombre de jours proposés, comme dans les événements. */
        const val DAYS = 14
        const val OBJECTS = 5
        const val QUIET = .6f
    }
}
