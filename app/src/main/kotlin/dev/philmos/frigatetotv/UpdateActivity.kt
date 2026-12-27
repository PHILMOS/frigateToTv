package dev.philmos.frigatetotv

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Présente la nouvelle version et lance son installation. */
class UpdateActivity : AlertActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_update)
        val title = findViewById<TextView>(R.id.title)
        val notes = findViewById<TextView>(R.id.notes)
        val button = findViewById<TextView>(R.id.install)
        val status = findViewById<TextView>(R.id.status)
        val updater = app.updater
        button.setOnClickListener {
            // Suit l'application, pas l'écran : quitter celui-ci n'interrompt pas le téléchargement.
            app.scope.launch { updater.install() }
        }
        lifecycleScope.launch {
            updater.available.combine(updater.state) { version, state -> version to state }.collect { (version, state) ->
                title.text = version?.let { getString(R.string.update_title, it.name) } ?: getString(R.string.update_none)
                notes.text = version?.localNotes
                button.visibility = if (version == null) View.GONE else View.VISIBLE
                status.text = when (state) {
                    Updater.State.Ready -> if (version == null) null else getString(R.string.update_help)
                    is Updater.State.Downloading -> getString(R.string.update_downloading, state.percent)
                    Updater.State.Confirming -> getString(R.string.update_confirm)
                    is Updater.State.Failed ->
                        state.reason?.let { getString(R.string.update_failed, it) } ?: getString(R.string.update_unreachable)
                }
                status.setTextColor(getColor(if (state is Updater.State.Failed) R.color.error else R.color.text_dim))
            }
        }
        button.requestFocus()
    }
}
