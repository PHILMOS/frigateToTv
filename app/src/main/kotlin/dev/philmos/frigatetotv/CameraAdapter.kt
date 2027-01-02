package dev.philmos.frigatetotv

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.RecyclerView
import dev.philmos.frigatetotv.core.Camera
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Une vignette par caméra. Seules les vignettes à l'écran demandent des images : le coût ne dépend
 * donc pas du nombre total de caméras, et aucun décodeur vidéo de la télévision n'est utilisé ici.
 */
class CameraAdapter(
    private val activity: ComponentActivity,
    private val onOpen: (Camera) -> Unit,
) : RecyclerView.Adapter<CameraAdapter.Holder>() {

    var cameras: List<Camera> = emptyList()
        @SuppressLint("NotifyDataSetChanged")
        set(value) {
            if (field == value) return
            field = value
            notifyDataSetChanged()
        }

    init {
        setHasStableIds(true)
    }

    private val ids = HashMap<String, Long>()

    override fun getItemCount() = cameras.size
    override fun getItemId(position: Int): Long = ids.getOrPut(cameras[position].id) { ids.size.toLong() }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_camera, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(cameras[position])
    override fun onViewAttachedToWindow(holder: Holder) = holder.start()
    override fun onViewDetachedFromWindow(holder: Holder) = holder.stop()

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val image: ImageView = view.findViewById(R.id.image)
        private val name: TextView = view.findViewById(R.id.name)
        private val offline: View = view.findViewById(R.id.offline)
        private val switchedOff: TextView = view.findViewById(R.id.switched_off)
        private lateinit var camera: Camera
        private var refresh: Job? = null

        init {
            view.setOnClickListener { onOpen(camera) }
        }

        fun bind(camera: Camera) {
            this.camera = camera
            name.text = camera.name
            val off = activity.switchedOff(camera)
            switchedOff.text = off
            switchedOff.visibility = if (off == null) View.GONE else View.VISIBLE
            itemView.contentDescription = listOfNotNull(camera.name, off).joinToString(". ")
            show(activity.app.images.last(camera))
        }

        fun start() {
            refresh?.cancel()
            refresh = activity.lifecycleScope.launch {
                activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    while (true) {
                        val shown = camera
                        val picture = activity.app.client()?.let {
                            activity.app.images.load(it, shown, itemView.height.takeIf { h -> h > 0 } ?: 360)
                        }
                        if (shown.id == camera.id) {
                            if (picture != null) show(picture) else offline.visibility = View.VISIBLE
                        }
                        delay(REFRESH_MS)
                    }
                }
            }
        }

        fun stop() {
            refresh?.cancel()
            refresh = null
        }

        private fun show(picture: Picture?) {
            image.setImageBitmap(picture?.bitmap)
            offline.visibility = if (picture?.offline == true) View.VISIBLE else View.GONE
        }
    }

    private companion object {
        const val REFRESH_MS = 1_000L
    }
}
