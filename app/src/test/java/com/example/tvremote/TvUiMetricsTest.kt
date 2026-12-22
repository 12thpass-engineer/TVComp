package com.example.tvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvUiMetricsTest {
    @Test
    fun `standard 1080p TV at normal font scale uses comfortable non-compact metrics`() {
        val m = computeTvUiMetrics(screenWidthDp = 960, screenHeightDp = 540, fontScale = 1.0f)

        assertFalse(m.compactWidth)
        assertFalse(m.compactHeight)
        assertFalse(m.compact)
        assertEquals(38, m.screenHDp)
        assertEquals(18, m.screenVDp)
        assertEquals(222, m.railWidthDp)
        assertTrue(m.showWizardSummary)
        assertEquals(1.0f, m.titleScale, 0.001f)
    }

    @Test
    fun `smaller 720p or 480dp TV triggers compact layout while preserving summary pane`() {
        val m = computeTvUiMetrics(screenWidthDp = 853, screenHeightDp = 480, fontScale = 1.0f)

        assertTrue(m.compactWidth)
        assertTrue(m.compactHeight)
        assertTrue(m.compact)
        assertEquals(24, m.screenHDp)
        assertEquals(14, m.screenVDp)
        assertEquals(196, m.railWidthDp)
        assertTrue(m.showWizardSummary)
        assertEquals(1.0f, m.titleScale, 0.001f)
    }

    @Test
    fun `ultra small TV screen hides wizard summary column and tightens rails and padding`() {
        val m = computeTvUiMetrics(screenWidthDp = 640, screenHeightDp = 420, fontScale = 1.0f)

        assertTrue(m.compact)
        assertEquals(18, m.screenHDp)
        assertEquals(10, m.screenVDp)
        assertEquals(184, m.railWidthDp)
        assertFalse(m.showWizardSummary)
        assertEquals(0.88f, m.titleScale, 0.001f)
    }

    @Test
    fun `large TV font scale tempers headings and triggers compact padding`() {
        val m = computeTvUiMetrics(screenWidthDp = 960, screenHeightDp = 540, fontScale = 1.35f)

        assertTrue(m.compactWidth)
        assertTrue(m.compactHeight)
        assertTrue(m.compact)
        assertTrue(m.titleScale < 0.9f)
        assertTrue(m.titleScale >= 0.72f)
    }

    @Test
    fun `medium TV with huge font scale collapses wizard summary pane to prevent field squeezing`() {
        val m = computeTvUiMetrics(screenWidthDp = 800, screenHeightDp = 480, fontScale = 1.4f)

        assertTrue(m.compact)
        assertFalse(m.showWizardSummary)
        assertEquals((1.15f / 1.4f), m.titleScale, 0.001f)
    }
}
