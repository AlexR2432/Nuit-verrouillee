package com.nuitverrouillee.app.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TraceFileTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `trace limitee aux 50 dernieres entrees et persistante`() {
        val file = File(temp.root, "app_trace.log")
        var tick = 100L
        val trace = TraceFile(file, maxEntries = 50, clock = { tick++ })

        for (i in 1..60) {
            trace.recordDetail("action_$i", ok = true)
        }

        val entries = trace.read()
        assertEquals(50, entries.size)
        assertEquals("action_11", entries.first().action)
        assertEquals("action_60", entries.last().action)
        assertEquals(159L, entries.last().timestamp)

        val reread = TraceFile(file, maxEntries = 50).read()
        assertEquals(entries, reread)
    }

    @Test
    fun `trace enregistre succes et exception sans separateur ni saut de ligne`() {
        val file = File(temp.root, "app_trace.log")
        val trace = TraceFile(file, clock = { 42L })

        trace.record("setAlarmClock:START", ok = true)
        trace.record(
            "setExact:WATCHDOG",
            ok = false,
            exception = IllegalStateException("boom|line\nnext")
        )

        val entries = trace.read()
        assertEquals(2, entries.size)
        assertTrue(entries[0].ok)
        assertEquals("", entries[0].exception)
        assertFalse(entries[1].ok)
        assertEquals("setExact:WATCHDOG", entries[1].action)
        assertTrue(entries[1].exception.startsWith("IllegalStateException: boom"))
        assertFalse(entries[1].exception.contains('|'))
        assertFalse(entries[1].exception.contains('\n'))
    }

    @Test
    fun `trace vide puis effacee`() {
        val file = File(temp.root, "app_trace.log")
        val trace = TraceFile(file)
        assertTrue(trace.read().isEmpty())

        trace.recordDetail("ACCESSIBILITY_OFF", ok = false, detail = "trigger=BOOT_COMPLETED")
        assertEquals(1, trace.read().size)

        trace.clear()
        assertTrue(trace.read().isEmpty())
    }

    @Test
    fun `texte de trace lisible avec resultat et exception`() {
        val file = File(temp.root, "app_trace.log")
        val trace = TraceFile(file, clock = { 0L })
        trace.record("cancel:START", ok = true)
        trace.record("setAlarmClock:START", ok = false, exception = SecurityException("refus"))

        val text = trace.asText()
        assertTrue(text.contains("OK"))
        assertTrue(text.contains("ÉCHEC"))
        assertTrue(text.contains("cancel:START"))
        assertTrue(text.contains("SecurityException: refus"))
    }
}
