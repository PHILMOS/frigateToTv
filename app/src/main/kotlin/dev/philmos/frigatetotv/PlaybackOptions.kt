package dev.philmos.frigatetotv

import android.view.KeyEvent
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.io.IOException

/**
 * Les options d'un enregistrement : vitesse, garder, zoom et son. OK maintenu les ouvre, et un appui court
 * reste une pause. [say] affiche une réponse, et [changed] suit chaque changement.
 */
class PlaybackOptions(
    private val activity: ComponentActivity,
    private val zoom: ZoomControl,
    private val onPause: () -> Unit,
    onKeep: () -> Unit,
    private val say: (Int?) -> Unit,
    private val changed: () -> Unit,
) {
    private val panel: View = activity.findViewById(R.id.options)
    private val speedButton: TextView = activity.findViewById(R.id.option_speed)
    private val soundButton: TextView = activity.findViewById(R.id.option_sound)
    private val keepButton: View = activity.findViewById(R.id.option_keep)
    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = close()
    }
    /** OK est enfoncé, et [held] s'il l'est depuis assez longtemps pour avoir ouvert les options. */
    private var pressed = false
    private var held = false
    private var speed = 1f

    /** Le lecteur du moment, qui change quand l'écran est quitté puis repris. */
    var player: Player? = null
        set(value) {
            field = value
            apply()
        }

    var canKeep = true
        set(value) {
            field = value
            keepButton.visibility = if (value) View.VISIBLE else View.GONE
        }

    val open get() = back.isEnabled

    /** « × 2 », ou null à la vitesse normale. */
    val speedName get() = if (speed == 1f) null else nameOf(speed)

    init {
        activity.onBackPressedDispatcher.addCallback(activity, back)
        speedButton.setOnClickListener {
            speed = SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.size]
            apply()
            changed()
        }
        keepButton.setOnClickListener {
            close()
            onKeep()
        }
        activity.findViewById<View>(R.id.option_zoom).setOnClickListener {
            close()
            zoom.start()
            changed()
        }
        soundButton.setOnClickListener { toggleSound() }
        apply()
    }

    fun toggleSound() {
        activity.app.sound = !activity.app.sound
        apply()
        changed()
    }

    /**
     * Vrai si la touche est prise ici, null si elle est pour la lecture, et faux pour les flèches quand les
     * options sont ouvertes : Android passe alors de l'une à l'autre.
     */
    fun onKeyDown(event: KeyEvent): Boolean? = when {
        zoom.onKey(event) -> true
        event.keyCode == KeyEvent.KEYCODE_MENU -> {
            if (event.repeatCount == 0) if (open) close() else open()
            true
        }
        event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER -> {
            // Un appui n'est court qu'une fois relâché.
            if (event.repeatCount == 0) {
                pressed = true
                held = false
            } else if (pressed && !held) {
                held = true
                open()
            }
            true
        }
        open && event.keyCode in ARROWS -> false
        else -> null
    }

    fun onKeyUp(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_DPAD_CENTER && event.keyCode != KeyEvent.KEYCODE_ENTER) return false
        if (pressed && !held && !event.isCanceled) onPause()
        pressed = false
        return true
    }

    private fun open() {
        say(null)
        back.isEnabled = true
        panel.visibility = View.VISIBLE
        changed()
        speedButton.requestFocus()
    }

    private fun close() {
        back.isEnabled = false
        panel.clearFocus()
        panel.visibility = View.GONE
        changed()
    }

    private fun apply() {
        player?.setPlaybackSpeed(speed)
        // Trop vite, le son n'est plus qu'un bruit.
        player?.volume = if (activity.app.sound && speed <= MAX_SOUND_SPEED) 1f else 0f
        speedButton.text = activity.getString(R.string.option_speed, nameOf(speed))
        soundButton.setText(if (activity.app.sound) R.string.sound_on else R.string.sound_off)
    }

    private fun nameOf(speed: Float) = if (speed < 1) "× ½" else "× ${speed.toInt()}"

    /** Demande à Frigate de garder une partie des enregistrements. */
    fun keep(camera: String, from: Double, to: Double, name: String) {
        val client = activity.app.client() ?: return
        say(R.string.keep_asking)
        // La vidéo peut finir, et l'écran se fermer, avant la réponse de Frigate.
        activity.app.scope.launch {
            val answer = try {
                runInterruptible(Dispatchers.IO) { client.keep(camera, from, to, name) }
                R.string.keep_done
            } catch (_: IOException) {
                R.string.keep_failed
            }
            if (activity.isFinishing || activity.isDestroyed) Toast.makeText(activity.app, activity.app.localized().getString(answer), Toast.LENGTH_LONG).show() else say(answer)
        }
    }

    private companion object {
        val SPEEDS = listOf(1f, 2f, 4f, 8f, 0.5f)
        const val MAX_SOUND_SPEED = 2f
        val ARROWS = setOf(
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN
        )
    }
}
