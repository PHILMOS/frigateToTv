package dev.philmos.frigatetotv

import android.content.Context
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import android.widget.LinearLayout

/**
 * Le menu à gauche de la mosaïque : une colonne d'icônes, qui s'ouvre avec les noms par-dessus les
 * caméras quand la télécommande y entre. Seule la flèche gauche y mène, et droite ou Retour
 * ramènent là d'où l'on venait.
 */
class SideMenu(context: Context, attrs: AttributeSet?) : LinearLayout(context, attrs) {
    /** Où aller en sortant, si la vue d'où l'on venait n'est plus là. */
    lateinit var exit: View

    private var origin: View? = null
    private val closedWidth = resources.getDimensionPixelSize(R.dimen.menu_closed)
    private val openWidth = resources.getDimensionPixelSize(R.dimen.menu_open)

    private val items get() = (0 until childCount).map(::getChildAt).filter { it.isFocusable && it.visibility == VISIBLE }

    private val onFocus = ViewTreeObserver.OnGlobalFocusChangeListener { old, new ->
        val inside = hasFocus()
        if (inside && old != null && !contains(old)) origin = old
        if (new != null || !inside) showNames(inside)
    }

    init {
        orientation = VERTICAL
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnGlobalFocusChangeListener(onFocus)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnGlobalFocusChangeListener(onFocus)
        super.onDetachedFromWindow()
    }

    private fun contains(view: View) = view.parent === this

    private fun showNames(open: Boolean) {
        val width = if (open) openWidth else closedWidth
        if (layoutParams.width == width) return
        layoutParams = layoutParams.also { it.width = width }
    }

    /** Rend la télécommande à la mosaïque, et replie donc le menu. */
    fun close() {
        if (hasFocus()) outside().requestFocus()
    }

    private fun outside() = origin?.takeIf { it.isAttachedToWindow && it.isShown } ?: exit

    // On y entre toujours par le premier bouton, et jamais en montant ou en descendant dans la mosaïque.
    override fun addFocusables(views: ArrayList<View>, direction: Int, focusableMode: Int) {
        if (hasFocus()) super.addFocusables(views, direction, focusableMode)
        else if (direction == FOCUS_LEFT) items.firstOrNull()?.let(views::add)
    }

    override fun focusSearch(focused: View, direction: Int): View? {
        val items = items
        val at = items.indexOf(focused)
        return when {
            direction == FOCUS_RIGHT -> outside()
            at < 0 -> super.focusSearch(focused, direction)
            direction == FOCUS_DOWN -> items[(at + 1) % items.size]
            direction == FOCUS_UP -> items[(at + items.size - 1) % items.size]
            else -> focused
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP) close()
        return true
    }
}
