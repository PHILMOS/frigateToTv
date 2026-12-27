package dev.philmos.frigatetotv.core

/** Repère, d'une lecture à l'autre, l'alerte qui vient d'arriver. */
class AlertTracker {
    private val seen = LinkedHashSet<String>()
    private var newest = 0.0
    private var lastRead: Long? = null

    /** Oublie tout : la prochaine lecture sert de point de départ et n'annonce rien. */
    fun reset() {
        seen.clear()
        newest = 0.0
        lastRead = null
    }

    /**
     * Renvoie la plus récente des nouvelles alertes, ou null. Après une longue pause (télévision en
     * veille), ce qui s'est passé entre-temps n'est pas annoncé. [accept] écarte celles qui n'intéressent pas.
     */
    fun update(alerts: List<Event>, nowMs: Long, accept: (Event) -> Boolean = { true }): Event? {
        val quiet = lastRead.let { it == null || nowMs - it > PAUSE_MS }
        lastRead = nowMs
        // Si une alerte est supprimée dans Frigate, une plus ancienne prend sa place dans la liste :
        // elle est inconnue, mais pas nouvelle.
        val fresh = alerts.filter { it.id !in seen && it.start > newest - LATE_S && accept(it) }
        // Une alerte écartée mais en cours peut encore intéresser : une personne descend de la voiture.
        seen += alerts.filter { quiet || it.end != null || accept(it) }.map { it.id }
        while (seen.size > MEMORY) seen.remove(seen.first())
        newest = maxOf(newest, alerts.maxOfOrNull { it.start } ?: 0.0)
        return if (quiet) null else fresh.maxByOrNull { it.start }
    }

    private companion object {
        const val PAUSE_MS = 60_000L
        const val LATE_S = 300
        const val MEMORY = 200
    }
}
