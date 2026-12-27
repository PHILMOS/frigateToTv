package dev.philmos.frigatetotv

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.KeyEvent
import android.widget.GridLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.lifecycleScope
import dev.philmos.frigatetotv.core.PinCode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Un clavier à l'écran pour saisir un code. Les touches de chiffres de la télécommande marchent aussi. */
abstract class PinActivity : LocalizedActivity() {
    private lateinit var title: TextView
    private lateinit var digits: TextView
    private lateinit var message: TextView
    private var typed = ""
    private var waiting: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pin)
        title = findViewById(R.id.title)
        digits = findViewById(R.id.digits)
        message = findViewById(R.id.message)
        val pad = findViewById<GridLayout>(R.id.pad)
        for (key in KEYS) pad.addView(key(key))
        pad.getChildAt(KEYS.indexOf("5")).requestFocus()
        showDigits()
    }

    private fun key(text: String) = TextView(ContextThemeWrapper(this, R.style.HeaderButton), null, 0, R.style.HeaderButton).apply {
        val unit = resources.displayMetrics.density
        this.text = text
        textSize = 22f
        layoutParams = GridLayout.LayoutParams().apply {
            width = (88 * unit).toInt()
            height = (56 * unit).toInt()
            val margin = (4 * unit).toInt()
            setMargins(margin, margin, margin, margin)
        }
        when (text) {
            "" -> visibility = android.view.View.INVISIBLE
            ERASE -> {
                contentDescription = getString(R.string.pin_erase)
                setOnClickListener { erase() }
            }
            else -> setOnClickListener { type(text) }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> type((keyCode - KeyEvent.KEYCODE_0).toString())
            in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> type((keyCode - KeyEvent.KEYCODE_NUMPAD_0).toString())
            KeyEvent.KEYCODE_DEL -> erase()
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    private fun type(digit: String) {
        if (waiting?.isActive == true) return
        typed += digit
        showDigits()
        if (typed.length < PinCode.LENGTH) return
        val code = typed
        typed = ""
        showDigits()
        onCode(code)
    }

    private fun erase() {
        typed = typed.dropLast(1)
        showDigits()
    }

    private fun showDigits() {
        digits.text = "●".repeat(typed.length).padEnd(PinCode.LENGTH, '○').toList().joinToString(" ")
    }

    protected fun ask(question: Int, note: String? = null, isError: Boolean = false) {
        title.setText(question)
        message.text = note
        message.setTextColor(getColor(if (isError) R.color.error else R.color.text_dim))
    }

    protected abstract fun onCode(code: String)

    /** Vérifie le code actuel. Après plusieurs erreurs, il faut patienter. */
    protected fun check(code: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (app.pin?.matches(code) != false) {
            app.pinGuard.succeeded()
            return true
        }
        app.pinGuard.failed(now)
        ask(R.string.pin_enter, getString(R.string.pin_wrong), isError = true)
        waitIfNeeded()
        return false
    }

    /** Affiche l'attente restante, même si l'écran a été quitté puis rouvert. */
    protected fun waitIfNeeded() {
        if (app.pinGuard.wait(SystemClock.elapsedRealtime()) == 0 || waiting?.isActive == true) return
        waiting = lifecycleScope.launch {
            while (true) {
                val left = app.pinGuard.wait(SystemClock.elapsedRealtime())
                if (left == 0) break
                ask(R.string.pin_enter, resources.getQuantityString(R.plurals.pin_wait, left, left), isError = true)
                delay(500)
            }
            ask(R.string.pin_enter)
        }
    }

    private companion object {
        const val ERASE = "⌫"
        val KEYS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", ERASE)
    }
}

/** Demande le code avant de montrer l'application. Elle est posée sur l'écran qui l'a appelée. */
class LockActivity : PinActivity() {
    override val needsPin = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ask(R.string.pin_enter)
        waitIfNeeded()
        // Retour quitte l'application au lieu de montrer l'écran caché derrière.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                moveTaskToBack(true)
            }
        })
    }

    override fun onStart() {
        super.onStart()
        if (!app.locked) finish()
    }

    override fun onCode(code: String) {
        if (!check(code)) return
        app.locked = false
        finish()
    }
}

/** Crée, change ou supprime le code. Il faut d'abord donner l'ancien. */
class PinSettingActivity : PinActivity() {
    private enum class Step { CURRENT, NEW, REPEAT }

    private var step = Step.CURRENT
    private var chosen = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (app.pin == null) askNew() else {
            ask(R.string.pin_current)
            waitIfNeeded()
        }
    }

    private fun askNew(note: String = getString(R.string.pin_help), isError: Boolean = false) {
        step = Step.NEW
        ask(R.string.pin_new, note, isError)
    }

    override fun onCode(code: String) {
        when (step) {
            Step.CURRENT -> if (check(code)) {
                if (intent.getBooleanExtra(EXTRA_REMOVE, false)) save(null) else askNew()
            }
            Step.NEW -> {
                chosen = code
                step = Step.REPEAT
                ask(R.string.pin_repeat)
            }
            Step.REPEAT -> if (code == chosen) save(PinCode.of(code)) else askNew(getString(R.string.pin_different), isError = true)
        }
    }

    private fun save(pin: PinCode?) {
        app.pin = pin
        finish()
    }

    companion object {
        private const val EXTRA_REMOVE = "remove"

        fun intent(context: Context, remove: Boolean = false): Intent =
            Intent(context, PinSettingActivity::class.java).putExtra(EXTRA_REMOVE, remove)
    }
}
