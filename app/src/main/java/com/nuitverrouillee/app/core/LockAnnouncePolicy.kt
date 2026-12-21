package com.nuitverrouillee.app.core

import com.nuitverrouillee.app.data.NightSettings

/**
 * Décide si l'annonce vocale de verrouillage doit être prononcée au démarrage d'une session.
 *
 * Elle est jouée au début effectif du verrou (heure de début programmée) : modifier l'heure
 * de début décale donc l'annonce automatiquement, sans alarme séparée.
 * Le verrou de test reste silencieux.
 */
object LockAnnouncePolicy {

    fun shouldAnnounce(settings: NightSettings, sourceTest: Boolean): Boolean =
        settings.enabled && settings.lockAnnounceEnabled && !sourceTest
}
