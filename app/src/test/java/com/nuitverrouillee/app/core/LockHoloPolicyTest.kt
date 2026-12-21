package com.nuitverrouillee.app.core

import com.nuitverrouillee.app.data.NightSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LockHoloPolicyTest {

    @Test
    fun `hologramme au demarrage seulement si ecran allume mode et annonce actifs`() {
        val settings = NightSettings(enabled = true, lockAnnounceEnabled = true)
        assertTrue(LockHoloPolicy.shouldShow(settings, sourceTest = false, screenVisible = true))
        assertFalse(LockHoloPolicy.shouldShow(settings, sourceTest = false, screenVisible = false))
    }

    @Test
    fun `hologramme masque pour un verrou de test ou un interrupteur coupe`() {
        val active = NightSettings(enabled = true, lockAnnounceEnabled = true)
        assertFalse(LockHoloPolicy.shouldShow(active, sourceTest = true, screenVisible = true))
        assertFalse(
            LockHoloPolicy.shouldShow(
                NightSettings(enabled = true, lockAnnounceEnabled = false),
                sourceTest = false,
                screenVisible = true
            )
        )
        assertFalse(
            LockHoloPolicy.shouldShow(
                NightSettings(enabled = false, lockAnnounceEnabled = true),
                sourceTest = false,
                screenVisible = true
            )
        )
    }

    @Test
    fun `duree d affichage plus longue quand la phrase tient en deux clips`() {
        assertEquals(5_400L, LockHoloPolicy.durationMs(480))
        assertEquals(5_400L, LockHoloPolicy.durationMs(45))
        assertEquals(4_750L, LockHoloPolicy.fadeStartMs(480))
        assertEquals(7_000L, LockHoloPolicy.durationMs(90))
        assertEquals(7_000L, LockHoloPolicy.durationMs(125))
        assertEquals(6_350L, LockHoloPolicy.fadeStartMs(90))
    }

    @Test
    fun `grand affichage de la duree`() {
        assertEquals("8 HEURES", LockHoloPolicy.headline(480))
        assertEquals("1 HEURE", LockHoloPolicy.headline(60))
        assertEquals("7 H 30", LockHoloPolicy.headline(450))
        assertEquals("1 H 05", LockHoloPolicy.headline(65))
        assertEquals("45 MINUTES", LockHoloPolicy.headline(45))
        assertEquals("1 MINUTE", LockHoloPolicy.headline(1))
        assertEquals("12 HEURES", LockHoloPolicy.headline(24 * 60))
        assertEquals("1 MINUTE", LockHoloPolicy.headline(0))
    }

    @Test
    fun `demande d hologramme consommee une seule fois et expiree`() {
        UiGuard.clearHolo()
        UiGuard.requestHolo(480, "auto", now = 1_000L)
        assertEquals(HoloCue(480, "auto"), UiGuard.takeHolo(now = 1_300L))
        assertNull(UiGuard.takeHolo(now = 1_400L))

        UiGuard.requestHolo(90, "boot", now = 2_000L)
        assertNull(UiGuard.takeHolo(now = 2_000L + UiGuard.HOLO_CUE_TTL_MS + 1L))

        UiGuard.requestHolo(45, "auto", now = 3_000L)
        UiGuard.clearHolo()
        assertNull(UiGuard.takeHolo(now = 3_100L))

        UiGuard.requestHolo(60, "manual", now = 4_000L)
        assertNotNull(UiGuard.takeHolo(now = 4_000L + UiGuard.HOLO_CUE_TTL_MS))
        UiGuard.clearHolo()
    }
}
