package com.example.tvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyCapturePolicyTest {
    @Test
    fun inactiveEventsPassThrough() {
        val p = KeyCapturePolicy()
        assertFalse(p.decide(1, 29, true, 0, false).consume)
        assertFalse(p.decide(1, 29, false, 0, false).consume)
    }

    @Test
    fun capturedPressIsNotDuplicatedAndReleaseIsBalanced() {
        val p = KeyCapturePolicy()
        assertEquals(KeyCapturePolicy.Decision(true, true), p.decide(1, 29, true, 0, true))
        assertEquals(KeyCapturePolicy.Decision(true, true), p.decide(1, 29, true, 1, true))
        assertEquals(KeyCapturePolicy.Decision(true, true), p.decide(1, 29, false, 0, true))
        assertFalse(p.decide(1, 29, false, 0, true).consume)
    }

    @Test
    fun focusLossConsumesTailWithoutForwardingToSession() {
        val p = KeyCapturePolicy()
        p.decide(1, 117, true, 0, true)
        assertEquals(KeyCapturePolicy.Decision(true, false), p.decide(1, 117, false, 0, false))
        assertFalse(p.decide(1, 117, true, 0, false).consume)
    }

    @Test
    fun activationMidPressDoesNotCaptureOrphanEvents() {
        val p = KeyCapturePolicy()
        p.decide(1, 29, true, 0, false)
        assertFalse(p.decide(1, 29, true, 1, true).consume)
        assertFalse(p.decide(1, 29, false, 0, true).consume)
    }

    @Test
    fun remoteDeviceReleaseDoesNotMatchKeyboardPress() {
        val p = KeyCapturePolicy()
        p.decide(1, 4, true, 0, true)
        assertFalse(p.decide(2, 4, false, 0, false).consume)
        assertTrue(p.decide(1, 4, false, 0, true).consume)
    }

    @Test
    fun droppedReleaseRecoversOnFreshPressOutsideSession() {
        val p = KeyCapturePolicy()
        assertEquals(KeyCapturePolicy.Decision(true, true), p.decide(1, 29, true, 0, true))
        // Previous UP was dropped; new DOWN (repeat=0) outside session must not be swallowed.
        assertEquals(KeyCapturePolicy.Decision(false, false), p.decide(1, 29, true, 0, false))
        assertEquals(KeyCapturePolicy.Decision(false, false), p.decide(1, 29, false, 0, false))
    }

    @Test
    fun rollbackPreventsOrphanConsumeAfterFailedForward() {
        val p = KeyCapturePolicy()
        assertEquals(KeyCapturePolicy.Decision(true, true), p.decide(1, 29, true, 0, true))
        p.rollback(1, 29)
        assertFalse(p.decide(1, 29, false, 0, true).consume)
    }

    @Test
    fun removeDeviceClearsOnlyMatchingDevice() {
        val p = KeyCapturePolicy()
        p.decide(1, 29, true, 0, true)
        p.decide(2, 30, true, 0, true)
        p.removeDevice(1)
        assertFalse(p.isConsumed(1, 29))
        assertTrue(p.isConsumed(2, 30))
    }
}
