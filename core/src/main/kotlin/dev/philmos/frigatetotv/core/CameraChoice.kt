package dev.philmos.frigatetotv.core

/** Les caméras à montrer en premier et celles à masquer, sur cette télévision seulement. */
data class CameraChoice(val first: Set<String> = emptySet(), val hidden: Set<String> = emptySet()) {
    enum class State { NORMAL, FIRST, HIDDEN }

    fun of(id: String) = when (id) {
        in first -> State.FIRST
        in hidden -> State.HIDDEN
        else -> State.NORMAL
    }

    /** Normale → en premier → masquée → normale. */
    fun next(id: String) = when (of(id)) {
        State.NORMAL -> copy(first = first + id)
        State.FIRST -> CameraChoice(first - id, hidden + id)
        State.HIDDEN -> copy(hidden = hidden - id)
    }

    /** Garde l'ordre de Frigate à l'intérieur de chaque groupe. */
    fun apply(cameras: List<Camera>) = cameras.filter { it.id !in hidden }.sortedBy { it.id !in first }
}
