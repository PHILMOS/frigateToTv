package dev.philmos.frigatetotv

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.philmos.frigatetotv.core.CameraChoice

/** Choisit les caméras à montrer en premier ou à masquer sur cette télévision. */
class CameraChoiceActivity : AlertActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_camera_choice)
        val list = findViewById<RecyclerView>(R.id.list)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = Rows()
        list.itemAnimator = null
        list.requestFocus()
    }

    private inner class Rows : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private val cameras = app.allCameras

        override fun getItemCount() = cameras.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_setting, parent, false)
            return object : RecyclerView.ViewHolder(view) {}.also { holder ->
                view.setOnClickListener {
                    val position = holder.bindingAdapterPosition
                    if (position == RecyclerView.NO_POSITION) return@setOnClickListener
                    app.cameraChoice = app.cameraChoice.next(cameras[position].id)
                    onBindViewHolder(holder, position)
                }
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val camera = cameras[position]
            holder.itemView.findViewById<TextView>(R.id.title).text = camera.name
            holder.itemView.findViewById<TextView>(R.id.value).setText(
                when (app.cameraChoice.of(camera.id)) {
                    CameraChoice.State.NORMAL -> R.string.camera_normal
                    CameraChoice.State.FIRST -> R.string.camera_first
                    CameraChoice.State.HIDDEN -> R.string.camera_hidden
                }
            )
        }
    }
}
