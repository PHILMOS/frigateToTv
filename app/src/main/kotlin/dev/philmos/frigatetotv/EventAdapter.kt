package dev.philmos.frigatetotv

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import dev.philmos.frigatetotv.core.Event
import dev.philmos.frigatetotv.core.EventTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Calendar

/** Des événements ou des alertes, en bande horizontale ou en grille. */
class EventAdapter(
    private val activity: ComponentActivity,
    private val titleOf: (Event) -> String,
    private val onFocus: (position: Int) -> Unit = {},
    private val onOpen: (Event) -> Unit,
) : ListAdapter<Event, EventAdapter.Holder>(SameEvent) {

    private val ids = HashMap<String, Long>()
    private var today = 0

    init {
        setHasStableIds(true)
    }

    fun show(events: List<Event>) {
        // « Aujourd'hui » devient « Hier » à minuit, même si aucun événement n'a changé.
        val now = Calendar.getInstance()[Calendar.DAY_OF_YEAR]
        if (now != today) {
            today = now
            notifyItemRangeChanged(0, itemCount)
        }
        submitList(events)
    }

    override fun getItemId(position: Int): Long = ids.getOrPut(getItem(position).id) { ids.size.toLong() }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_event, parent, false).also {
            if ((parent as RecyclerView).layoutManager is GridLayoutManager) it.layoutParams.width = ViewGroup.LayoutParams.MATCH_PARENT
        })

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))
    override fun onViewRecycled(holder: Holder) = holder.stop()

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val image: ImageView = view.findViewById(R.id.image)
        private val title: TextView = view.findViewById(R.id.title)
        private val time: TextView = view.findViewById(R.id.time)
        private val duration: TextView = view.findViewById(R.id.duration)
        private val unseen: View = view.findViewById(R.id.unseen)
        private lateinit var event: Event
        private var loading: Job? = null

        init {
            view.setOnClickListener { onOpen(event) }
            view.setOnFocusChangeListener { _, focused ->
                if (focused && bindingAdapterPosition != RecyclerView.NO_POSITION) onFocus(bindingAdapterPosition)
            }
        }

        fun bind(event: Event) {
            this.event = event
            title.text = titleOf(event)
            time.text = EventTime.day(event.start)
            duration.text = EventTime.duration(event) ?: activity.getString(R.string.event_running)
            duration.visibility = if (duration.text.isEmpty()) View.GONE else View.VISIBLE
            unseen.visibility = if (event.unseen) View.VISIBLE else View.GONE
            itemView.contentDescription = "${title.text}, ${time.text}"
            image.setImageBitmap(activity.app.images.last(event))
            loading?.cancel()
            loading = activity.lifecycleScope.launch {
                val client = activity.app.client() ?: return@launch
                activity.app.images.thumbnail(client, event)?.let(image::setImageBitmap)
            }
        }

        fun stop() {
            loading?.cancel()
        }
    }

    private object SameEvent : DiffUtil.ItemCallback<Event>() {
        override fun areItemsTheSame(oldItem: Event, newItem: Event) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: Event, newItem: Event) = oldItem == newItem
    }
}
