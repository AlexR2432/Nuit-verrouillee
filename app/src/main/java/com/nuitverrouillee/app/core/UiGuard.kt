package com.nuitverrouillee.app.core

/** Demande d'hologramme en attente d'affichage par l'écran de verrouillage. */
data class HoloCue(val minutes: Int, val source: String)

/**
 * Petits drapeaux partagés entre l'UI, le service et l'accessibilité.
 * Évite de relancer l'écran de verrou par-dessus l'alarme ou le compte à rebours.
 */
object UiGuard {
    @Volatile
    var lockVisible: Boolean = false

    @Volatile
    var alarmVisible: Boolean = false

    @Volatile
    var emergencyVisible: Boolean = false

    /** Fenêtre pendant laquelle une app externe (composeur) est autorisée. */
    @Volatile
    var externalCallUntil: Long = 0L

    /**
     * Durée de vie d'une demande d'hologramme : l'écran de verrouillage est lancé dans les
     * ~300 ms qui suivent (overlay d'amorçage de Kiosk). Au-delà, l'écran a été rallumé plus
     * tard et l'hologramme ne doit pas être rejoué.
     */
    const val HOLO_CUE_TTL_MS = 5_000L

    @Volatile
    private var holoMinutes: Int = 0

    @Volatile
    private var holoSource: String = "auto"

    @Volatile
    private var holoRequestedAt: Long = 0L

    fun externalUiAllowed(now: Long = System.currentTimeMillis()): Boolean {
        return alarmVisible || emergencyVisible || now < externalCallUntil
    }

    /** Demande l'hologramme au prochain écran de verrouillage créé (une seule fois). */
    fun requestHolo(
        minutes: Int,
        source: String = "auto",
        now: Long = System.currentTimeMillis()
    ) {
        holoMinutes = minutes.coerceAtLeast(1)
        holoSource = source
        holoRequestedAt = now
    }

    /** Consomme la demande si elle est encore fraîche, sinon l'ignore. */
    fun takeHolo(now: Long = System.currentTimeMillis()): HoloCue? {
        val minutes = holoMinutes
        val requestedAt = holoRequestedAt
        if (minutes <= 0) return null
        holoMinutes = 0
        holoRequestedAt = 0L
        if (now - requestedAt !in 0..HOLO_CUE_TTL_MS) return null
        return HoloCue(minutes, holoSource)
    }

    fun clearHolo() {
        holoMinutes = 0
        holoRequestedAt = 0L
    }
}
