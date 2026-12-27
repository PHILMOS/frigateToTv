package dev.philmos.frigatetotv

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.view.View
import androidx.activity.ComponentActivity
import dev.philmos.frigatetotv.core.Language
import java.util.Locale

/**
 * Un écran dans la langue choisie, refait s'il y revient après un changement de langue. Si un code PIN est
 * actif, il reste vide tant que le code n'a pas été donné.
 */
abstract class LocalizedActivity : ComponentActivity() {
    private var shown: Language? = null

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        shown = base.app.language
        shown?.let { applyOverrideConfiguration(configurationIn(it)) }
    }

    override fun onStart() {
        super.onStart()
        if (shown != app.language) {
            recreate()
            return
        }
        val hidden = needsPin && app.locked
        // Transparent plutôt qu'invisible, pour ne pas perdre la place de la télécommande.
        findViewById<View>(android.R.id.content).alpha = if (hidden) 0f else 1f
        if (hidden) {
            startActivity(Intent(this, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))
        }
    }

    /** Faux pour l'écran qui demande le code. */
    protected open val needsPin get() = true
}

/** Ne change que la langue, et laisse le reste à la télévision. */
private fun configurationIn(language: Language) = Configuration().apply {
    fontScale = 0f
    setLocale(if (language == Language.FRENCH) Locale.FRENCH else Locale.ENGLISH)
}

/** Les textes dans la langue choisie, hors d'un écran. */
fun App.localized(): Context = language?.let { createConfigurationContext(configurationIn(it)) } ?: this
