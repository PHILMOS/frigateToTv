package dev.philmos.frigatetotv.core

/** Passe d'une alerte à l'autre dans les enregistrements, comme d'un morceau à l'autre sur un lecteur. */
object AlertJump {
    /** Début de la lecture : un peu avant l'alerte, pour voir arriver ce qui l'a déclenchée. */
    fun startOf(alert: Event) = alert.start - LEAD_S

    /** L'alerte d'avant, ou celle en cours si elle a commencé depuis un moment. */
    fun previous(alerts: List<Event>, time: Double): Event? =
        alerts.filter { it.isAlert && it.start < previousLimit(time) }.maxByOrNull { it.start }

    fun next(alerts: List<Event>, time: Double): Event? =
        alerts.filter { it.isAlert && startOf(it) > time + 1 }.minByOrNull { it.start }

    /** [previous] ne s'intéresse qu'aux alertes commencées avant cette heure. */
    fun previousLimit(time: Double) = time + LEAD_S - GRACE_S

    private const val LEAD_S = 3
    private const val GRACE_S = 8
}
