package com.nuitverrouillee.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class TimeWindowTest {

    private val zone: ZoneId = ZoneId.of("Europe/Paris")
    private val monday: LocalDate = LocalDate.of(2026, 1, 5) // lundi

    private fun at(date: LocalDate, hour: Int, minute: Int) =
        LocalDateTime.of(date, java.time.LocalTime.of(hour, minute)).atZone(zone)

    private val allDays = (1..7).toSet()

    @Test
    fun `duration traversant minuit`() {
        assertEquals(450, TimeWindow.durationMinutes(23 * 60, 6 * 60 + 30))
    }

    @Test
    fun `duration dans la meme journee`() {
        assertEquals(120, TimeWindow.durationMinutes(60, 180))
    }

    @Test
    fun `format des heures`() {
        assertEquals("23:00", TimeWindow.formatTime(23 * 60))
        assertEquals("06:30", TimeWindow.formatTime(6 * 60 + 30))
        assertEquals("00:00", TimeWindow.formatTime(24 * 60))
    }

    @Test
    fun `fenetre active apres minuit rattachee a la veille`() {
        val now = at(monday.plusDays(1), 2, 0)
        val window = TimeWindow.activeWindow(now, 23 * 60, 6 * 60 + 30, setOf(1))
        assertNotNull(window)
        assertTrue(window!!.contains(now))
        assertEquals(23, window.start.hour)
        assertEquals(monday, window.start.toLocalDate())
        assertEquals(6, window.end.hour)
        assertEquals(30, window.end.minute)
    }

    @Test
    fun `pas de fenetre en journee`() {
        val now = at(monday, 12, 0)
        assertNull(TimeWindow.activeWindow(now, 23 * 60, 6 * 60 + 30, setOf(1)))
    }

    @Test
    fun `jour non actif ne declenche pas`() {
        // Dimanche 02:00 : la fenetre aurait demarre samedi, non active.
        val sunday = monday.plusDays(6)
        val now = at(sunday, 2, 0)
        assertNull(TimeWindow.activeWindow(now, 23 * 60, 6 * 60 + 30, setOf(7)))
    }

    @Test
    fun `debut de soiree du jour actif`() {
        val now = at(monday, 23, 30)
        val window = TimeWindow.activeWindow(now, 23 * 60, 6 * 60 + 30, setOf(1))
        assertNotNull(window)
        assertTrue(window!!.contains(now))
    }

    @Test
    fun `prochaine activation depuis la journee`() {
        val now = at(monday, 12, 0)
        val next = TimeWindow.nextStart(now, 23 * 60, 6 * 60 + 30, setOf(1))
        assertNotNull(next)
        assertEquals(monday, next!!.toLocalDate())
        assertEquals(23, next.hour)
    }

    @Test
    fun `prochaine activation saute la fenetre en cours`() {
        // Mardi 02:00, fenetre de lundi en cours -> prochain lundi, pas lundi dernier.
        val tuesday = monday.plusDays(1)
        val now = at(tuesday, 2, 0)
        val next = TimeWindow.nextStart(now, 23 * 60, 6 * 60 + 30, setOf(1))
        assertNotNull(next)
        assertEquals(monday.plusDays(7), next!!.toLocalDate())
        assertEquals(23, next.hour)
    }

    @Test
    fun `plafond de duree maximale`() {
        val start = 1_000_000L
        val naturalEnd = start + 10 * 3_600_000L
        assertEquals(start + 2 * 3_600_000L, TimeWindow.effectiveEnd(start, naturalEnd, 2))
    }

    @Test
    fun `fin naturelle conservee sous le plafond`() {
        val start = 1_000_000L
        val naturalEnd = start + 3_600_000L
        assertEquals(naturalEnd, TimeWindow.effectiveEnd(start, naturalEnd, 12))
    }

    @Test
    fun `toutes les nuits de la semaine`() {
        val now = at(monday.plusDays(3), 1, 0)
        assertNotNull(TimeWindow.activeWindow(now, 22 * 60, 7 * 60, allDays))
    }

    @Test
    fun `suspension seulement pendant une fenetre active`() {
        val day = at(monday, 14, 0)
        assertNull(TimeWindow.suspensionEnd(day, 23 * 60, 6 * 60 + 30, allDays))

        val night = at(monday, 23, 30)
        val until = TimeWindow.suspensionEnd(night, 23 * 60, 6 * 60 + 30, allDays)
        assertNotNull(until)
        val window = TimeWindow.activeWindow(night, 23 * 60, 6 * 60 + 30, allDays)!!
        assertEquals(window.end.toInstant().toEpochMilli(), until)
    }

    @Test
    fun `suspension active couvre la fenetre en cours`() {
        val night = at(monday, 23, 30)
        val nowMillis = night.toInstant().toEpochMilli()
        val window = TimeWindow.activeWindow(night, 23 * 60, 6 * 60 + 30, allDays)!!
        val end = window.end.toInstant().toEpochMilli()
        assertTrue(TimeWindow.suspensionActive(end, nowMillis, window))
        assertTrue(TimeWindow.suspensionActive(end + 60_000L, nowMillis, window))
        assertTrue(!TimeWindow.suspensionActive(end - 60_000L, nowMillis, window))
    }

    @Test
    fun `suspension residuelle hors fenetre ou trop courte ignoree`() {
        val now = at(monday, 23, 0)
        val nowMillis = now.toInstant().toEpochMilli()
        val window = TimeWindow.activeWindow(now, 23 * 60, 6 * 60 + 30, allDays)!!
        // Ancienne valeur (sortie d'urgence hors fenêtre : +1 h, ici 23:30) : future mais
        // trop courte pour couvrir la fenêtre, elle ne doit pas bloquer 23:00.
        val staleSuspension = at(monday, 22, 30).toInstant().toEpochMilli() + 60 * 60_000L
        assertTrue(staleSuspension > nowMillis)
        assertTrue(!TimeWindow.suspensionActive(staleSuspension, nowMillis, window))
        // Hors fenêtre, même une valeur future ne suspend rien.
        assertTrue(!TimeWindow.suspensionActive(Long.MAX_VALUE, nowMillis, null))
        // Suspension expirée.
        assertTrue(!TimeWindow.suspensionActive(nowMillis - 1, nowMillis, window))
    }

    @Test
    fun `changer l heure de debut decale la prochaine activation`() {
        val now = at(monday, 12, 0)
        val before = TimeWindow.nextStart(now, 23 * 60, 7 * 60, allDays)
        val after = TimeWindow.nextStart(now, 22 * 60 + 15, 7 * 60, allDays)
        assertNotNull(before)
        assertNotNull(after)
        assertEquals(23, before!!.hour)
        assertEquals(0, before.minute)
        assertEquals(monday, before.toLocalDate())
        assertEquals(22, after!!.hour)
        assertEquals(15, after.minute)
        assertEquals(monday, after.toLocalDate())
    }
}
