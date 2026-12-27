package dev.philmos.frigatetotv

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

/** Une liste de réglages : un titre, une valeur, et OK pour la changer. */
abstract class SettingsPage(private val title: Int) : AlertActivity() {
    private lateinit var list: ViewGroup

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        findViewById<TextView>(R.id.title).setText(title)
        list = findViewById(R.id.list)
        addRows()
        list.getChildAt(savedInstanceState?.getInt(STATE_ROW) ?: 0)?.requestFocus()
    }

    // Changer de langue refait la page : on reste sur la même ligne.
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_ROW, list.indexOfChild(list.focusedChild).coerceAtLeast(0))
    }

    // Un réglage a pu changer dans une autre page, ou dans ceux de la télévision.
    override fun onResume() {
        super.onResume()
        show()
    }

    protected abstract fun addRows()

    /** Met toutes les valeurs à jour. */
    protected abstract fun show()

    protected inner class Row(title: Int, onClick: () -> Unit) {
        private val view: View = LayoutInflater.from(this@SettingsPage).inflate(R.layout.item_setting, list, false)

        init {
            view.findViewById<TextView>(R.id.title).setText(title)
            view.setOnClickListener {
                onClick()
                show()
            }
            list.addView(view)
        }

        fun value(text: String) {
            view.findViewById<TextView>(R.id.value).text = text
        }
    }

    private companion object {
        const val STATE_ROW = "row"
    }
}
