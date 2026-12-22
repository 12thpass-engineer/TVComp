package com.example.tvremote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvUiSoundEffectsTest {
    @Test
    fun blocksSoundWhenDisabledOrUnloaded() {
        assertFalse(TvUiSoundEffects.shouldPlayUiSound(enabled = false, loaded = true, nowMs = 1000L, lastPlayedMs = 0L))
        assertFalse(TvUiSoundEffects.shouldPlayUiSound(enabled = true, loaded = false, nowMs = 1000L, lastPlayedMs = 0L))
    }

    @Test
    fun enforcesMinimumRateLimitGapBetweenRapidFocusMoves() {
        assertTrue(TvUiSoundEffects.shouldPlayUiSound(enabled = true, loaded = true, nowMs = 1000L, lastPlayedMs = 0L))
        assertFalse(TvUiSoundEffects.shouldPlayUiSound(enabled = true, loaded = true, nowMs = 1020L, lastPlayedMs = 1000L, minIntervalMs = 32L))
        assertTrue(TvUiSoundEffects.shouldPlayUiSound(enabled = true, loaded = true, nowMs = 1032L, lastPlayedMs = 1000L, minIntervalMs = 32L))
    }
}
