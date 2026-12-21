package com.nuitverrouillee.app.core

import com.nuitverrouillee.app.data.NightSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class LockAnnounceTextTest {

    @Test
    fun `huit heures de verrou annoncees en heures`() {
        val eightHours = 8L * 3_600_000L
        assertEquals(
            "Verrouillage du téléphone pendant 8 heures.",
            LockAnnounceText.phrase(eightHours)
        )
    }

    @Test
    fun `duree non entiere annoncee en heures et minutes`() {
        val sevenAndHalf = (7 * 60 + 30) * 60_000L
        assertEquals(
            "Verrouillage du téléphone pendant 7 heures et 30 minutes.",
            LockAnnounceText.phrase(sevenAndHalf)
        )
    }

    @Test
    fun `singuliers et minutes seules`() {
        assertEquals(
            "Verrouillage du téléphone pendant 1 heure.",
            LockAnnounceText.phrase(3_600_000L)
        )
        assertEquals(
            "Verrouillage du téléphone pendant 1 heure et 1 minute.",
            LockAnnounceText.phrase(3_660_000L)
        )
        assertEquals(
            "Verrouillage du téléphone pendant 45 minutes.",
            LockAnnounceText.phrase(45 * 60_000L)
        )
        assertEquals(
            "Verrouillage du téléphone pendant 1 minute.",
            LockAnnounceText.phrase(20_000L)
        )
        assertEquals(
            "Verrouillage du téléphone pendant 2 heures et 5 minutes.",
            LockAnnounceText.durationText(125).let {
                "Verrouillage du téléphone pendant $it."
            }
        )
    }

    @Test
    fun `derive de la minute la plus proche pour les declenchements reels`() {
        val eightHoursMinus17ms = 8L * 3_600_000L - 17L
        assertEquals(
            "Verrouillage du téléphone pendant 8 heures.",
            LockAnnounceText.phrase(eightHoursMinus17ms)
        )
        val sevenHoursRemaining = 7L * 3_600_000L
        assertEquals(
            "Verrouillage du téléphone pendant 7 heures.",
            LockAnnounceText.phrase(sevenHoursRemaining)
        )
    }

    @Test
    fun `duree planifiee selon reglages et plafond de duree maximale`() {
        val eight = NightSettings(
            startMinutes = 23 * 60,
            endMinutes = 7 * 60,
            maxDurationHours = 9
        )
        assertEquals(480, LockAnnounceText.scheduledMinutes(eight))
        assertEquals(
            "Verrouillage du téléphone pendant 8 heures.",
            LockAnnounceText.scheduledPhrase(eight)
        )

        val defaultWindow = NightSettings(
            startMinutes = 23 * 60,
            endMinutes = 6 * 60 + 30,
            maxDurationHours = 12
        )
        assertEquals(
            "Verrouillage du téléphone pendant 7 heures et 30 minutes.",
            LockAnnounceText.scheduledPhrase(defaultWindow)
        )

        val capped = NightSettings(
            startMinutes = 23 * 60,
            endMinutes = 7 * 60,
            maxDurationHours = 6
        )
        assertEquals(
            "Verrouillage du téléphone pendant 6 heures.",
            LockAnnounceText.scheduledPhrase(capped)
        )
    }
}
