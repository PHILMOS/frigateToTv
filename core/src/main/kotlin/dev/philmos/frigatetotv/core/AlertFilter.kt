package dev.philmos.frigatetotv.core

/** Ce qui mérite un bandeau sur cette télévision. */
data class AlertFilter(
    val mutedCameras: Set<String> = emptySet(),
    val mutedObjects: Set<String> = emptySet(),
    /** Heure de début du silence, ou null s'il n'y en a pas. */
    val quietFrom: Int? = null,
    val quietTo: Int = 7,
) {
    fun isQuiet(hour: Int): Boolean {
        val from = quietFrom ?: return false
        return if (from <= quietTo) hour in from until quietTo else hour >= from || hour < quietTo
    }

    /** Une alerte passe dès qu'un de ses objets intéresse. */
    fun accepts(alert: Event, hour: Int) = !isQuiet(hour) && alert.camera !in mutedCameras &&
        (alert.labels.isEmpty() || alert.labels.any { it !in mutedObjects })
}
