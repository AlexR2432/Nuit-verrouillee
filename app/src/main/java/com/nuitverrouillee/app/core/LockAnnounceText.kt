package com.nuitverrouillee.app.core

import com.nuitverrouillee.app.data.NightSettings

/**
 * Phrases de l'annonce vocale au verrouillage. Pur (aucun accès Android), donc testable.
 *
 * Exemple : 23:00 → 07:00 = 8 h → « Verrouillage du téléphone pendant 8 heures. »
 * Une durée non entière est annoncée précisément : 7 h 30 → « ... 7 heures et 30 minutes. »
 */
object LockAnnounceText {

    /** Durée maximale annonçable (12 h, comme la durée maximale du verrou). */
    const val MAX_MINUTES = 12 * 60

    /** Durée effective du verrou pour les réglages courants (fenêtre plafonnée par la durée max). */
    fun scheduledMinutes(settings: NightSettings): Int =
        minOf(
            TimeWindow.durationMinutes(settings.startMinutes, settings.endMinutes),
            settings.maxDurationHours * 60
        )

    fun scheduledPhrase(settings: NightSettings): String =
        phraseForMinutes(scheduledMinutes(settings))

    fun phraseForMinutes(totalMinutes: Int): String =
        "Verrouillage du téléphone pendant ${durationText(totalMinutes)}."

    /** Arrondit à la minute la plus proche (les déclenchements réels ont quelques ms de dérive). */
    fun minutesFor(durationMillis: Long): Int =
        ((durationMillis.coerceAtLeast(60_000L) + 30_000L) / 60_000L).toInt()

    fun phrase(durationMillis: Long): String = phraseForMinutes(minutesFor(durationMillis))

    /**
     * Nombre de clips vocaux pré-générés nécessaires pour composer la phrase (hors clip
     * de démarrage holographique) : 1 pour les heures rondes ou moins d'une heure,
     * 2 pour les heures suivies de minutes (« … 7 heures et » + « 30 minutes. »).
     */
    fun clipCount(totalMinutes: Int): Int {
        val minutes = totalMinutes.coerceIn(1, MAX_MINUTES)
        val hours = minutes / 60
        val rest = minutes % 60
        return if (hours > 0 && rest > 0) 2 else 1
    }

    fun durationText(totalMinutes: Int): String {
        val minutes = totalMinutes.coerceIn(1, MAX_MINUTES)
        val hours = minutes / 60
        val rest = minutes % 60
        return when {
            hours == 0 -> "$rest ${if (rest == 1) "minute" else "minutes"}"
            rest == 0 -> "$hours ${if (hours == 1) "heure" else "heures"}"
            else -> "$hours ${if (hours == 1) "heure" else "heures"} et " +
                "$rest ${if (rest == 1) "minute" else "minutes"}"
        }
    }
}
