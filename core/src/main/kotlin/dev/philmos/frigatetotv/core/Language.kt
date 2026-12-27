package dev.philmos.frigatetotv.core

import java.util.Locale

/**
 * Une langue de l'application. Les textes composés ici (objets, dates et durées) en dépendent ; les autres
 * sont dans les ressources d'Android.
 */
enum class Language(val code: String, /** Son nom, dans cette langue. */ val ownName: String, internal val words: Words) {
    FRENCH("fr", "Français", FRENCH_WORDS),
    ENGLISH("en", "English", ENGLISH_WORDS),
    GERMAN("de", "Deutsch", GERMAN_WORDS),
    SPANISH("es", "Español", SPANISH_WORDS),
    ITALIAN("it", "Italiano", ITALIAN_WORDS),
    DUTCH("nl", "Nederlands", DUTCH_WORDS);

    val locale: Locale get() = Locale.forLanguageTag(code)

    companion object {
        /** Celle de l'application, qui la change avec son réglage ou celui de la télévision. */
        @Volatile var current = FRENCH

        /** L'anglais si l'application ne connaît pas cette langue. */
        fun of(code: String) = entries.find { it.code == code } ?: ENGLISH
    }
}
