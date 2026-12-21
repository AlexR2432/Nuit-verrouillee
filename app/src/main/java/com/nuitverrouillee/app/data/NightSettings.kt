package com.nuitverrouillee.app.data

/** Méthode de sortie d'urgence choisie par l'utilisateur (les deux restent utilisables). */
enum class EmergencyMethod {
    GESTURE,
    CODE
}

data class VipContact(
    val name: String,
    val number: String
)

/**
 * Réglages persistés. Tous les accès passent par [SettingsStore] qui normalise les valeurs.
 */
data class NightSettings(
    val enabled: Boolean = false,
    val startMinutes: Int = 23 * 60,
    val endMinutes: Int = 6 * 60 + 30,
    /** Jours ISO : 1 = lundi … 7 = dimanche. Le jour désigne la soirée de début. */
    val activeDays: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7),
    val countdownSeconds: Int = 60,
    val maxDurationHours: Int = 12,
    val emergencyMethod: EmergencyMethod = EmergencyMethod.GESTURE,
    val codeSalt: String? = null,
    val codeHash: String? = null,
    val vipContacts: List<VipContact> = emptyList(),
    val wakeAlarmEnabled: Boolean = true,
    val wakeAlarmMinutes: Int = 6 * 60 + 30,
    val alarmSoundUri: String? = null,
    val snoozeMinutes: Int = 5,
    /**
     * Annonce vocale prononcée au démarrage du verrouillage (début programmé) : elle indique
     * pendant combien de temps le téléphone est verrouillé. Liée au démarrage effectif de la
     * session : changer l'heure de début la décale automatiquement.
     */
    val lockAnnounceEnabled: Boolean = true,
    /** Passe le verrou en écran noir pur après le délai d'inactivité (veille réelle en fin de session). */
    val screenOffEnabled: Boolean = true,
    /** Délai sans interaction avant l'écran noir pur, en secondes. */
    val screenOffDelaySeconds: Int = DEFAULT_SCREEN_OFF_DELAY_SECONDS,
    /** Teinte du thème (0–359°), appliquée à l'interface, aux cadres et au verrou. */
    val themeHue: Int = AppTheme.DEFAULT_HUE,
    val confirmedAutostart: Boolean = false,
    val confirmedBackgroundActivity: Boolean = false,
    val confirmedRecentsLock: Boolean = false,
    val onboardingDone: Boolean = false
) {
    val hasEmergencyCode: Boolean
        get() = !codeHash.isNullOrBlank() && !codeSalt.isNullOrBlank()

    fun isDayActive(isoDay: Int): Boolean = isoDay in activeDays

    fun normalized(): NightSettings {
        val cleanDays = activeDays.filter { it in 1..7 }.toSet().ifEmpty { setOf(1, 2, 3, 4, 5, 6, 7) }
        return copy(
            startMinutes = startMinutes.coerceIn(0, 1439),
            endMinutes = endMinutes.coerceIn(0, 1439),
            activeDays = cleanDays,
            countdownSeconds = countdownSeconds.coerceIn(MIN_COUNTDOWN_SECONDS, MAX_COUNTDOWN_SECONDS),
            maxDurationHours = maxDurationHours.coerceIn(1, 12),
            wakeAlarmMinutes = wakeAlarmMinutes.coerceIn(0, 1439),
            snoozeMinutes = snoozeMinutes.coerceIn(1, 30),
            screenOffDelaySeconds = screenOffDelaySeconds.coerceIn(
                MIN_SCREEN_OFF_DELAY_SECONDS,
                MAX_SCREEN_OFF_DELAY_SECONDS
            ),
            themeHue = themeHue.mod(360),
            vipContacts = vipContacts
                .filter { it.number.isNotBlank() }
                .distinctBy { it.number.filter { c -> c.isDigit() } }
                .take(10)
        )
    }

    companion object {
        const val DEFAULT_SCREEN_OFF_DELAY_SECONDS = 30
        const val MIN_SCREEN_OFF_DELAY_SECONDS = 10
        const val MAX_SCREEN_OFF_DELAY_SECONDS = 300
        const val MIN_COUNTDOWN_SECONDS = 20
        const val MAX_COUNTDOWN_SECONDS = 300
    }
}

/** Session de verrouillage en cours, persistée pour survivre à un redémarrage du process. */
data class SessionInfo(
    val startedAt: Long,
    val endAt: Long,
    val tier: String,
    val source: String
) {
    fun isExpired(now: Long = System.currentTimeMillis()): Boolean = now >= endAt
}
