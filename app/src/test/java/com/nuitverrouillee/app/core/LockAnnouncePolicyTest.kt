package com.nuitverrouillee.app.core

import com.nuitverrouillee.app.data.NightSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockAnnouncePolicyTest {

    @Test
    fun `annonce au demarrage planifie quand mode et annonce sont actifs`() {
        val settings = NightSettings(enabled = true, lockAnnounceEnabled = true)
        assertTrue(LockAnnouncePolicy.shouldAnnounce(settings, sourceTest = false))
    }

    @Test
    fun `reste muette pour un verrou de test`() {
        val settings = NightSettings(enabled = true, lockAnnounceEnabled = true)
        assertFalse(LockAnnouncePolicy.shouldAnnounce(settings, sourceTest = true))
    }

    @Test
    fun `muette si l annonce ou le mode nuit est desactive`() {
        assertFalse(
            LockAnnouncePolicy.shouldAnnounce(
                NightSettings(enabled = true, lockAnnounceEnabled = false),
                sourceTest = false
            )
        )
        assertFalse(
            LockAnnouncePolicy.shouldAnnounce(
                NightSettings(enabled = false, lockAnnounceEnabled = true),
                sourceTest = false
            )
        )
    }
}
