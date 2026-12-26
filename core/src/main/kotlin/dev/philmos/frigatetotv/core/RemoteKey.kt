package dev.philmos.frigatetotv.core

/** Une touche de télécommande. Certaines n'ont pas de code Android : le code matériel les distingue. */
data class RemoteKey(val keyCode: Int, val scanCode: Int) {
    override fun toString() = "$keyCode:$scanCode"

    companion object {
        fun parse(text: String?): RemoteKey? {
            val parts = text?.split(':')?.mapNotNull(String::toIntOrNull) ?: return null
            return if (parts.size == 2) RemoteKey(parts[0], parts[1]) else null
        }
    }
}
