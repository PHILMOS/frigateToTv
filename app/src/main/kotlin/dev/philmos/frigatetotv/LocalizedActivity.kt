package dev.philmos.frigatetotv

import android.content.Context
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import dev.philmos.frigatetotv.core.Language
import java.util.Locale

/** Un écran dans la langue choisie, refait s'il y revient après un changement de langue. */
abstract class LocalizedActivity : ComponentActivity() {
    private var shown: Language? = null

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        shown = base.app.language
        shown?.let { applyOverrideConfiguration(configurationIn(it)) }
    }

    override fun onStart() {
        super.onStart()
        if (shown != app.language) recreate()
    }
}

/** Ne change que la langue, et laisse le reste à la télévision. */
private fun configurationIn(language: Language) = Configuration().apply {
    fontScale = 0f
    setLocale(if (language == Language.FRENCH) Locale.FRENCH else Locale.ENGLISH)
}

/** Les textes dans la langue choisie, hors d'un écran. */
fun App.localized(): Context = language?.let { createConfigurationContext(configurationIn(it)) } ?: this
