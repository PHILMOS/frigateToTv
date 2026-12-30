package dev.philmos.frigatetotv.core

/** L'ordre des caméras et celles à masquer, sur cette télévision seulement. */
data class CameraChoice(
    /** Les caméras déjà rangées. Une caméra retirée de Frigate y garde sa place, au cas où elle reviendrait. */
    val order: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
) {
    fun toggle(id: String) = copy(hidden = if (id in hidden) hidden - id else hidden + id)

    /** Toutes les caméras dans l'ordre choisi. Les nouvelles suivent, dans l'ordre de Frigate. */
    fun arrange(cameras: List<Camera>): List<Camera> {
        val places = order.withIndex().associate { (place, id) -> id to place }
        return cameras.sortedBy { places[it.id] ?: Int.MAX_VALUE }
    }

    /** Les caméras à montrer, dans l'ordre choisi. */
    fun apply(cameras: List<Camera>) = arrange(cameras).filter { it.id !in hidden }

    /** Échange une caméra avec la suivante (1) ou la précédente (-1), si elle existe. */
    fun move(id: String, step: Int, cameras: List<Camera>): CameraChoice {
        val shown = arrange(cameras).map { it.id }
        val neighbour = shown.getOrNull(shown.indexOf(id) + step) ?: return this
        val all = (order + shown).distinct() - id
        val place = all.indexOf(neighbour) + if (step > 0) 1 else 0
        return copy(order = all.take(place) + id + all.drop(place))
    }
}
