package com.nuitverrouillee.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleStateTest {

    @Test
    fun `alarme START connue armee si future et meme demarrage systeme`() {
        val state = StartAlarmState(triggerAt = 1_000L, bootCount = 4)
        assertTrue(state.isArmed(nowMillis = 999L, currentBootCount = 4))
        assertFalse(state.isArmed(nowMillis = 1_000L, currentBootCount = 4))
        assertFalse(state.isArmed(nowMillis = 1_001L, currentBootCount = 4))
    }

    @Test
    fun `alarme START oubliee apres redemarrage ou etat vide`() {
        val state = StartAlarmState(triggerAt = 1_000L, bootCount = 4)
        assertFalse(state.isArmed(nowMillis = 0L, currentBootCount = 5))
        assertFalse(StartAlarmState().isArmed(nowMillis = 0L, currentBootCount = -1))
    }

    @Test
    fun `rearmement a l ouverture seulement si actif et START non armee`() {
        assertTrue(ResumePolicy.shouldReschedule(enabled = true, startArmedKnown = false))
        assertFalse(ResumePolicy.shouldReschedule(enabled = true, startArmedKnown = true))
        assertFalse(ResumePolicy.shouldReschedule(enabled = false, startArmedKnown = false))
        assertFalse(ResumePolicy.shouldReschedule(enabled = false, startArmedKnown = true))
    }
}
