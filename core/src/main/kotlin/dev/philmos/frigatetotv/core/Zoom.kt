package dev.philmos.frigatetotv.core

/**
 * Une partie agrandie de l'image, sur un axe. [center] va de 0 à 1 dans l'image, et [visible] est la part
 * de l'image que l'écran montre : l'écran ne sort jamais de l'image.
 */
data class ZoomAxis(val center: Double = 0.5, val visible: Double = 1.0) {
    /** [frame] et [image] sont les tailles de l'écran et de l'image agrandie. */
    fun resized(frame: Double, image: Double) = of(center, if (image > frame) frame / image else 1.0)

    /** Avance d'un quart d'écran. */
    fun moved(direction: Int) = of(center + direction * visible / 4, visible)

    /** Décalage à donner à une image centrée, de taille [image]. */
    fun offset(image: Double) = (0.5 - center) * image

    private companion object {
        fun of(center: Double, visible: Double) = ZoomAxis(center.coerceIn(visible / 2, 1 - visible / 2), visible)
    }
}
