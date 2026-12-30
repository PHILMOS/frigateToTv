package dev.philmos.frigatetotv

import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.philmos.frigatetotv.core.Camera

/**
 * Range les caméras et en masque sur cette télévision. OK prend une caméra, haut et bas la déplacent, OK la
 * pose. Gauche et droite la masquent ou l'affichent.
 */
class CameraChoiceActivity : AlertActivity() {
    private lateinit var list: RecyclerView
    private val rows = Rows()

    /** La caméra en cours de déplacement. Retour la pose, comme OK. */
    private var moving: String? = null
        set(value) {
            field = value
            putDown.isEnabled = value != null
        }
    private val putDown = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = pick(focused())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_camera_choice)
        onBackPressedDispatcher.addCallback(this, putDown)
        rows.cameras = app.cameraChoice.arrange(app.allCameras)
        list = findViewById(R.id.list)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = rows
        list.itemAnimator = null
        list.requestFocus()
    }

    private fun focused() = list.focusedChild?.let(list::getChildAdapterPosition) ?: RecyclerView.NO_POSITION

    /** Prend la caméra, ou la pose si elle est déjà prise. */
    private fun pick(position: Int) {
        moving = if (moving == null) rows.cameras.getOrNull(position)?.id else null
        rows.notifyDataSetChanged()
    }

    private fun move(id: String, step: Int) {
        val from = rows.cameras.indexOfFirst { it.id == id }
        val to = from + step
        if (to !in rows.cameras.indices) return
        app.cameraChoice = app.cameraChoice.move(id, step, app.allCameras)
        rows.cameras = app.cameraChoice.arrange(app.allCameras)
        rows.notifyItemMoved(from, to)
        list.scrollToPosition(to)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val id = moving
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (id != null) move(id, -1) else return super.onKeyDown(keyCode, event)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (id != null) move(id, 1) else return super.onKeyDown(keyCode, event)
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val position = focused()
                val camera = rows.cameras.getOrNull(position)
                // Une touche maintenue ne doit pas faire clignoter le choix.
                if (id == null && camera != null && event.repeatCount == 0) {
                    app.cameraChoice = app.cameraChoice.toggle(camera.id)
                    rows.notifyItemChanged(position, Unit)
                }
            }
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    private inner class Rows : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        var cameras: List<Camera> = emptyList()
        private val ids = HashMap<String, Long>()

        init {
            // Pour que la caméra déplacée garde la sélection.
            setHasStableIds(true)
        }

        override fun getItemId(position: Int) = ids.getOrPut(cameras[position].id) { ids.size.toLong() }

        override fun getItemCount() = cameras.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_setting, parent, false)
            return object : RecyclerView.ViewHolder(view) {}.also { holder ->
                view.setOnClickListener { pick(holder.bindingAdapterPosition) }
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val camera = cameras[position]
            holder.itemView.findViewById<TextView>(R.id.title).text = camera.name
            val value = holder.itemView.findViewById<TextView>(R.id.value)
            val taken = camera.id == moving
            val state = getString(if (camera.id in app.cameraChoice.hidden) R.string.camera_hidden else R.string.camera_normal)
            value.text = if (taken) getString(R.string.camera_moving) else "◀  $state  ▶"
            value.setTextColor(getColor(if (taken) R.color.focus else R.color.text_dim))
        }
    }
}
