package com.nuitverrouillee.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmergencyCodeTest {

    private val code = "4172908365"

    @Test
    fun `code correct accepte`() {
        val stored = EmergencyCode.create(code)
        assertTrue(EmergencyCode.verify(code, stored.salt, stored.hash))
    }

    @Test
    fun `code incorrect refuse`() {
        val stored = EmergencyCode.create(code)
        assertFalse(EmergencyCode.verify("4172908366", stored.salt, stored.hash))
    }

    @Test
    fun `sel altere refuse`() {
        val stored = EmergencyCode.create(code)
        assertFalse(EmergencyCode.verify(code, stored.salt + "AA", stored.hash))
    }

    @Test
    fun `hash ne contient jamais le code`() {
        val stored = EmergencyCode.create(code)
        assertNotEquals(code, stored.hash)
        assertFalse(stored.hash.contains(code))
    }

    @Test
    fun `deux sel differents pour le meme code`() {
        val a = EmergencyCode.create(code)
        val b = EmergencyCode.create(code)
        assertNotEquals(a.salt, b.salt)
        assertNotEquals(a.hash, b.hash)
        // Les deux restent valides : le sel est stocké avec le hash.
        assertTrue(EmergencyCode.verify(code, a.salt, a.hash))
        assertTrue(EmergencyCode.verify(code, b.salt, b.hash))
    }

    @Test
    fun `format 10 a 16 chiffres`() {
        assertFalse(EmergencyCode.isValidFormat("123456789"))
        assertTrue(EmergencyCode.isValidFormat("1234567890"))
        assertTrue(EmergencyCode.isValidFormat("1234567890123456"))
        assertFalse(EmergencyCode.isValidFormat("12345678901234567"))
        assertFalse(EmergencyCode.isValidFormat("12345678a0"))
    }

    @Test
    fun `sel de 16 octets encode`() {
        val stored = EmergencyCode.create(code)
        val salt = java.util.Base64.getDecoder().decode(stored.salt)
        assertEquals(16, salt.size)
    }
}
