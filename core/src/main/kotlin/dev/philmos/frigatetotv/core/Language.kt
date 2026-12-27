package dev.philmos.frigatetotv.core

/** Langue des textes composés ici : objets, dates et durées. Les autres sont dans les ressources d'Android. */
enum class Language {
    FRENCH, ENGLISH;

    companion object {
        /** Celle de l'application, qui la change avec son réglage ou celui de la télévision. */
        @Volatile var current = FRENCH
    }
}
