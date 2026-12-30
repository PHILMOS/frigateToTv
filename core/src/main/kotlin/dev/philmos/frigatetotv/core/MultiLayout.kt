package dev.philmos.frigatetotv.core

/** Disposition de plusieurs caméras en direct sur un écran 16:9. */
data class MultiLayout(val columns: Int, val rows: Int) {
    val size get() = columns * rows

    companion object {
        private val ALL = listOf(MultiLayout(2, 1), MultiLayout(2, 2), MultiLayout(3, 2), MultiLayout(3, 3))

        /** Nombres de caméras à la fois que l'on peut choisir. */
        val SIZES = ALL.map { it.size }

        fun next(size: Int) = SIZES[(SIZES.indexOf(size) + 1) % SIZES.size]

        /** La plus petite qui montre [cameras] caméras, sans dépasser [limit] à la fois : moins il y en a, plus elles sont grandes. */
        fun of(limit: Int, cameras: Int) = ALL.first { it.size >= minOf(limit, cameras) || it == ALL.last() }
    }
}
