package com.nuitverrouillee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTest {

    @Test
    fun `valeurs par defaut ecran et teinte`() {
        val s = NightSettings()
        assertTrue(s.screenOffEnabled)
        assertEquals(30, s.screenOffDelaySeconds)
        assertEquals(AppTheme.DEFAULT_HUE, s.themeHue)
        assertEquals(216, s.themeHue)
    }

    @Test
    fun `delai d extinction borne entre 10 et 300 secondes`() {
        assertEquals(10, NightSettings(screenOffDelaySeconds = 3).normalized().screenOffDelaySeconds)
        assertEquals(10, NightSettings(screenOffDelaySeconds = -50).normalized().screenOffDelaySeconds)
        assertEquals(300, NightSettings(screenOffDelaySeconds = 999).normalized().screenOffDelaySeconds)
    }

    @Test
    fun `delai d extinction valide conserve et desactivation conservee`() {
        val s = NightSettings(screenOffEnabled = false, screenOffDelaySeconds = 120).normalized()
        assertFalse(s.screenOffEnabled)
        assertEquals(120, s.screenOffDelaySeconds)
    }

    @Test
    fun `compte a rebours minimum 20 secondes et maximum 300`() {
        assertEquals(20, NightSettings(countdownSeconds = 5).normalized().countdownSeconds)
        assertEquals(20, NightSettings(countdownSeconds = 20).normalized().countdownSeconds)
        assertEquals(60, NightSettings(countdownSeconds = 60).normalized().countdownSeconds)
        assertEquals(300, NightSettings(countdownSeconds = 999).normalized().countdownSeconds)
    }

    @Test
    fun `teinte normalisee sur 0 a 359 degres`() {
        assertEquals(350, NightSettings(themeHue = -10).normalized().themeHue)
        assertEquals(10, NightSettings(themeHue = 370).normalized().themeHue)
        assertEquals(0, NightSettings(themeHue = 360).normalized().themeHue)
        assertEquals(359, NightSettings(themeHue = 359).normalized().themeHue)
    }

    @Test
    fun `ancien theme inconnu retombe sur bleu`() {
        assertEquals(AppTheme.BLUE, AppTheme.fromName(null))
        assertEquals(AppTheme.BLUE, AppTheme.fromName(""))
        assertEquals(AppTheme.BLUE, AppTheme.fromName("ROSE"))
        assertEquals(AppTheme.DEFAULT_HUE, AppTheme.fromName("ROSE").hue)
    }

    @Test
    fun `ancien theme reconnu sans tenir compte de la casse`() {
        assertEquals(AppTheme.RED, AppTheme.fromName("RED"))
        assertEquals(AppTheme.VIOLET, AppTheme.fromName("violet"))
        assertEquals(AppTheme.ORANGE, AppTheme.fromName("Orange"))
        assertEquals(AppTheme.BLUE, AppTheme.fromName("BLUE"))
    }

    @Test
    fun `six anciens themes avec des libelles distincts et des teintes valides`() {
        val labels = AppTheme.entries.map { it.label }
        assertEquals(6, labels.size)
        assertEquals(labels.size, labels.toSet().size)
        assertTrue(AppTheme.entries.containsAll(
            listOf(AppTheme.BLUE, AppTheme.RED, AppTheme.GREEN, AppTheme.AMBER, AppTheme.VIOLET, AppTheme.ORANGE)
        ))
        assertTrue(AppTheme.entries.all { it.hue in 0..359 })
    }

    @Test
    fun `normalisation conserve la teinte choisie`() {
        val s = NightSettings(themeHue = 18).normalized()
        assertEquals(18, s.themeHue)
    }

    @Test
    fun `annonce vocale activee par defaut et desactivation conservee`() {
        assertTrue(NightSettings().lockAnnounceEnabled)
        val off = NightSettings(lockAnnounceEnabled = false, startMinutes = 22 * 60 + 15).normalized()
        assertFalse(off.lockAnnounceEnabled)
        assertEquals(22 * 60 + 15, off.startMinutes)
    }
}
