package com.example.tvremote

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinRulesTest {
    @Test
    fun onlyFourDigitsMakeAPin() {
        assertTrue(PinRules.isValid("0042"))
        for (bad in listOf("", "123", "12345", "12a4", "\u0661234")) assertFalse(PinRules.isValid(bad))
    }

    @Test
    fun onlyTheSamePinMatches() {
        val salt = ByteArray(16) { it.toByte() }
        val stored = PinRules.hash("4821", salt)
        assertTrue(PinRules.matches("4821", salt, stored))
        assertFalse(PinRules.matches("4822", salt, stored))
        assertFalse(PinRules.matches("4821", ByteArray(16), stored))
    }

    @Test
    fun guessingGetsSlowerAndSlower() {
        for (n in 0..4) assertEquals(0L, PinRules.waitAfter(n))
        assertEquals(30_000L, PinRules.waitAfter(5))
        assertEquals(60_000L, PinRules.waitAfter(6))
        assertEquals(900_000L, PinRules.waitAfter(12))
        assertEquals(900_000L, PinRules.waitAfter(10_000))
    }

    @Test
    fun keyboardNumberKeysAndKeypadBothType() {
        assertEquals('7', PinRules.digitFor(KeyEvent.KEYCODE_7))
        assertEquals('0', PinRules.digitFor(KeyEvent.KEYCODE_NUMPAD_0))
        assertNull(PinRules.digitFor(KeyEvent.KEYCODE_A))
    }
}