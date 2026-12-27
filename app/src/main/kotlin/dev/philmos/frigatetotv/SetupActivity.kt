package dev.philmos.frigatetotv

import android.app.AlertDialog
import android.os.Bundle
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import dev.philmos.frigatetotv.core.Credentials
import dev.philmos.frigatetotv.core.FrigateException
import dev.philmos.frigatetotv.core.ServerAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import okhttp3.HttpUrl

class SetupActivity : LocalizedActivity() {
    private lateinit var field: EditText
    private lateinit var user: EditText
    private lateinit var password: EditText
    private lateinit var status: TextView
    private var attempt: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setup)
        field = findViewById(R.id.address)
        status = findViewById(R.id.status)
        user = findViewById(R.id.user)
        password = findViewById(R.id.password)
        password.typeface = user.typeface
        if (savedInstanceState == null) {
            field.setText(app.address.orEmpty())
            app.account.credentials?.let {
                user.setText(it.user)
                password.setText(it.password)
            }
        }
        field.setSelection(field.text.length)
        password.setOnEditorActionListener { _, _, event ->
            if (event == null || event.action == KeyEvent.ACTION_DOWN) connect()
            true
        }
        findViewById<TextView>(R.id.connect).setOnClickListener { connect() }
        field.requestFocus()
    }

    private fun connect() {
        val text = field.text.toString().trim()
        val name = user.text.toString().trim()
        val credentials = if (name.isEmpty()) null else Credentials(name, password.text.toString())
        val secure = credentials != null || text.endsWith(":${ServerAddress.LOGIN_PORT}")
        val url = ServerAddress.parse(text, login = secure)
        if (url == null) {
            show(getString(R.string.error_address), isError = true)
            return
        }
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(field.windowToken, 0)
        // Un certificat n'est accepté que pour le serveur qui l'a présenté.
        val known = app.account.certificate.takeIf { app.client()?.baseUrl?.let { it.host == url.host && it.port == url.port } == true }
        attempt(if (secure) url.toString() else text, url, credentials, known)
    }

    private fun attempt(address: String, url: HttpUrl, credentials: Credentials?, certificate: String?) {
        show(getString(R.string.setup_connecting, "${url.host}:${url.port}"), isError = false)
        attempt?.cancel()
        attempt = lifecycleScope.launch {
            try {
                val cameras = runInterruptible(Dispatchers.IO) { app.client(url, credentials, certificate).cameras() }
                app.connected(address, credentials, certificate)
                app.images.clear()
                app.allCameras = cameras
                setResult(RESULT_OK)
                finish()
            } catch (e: FrigateException) {
                show(describe(e, url), isError = true)
                e.fingerprint?.let { askTrust(it, changed = certificate != null) { attempt(address, url, credentials, it) } }
            }
        }
    }

    /** Le mot de passe n'est envoyé qu'une fois le certificat accepté. */
    private fun askTrust(fingerprint: String, changed: Boolean, onAccept: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(if (changed) R.string.certificate_changed else R.string.certificate_new)
            .setMessage(getString(if (changed) R.string.certificate_changed_help else R.string.certificate_new_help, fingerprint))
            .setPositiveButton(R.string.certificate_accept) { _, _ -> onAccept() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun show(text: String, isError: Boolean) {
        status.text = text
        status.setTextColor(getColor(if (isError) R.color.error else R.color.text_dim))
    }
}
