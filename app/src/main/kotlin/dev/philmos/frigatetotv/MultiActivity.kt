package dev.philmos.frigatetotv

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import dev.philmos.frigatetotv.core.Camera
import dev.philmos.frigatetotv.core.FrigateClient

/** Deux ou quatre caméras en direct à la fois. Les autres sont sur les pages suivantes. */
class MultiActivity : AlertActivity() {
    private lateinit var client: FrigateClient
    private lateinit var panes: List<LivePane>
    private lateinit var pageLabel: TextView
    private var pages: List<List<Camera>> = emptyList()
    private var page = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val client = app.client()
        pages = app.cameras.chunked(app.multiCount)
        if (client == null || pages.isEmpty()) {
            finish()
            return
        }
        this.client = client
        page = (savedInstanceState?.getInt(STATE_PAGE) ?: 0).coerceIn(pages.indices)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_multi)
        pageLabel = findViewById(R.id.page)
        panes = listOf(R.id.pane1, R.id.pane2, R.id.pane3, R.id.pane4).take(app.multiCount)
            .map { LivePane(this, lifecycleScope, findViewById(it)) }
        if (app.multiCount == 2) findViewById<View>(R.id.row2).visibility = View.GONE
        for (pane in panes) pane.view.setOnClickListener {
            val camera = pane.camera ?: return@setOnClickListener
            startActivity(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_CAMERA, camera.id))
        }
        panes[0].view.requestFocus()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_PAGE, page)
    }

    override fun onStart() {
        super.onStart()
        if (!isFinishing) show()
    }

    override fun onStop() {
        super.onStop()
        if (::panes.isInitialized) panes.forEach(LivePane::stop)
    }

    private fun show() {
        // Tous les décodeurs sont rendus avant d'en reprendre.
        panes.forEach(LivePane::stop)
        panes.forEachIndexed { i, pane ->
            val camera = pages[page].getOrNull(i)
            pane.view.visibility = if (camera == null) View.INVISIBLE else View.VISIBLE
            if (camera != null) pane.play(client, camera)
        }
        pageLabel.text = getString(R.string.multi_page, page + 1, pages.size)
        pageLabel.visibility = if (pages.size > 1) View.VISIBLE else View.GONE
    }

    /** Change de page et garde la même ligne si elle existe. */
    private fun turn(step: Int): Boolean {
        val next = page + step
        if (next !in pages.indices) return false
        val row = panes.indexOfFirst { it.view.isFocused }.coerceAtLeast(0) / 2
        page = next
        show()
        val wanted = row * 2 + if (step > 0) 0 else 1
        panes[wanted.coerceAtMost(pages[page].size - 1)].view.requestFocus()
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val focused = panes.indexOfFirst { it.view.isFocused }
        val turned = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT -> (focused % 2 == 1 || focused + 1 >= pages[page].size) && turn(1)
            KeyEvent.KEYCODE_DPAD_LEFT -> focused % 2 == 0 && turn(-1)
            KeyEvent.KEYCODE_CHANNEL_UP -> turn(1)
            KeyEvent.KEYCODE_CHANNEL_DOWN -> turn(-1)
            else -> false
        }
        return turned || super.onKeyDown(keyCode, event)
    }

    private companion object {
        const val STATE_PAGE = "page"
    }
}
