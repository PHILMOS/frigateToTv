package dev.philmos.frigatetotv

import android.os.Bundle
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import dev.philmos.frigatetotv.core.FrigateException
import dev.philmos.frigatetotv.core.ServerAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

class SetupActivity : ComponentActivity() {
    private lateinit var field: EditText
    private lateinit var status: TextView
    private var attempt: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setup)
        field = findViewById(R.id.address)
        status = findViewById(R.id.status)
        if (savedInstanceState == null) field.setText(app.address.orEmpty())
        field.setSelection(field.text.length)
        field.setOnEditorActionListener { _, _, event ->
            if (event == null || event.action == KeyEvent.ACTION_DOWN) connect()
            true
        }
        findViewById<TextView>(R.id.connect).setOnClickListener { connect() }
        field.requestFocus()
    }

    private fun connect() {
        val text = field.text.toString().trim()
        val url = ServerAddress.parse(text)
        if (url == null) {
            show(getString(R.string.error_address), isError = true)
            return
        }
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(field.windowToken, 0)
        show(getString(R.string.setup_connecting, "${url.host}:${url.port}"), isError = false)
        attempt?.cancel()
        attempt = lifecycleScope.launch {
            try {
                val cameras = runInterruptible(Dispatchers.IO) { app.client(url).cameras() }
                app.address = text
                app.images.clear()
                app.allCameras = cameras
                setResult(RESULT_OK)
                finish()
            } catch (e: FrigateException) {
                show(describe(e, url), isError = true)
            }
        }
    }

    private fun show(text: String, isError: Boolean) {
        status.text = text
        status.setTextColor(getColor(if (isError) R.color.error else R.color.text_dim))
    }
}
