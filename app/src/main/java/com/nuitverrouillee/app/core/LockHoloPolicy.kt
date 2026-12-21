package com.nuitverrouillee.app.core

import com.nuitverrouillee.app.data.NightSettings

/**
 * Règles de l'hologramme de verrouillage (pur, testable) : affiché au même moment que
 * l'annonce vocale, uniquement si l'écran est déjà allumé et que l'écran de verrouillage
 * a pu être lancé immédiatement. Écran éteint, aucune lumière n'est produite : seule la
 * voix est prononcée.
 */
object LockHoloPolicy {

    /** Durée d'affichage pour une phrase en un clip (heures rondes ou minutes seules). */
    const val SINGLE_MS = 5_400L

    /** Durée d'affichage pour une phrase en deux clips (heures + minutes). */
    const val DOUBLE_MS = 7_000L

    /** Fondu de sortie inclus dans la durée totale. */
    const val FADE_OUT_MS = 650L

    fun shouldShow(
        settings: NightSettings,
        sourceTest: Boolean,
        screenVisible: Boolean
    ): Boolean = screenVisible && LockAnnouncePolicy.shouldAnnounce(settings, sourceTest)

    fun durationMs(totalMinutes: Int): Long =
        if (LockAnnounceText.clipCount(totalMinutes) > 1) DOUBLE_MS else SINGLE_MS

    fun fadeStartMs(totalMinutes: Int): Long = durationMs(totalMinutes) - FADE_OUT_MS

    /**
     * Grand affichage holographique de la durée : « 8 HEURES », « 7 H 30 »,
     * « 45 MINUTES ». La phrase complète reste affichée en dessous.
     */
    fun headline(totalMinutes: Int): String {
        val minutes = totalMinutes.coerceIn(1, LockAnnounceText.MAX_MINUTES)
        val hours = minutes / 60
        val rest = minutes % 60
        return when {
            hours == 0 -> "$rest ${if (rest == 1) "MINUTE" else "MINUTES"}"
            rest == 0 -> "$hours ${if (hours == 1) "HEURE" else "HEURES"}"
            else -> "$hours H ${rest.toString().padStart(2, '0')}"
        }
    }
}
