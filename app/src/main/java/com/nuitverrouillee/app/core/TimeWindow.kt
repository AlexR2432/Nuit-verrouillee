package com.nuitverrouillee.app.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Calculs de fenêtre nocturne. Pur (aucun accès Android), donc testable.
 *
 * Le jour actif désigne la soirée de début : lundi actif = lundi 23:00 → mardi 06:30.
 */
object TimeWindow {

    data class Window(val start: ZonedDateTime, val end: ZonedDateTime) {
        fun contains(now: ZonedDateTime): Boolean = !now.isBefore(start) && now.isBefore(end)
    }

    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE)
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM 'à' HH:mm", Locale.FRANCE)

    fun durationMinutes(startMinutes: Int, endMinutes: Int): Int {
        var diff = endMinutes - startMinutes
        if (diff <= 0) diff += 1440
        return diff
    }

    fun formatTime(minutes: Int): String {
        val m = ((minutes % 1440) + 1440) % 1440
        return timeFormatter.format(LocalTime.of(m / 60, m % 60))
    }

    fun formatDateTime(zoned: ZonedDateTime): String =
        dateTimeFormatter.format(zoned).replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.FRANCE) else it.toString() }

    fun startAt(date: LocalDate, zone: ZoneId, startMinutes: Int): ZonedDateTime {
        val safe = ((startMinutes % 1440) + 1440) % 1440
        return date.atTime(safe / 60, safe % 60).atZone(zone)
    }

    fun activeWindow(
        now: ZonedDateTime,
        startMinutes: Int,
        endMinutes: Int,
        activeDays: Set<Int>
    ): Window? {
        val duration = durationMinutes(startMinutes, endMinutes).toLong()
        // Une fenêtre peut avoir commencé hier (ex. 23:00 → 06:30).
        for (dayOffset in 0..1) {
            val date = now.toLocalDate().minusDays(dayOffset.toLong())
            if (date.dayOfWeek.value !in activeDays) continue
            val start = startAt(date, now.zone, startMinutes)
            val end = start.plusMinutes(duration)
            if (!now.isBefore(start) && now.isBefore(end)) {
                return Window(start, end)
            }
        }
        return null
    }

    fun nextStart(
        now: ZonedDateTime,
        startMinutes: Int,
        endMinutes: Int,
        activeDays: Set<Int>
    ): ZonedDateTime? {
        // Si l'on est déjà dans la fenêtre, on renvoie la prochaine occurrence (pas celle en cours).
        val current = activeWindow(now, startMinutes, endMinutes, activeDays)
        val reference = if (current != null) current.end else now
        for (dayOffset in 0..8) {
            val date = reference.toLocalDate().plusDays(dayOffset.toLong())
            if (date.dayOfWeek.value !in activeDays) continue
            val start = startAt(date, reference.zone, startMinutes)
            if (start.isAfter(reference)) return start
        }
        return null
    }

    /** Fin réelle : heure de fin prévue, plafonnée par la durée maximale. */
    fun effectiveEnd(startMillis: Long, naturalEndMillis: Long, maxHours: Int): Long {
        val cap = startMillis + maxHours * 3_600_000L
        return minOf(naturalEndMillis, cap)
    }

    /**
     * Fin de suspension après une sortie d'urgence : uniquement si une fenêtre est en cours
     * (jusqu'à sa fin). Hors fenêtre, aucune suspension n'est posée : la prochaine nuit reste
     * planifiée normalement.
     */
    fun suspensionEnd(
        now: ZonedDateTime,
        startMinutes: Int,
        endMinutes: Int,
        activeDays: Set<Int>
    ): Long? = activeWindow(now, startMinutes, endMinutes, activeDays)
        ?.end
        ?.toInstant()
        ?.toEpochMilli()

    /**
     * Vrai si la suspension couvre encore la fenêtre en cours. Une valeur résiduelle plus courte
     * (ancienne version) ou hors fenêtre est ignorée : le verrou reste activable pour la nuit.
     */
    fun suspensionActive(
        untilMillis: Long,
        nowMillis: Long,
        window: Window?
    ): Boolean {
        if (window == null) return false
        val endMillis = window.end.toInstant().toEpochMilli()
        return untilMillis > nowMillis && untilMillis >= endMillis - 1_000L
    }

    fun now(): ZonedDateTime = ZonedDateTime.now()

    fun toMillis(zoned: ZonedDateTime): Long = zoned.toInstant().toEpochMilli()

    fun toZoned(millis: Long, zone: ZoneId = ZoneId.systemDefault()): ZonedDateTime =
        Instant.ofEpochMilli(millis).atZone(zone)

    fun isWeekend(date: LocalDate): Boolean =
        date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
}
