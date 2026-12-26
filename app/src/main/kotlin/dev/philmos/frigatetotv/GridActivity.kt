package dev.philmos.frigatetotv

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.philmos.frigatetotv.core.FrigateClient
import dev.philmos.frigatetotv.core.FrigateException
import dev.philmos.frigatetotv.core.GridColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

/** Mosaïque de toutes les caméras. */
class GridActivity : ComponentActivity() {
    private lateinit var grid: RecyclerView
    private lateinit var title: TextView
    private lateinit var message: TextView
    private lateinit var columns: TextView
    private lateinit var adapter: CameraAdapter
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

        columns.setOnClickListener {
            app.columns = GridColumns.next(app.columns)
            applyColumns()
        }
        findViewById<View>(R.id.server).setOnClickListener { openSetup() }

        showCameras()
        if (app.client() == null) {
            if (savedInstanceState == null) openSetup()
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { app.client()?.let { keepCamerasFresh(it) } }
        }
    }

    private fun openSetup() = setup.launch(Intent(this, SetupActivity::class.java))

    /** Relit la liste : une caméra ajoutée dans Frigate apparaît sans relancer l'application. */
    private suspend fun keepCamerasFresh(client: FrigateClient) {
        while (true) {
            try {
                val latest = runInterruptible(Dispatchers.IO) { client.cameras() }
                message.visibility = View.GONE
                if (latest != app.cameras || latest.isEmpty()) {
                    val first = app.cameras.isEmpty()
                    app.cameras = latest
                    showCameras()
                    if (first) focusTile(0)
                }
                delay(REFRESH_MS)
            } catch (e: FrigateException) {
                message.text = getString(R.string.error_retry).let { "${describe(e, client.baseUrl)} $it" }
                message.visibility = View.VISIBLE
                if (app.cameras.isEmpty()) title.setText(R.string.app_name)
                delay(RETRY_MS)
            }
        }
    }

    private fun showCameras() {
        val cameras = app.cameras
        adapter.cameras = cameras
        title.text = when {
            cameras.isNotEmpty() -> resources.getQuantityString(R.plurals.cameras_count, cameras.size, cameras.size)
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
    }
}
