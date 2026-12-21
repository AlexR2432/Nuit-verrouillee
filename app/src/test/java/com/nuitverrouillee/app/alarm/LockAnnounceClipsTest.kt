package com.nuitverrouillee.app.alarm

import com.nuitverrouillee.app.R
import com.nuitverrouillee.app.core.LockAnnounceText
import org.junit.Assert.assertEquals
import org.junit.Test

class LockAnnounceClipsTest {

    @Test
    fun `huit heures utilise le clip complet de 8 heures`() {
        assertEquals(listOf(R.raw.lock_announce_h_8), LockAnnounceClips.clipsFor(8 * 60))
    }

    @Test
    fun `une heure trente enchaines le clip heures et le clip minutes`() {
        assertEquals(
            listOf(R.raw.lock_announce_he_1, R.raw.lock_announce_m_30),
            LockAnnounceClips.clipsFor(90)
        )
    }

    @Test
    fun `moins d une heure utilise la phrase complete en minutes`() {
        assertEquals(listOf(R.raw.lock_announce_only_45), LockAnnounceClips.clipsFor(45))
        assertEquals(listOf(R.raw.lock_announce_only_2), LockAnnounceClips.clipsFor(2))
    }

    @Test
    fun `duree plafonnee a douze heures`() {
        assertEquals(listOf(R.raw.lock_announce_h_12), LockAnnounceClips.clipsFor(20 * 60))
    }

    @Test
    fun `le son de demarrage precede la phrase et le decoupage suit clipCount`() {
        assertEquals(R.raw.lock_holo_boot, LockAnnounceClips.INTRO)
        for (minutes in listOf(1, 2, 45, 59, 60, 61, 90, 125, 480, 719, 720, 1_000)) {
            assertEquals(
                LockAnnounceText.clipCount(minutes),
                LockAnnounceClips.clipsFor(minutes).size
            )
        }
    }
}
