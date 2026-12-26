package com.example.tvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionSafetyTest {
    @Test
    fun aDifferentCertificateForAKnownComputerIsReportedAsChanged() {
        assertTrue(ServerTrust.isChanged(saved = "aa:bb", presented = "cc:dd", engineSaysChanged = false))
        assertFalse(ServerTrust.isChanged(saved = null, presented = "cc:dd", engineSaysChanged = false))
        assertTrue(ServerTrust.isChanged(saved = null, presented = "cc:dd", engineSaysChanged = true))
    }

    @Test
    fun onlyTheExactSavedCertificateIsTrusted() {
        assertTrue(ServerTrust.isTrusted("aa:bb", "aa:bb"))
        assertFalse(ServerTrust.isTrusted("aa:bb", "cc:dd"))
        assertFalse(ServerTrust.isTrusted(null, "aa:bb"))
        assertFalse(ServerTrust.isTrusted("", ""))
    }

    @Test
    fun screenUpdatesNeverLeaveTheBitmap() {
        assertEquals(ScreenRegion(10, 20, 30, 40), ScreenRegion.clip(10, 20, 30, 40, 1920, 1080))
        assertEquals(ScreenRegion(1900, 1070, 20, 10), ScreenRegion.clip(1900, 1070, 500, 500, 1920, 1080))
        assertEquals(ScreenRegion(0, 0, 5, 5), ScreenRegion.clip(-5, -5, 10, 10, 1920, 1080))
        assertNull(ScreenRegion.clip(5000, 0, 100, 100, 1920, 1080))
        assertNull(ScreenRegion.clip(0, 0, 0, 100, 1920, 1080))
        assertEquals(ScreenRegion(1, 1, 1919, 1079), ScreenRegion.clip(1, 1, Int.MAX_VALUE, Int.MAX_VALUE, 1920, 1080))
    }

    @Test
    fun legacySecurityAndClipboardStayOff() {
        val args = RdpConnectionArgs.build("10.0.0.5", 3389, "me\u0000\n", 1920, 1080)
        assertTrue(args.contains("/sec:rdp:off"))
        assertTrue(args.contains("-clipboard"))
        assertTrue(args.contains("/u:me"))
    }

    @Test
    fun legacyOnlyComputerIsAConnectionErrorNotAWrongPassword() {
        assertEquals(
            RdpDisconnectOutcome.CONNECTION_ERROR,
            RdpDisconnectClassifier.classifyStateEvent(
                state = "ConnectionFailure",
                errorString = "The connection failed at negotiating security settings.",
                didAuthenticate = false,
                everConnected = false,
            ),
        )
    }

    @Test
    fun legacyOnlyComputerGetsANextStep() {
        val text = RdpErrorText.explain("The connection failed at negotiating security settings.")
        assertTrue(text.contains("Network Level Authentication"))
        assertEquals("Other problem", RdpErrorText.explain("Other problem"))
    }

    @Test
    fun savedPasswordNeverFollowsAChangedComputerOrAccount() {
        val pc = Profile("1", "PC", "10.0.0.5", 3389, ".\\me", true)
        assertTrue(SavedPassword.stillApplies(pc, "10.0.0.5", 3389, ".\\ME"))
        assertFalse(SavedPassword.stillApplies(pc, "10.0.0.66", 3389, ".\\me"))
        assertFalse(SavedPassword.stillApplies(pc, "10.0.0.5", 3390, ".\\me"))
        assertFalse(SavedPassword.stillApplies(pc, "10.0.0.5", 3389, "other"))
        assertFalse(SavedPassword.stillApplies(null, "10.0.0.5", 3389, ".\\me"))
    }
}