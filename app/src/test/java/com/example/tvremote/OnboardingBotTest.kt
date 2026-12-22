package com.example.tvremote

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingBotTest {
    @Test
    fun `bot progress advances smoothly across beats and onboarding steps`() {
        val beat0 = WelcomeOnboardingLogic.botProgressFraction(page = 0, introBeat = 0)
        val beat1 = WelcomeOnboardingLogic.botProgressFraction(page = 0, introBeat = 1)
        val step1 = WelcomeOnboardingLogic.botProgressFraction(page = 1, introBeat = 1)
        val step2 = WelcomeOnboardingLogic.botProgressFraction(page = 2, introBeat = 1)
        val step3 = WelcomeOnboardingLogic.botProgressFraction(page = 3, introBeat = 1)

        assertTrue(beat0 in 0.05f..0.2f)
        assertTrue(beat1 > beat0)
        assertTrue(step1 > beat1)
        assertTrue(step2 > step1)
        assertEquals(1.0f, step3, 0.001f)
    }

    @Test
    fun `typewriter helper clamps character reveal count safely`() {
        assertEquals(0, WelcomeOnboardingLogic.visibleCharCount(14, -0.5f))
        assertEquals(7, WelcomeOnboardingLogic.visibleCharCount(14, 0.5f))
        assertEquals(14, WelcomeOnboardingLogic.visibleCharCount(14, 1.5f))
        assertEquals(0, WelcomeOnboardingLogic.visibleCharCount(0, 0.5f))
    }

    @Test
    fun `highlighted bot phrase applies accent span only to target keyword`() {
        val accent = Color(0xFF7DD3FC)
        val phrase = WelcomeOnboardingLogic.buildHighlightedPhrase(
            prefix = "Hi, I'm ",
            highlight = "TVComp",
            suffix = "",
            visibleChars = 14,
            highlightColor = accent,
        )

        assertEquals("Hi, I'm TVComp", phrase.text)
        assertTrue(phrase.spanStyles.isNotEmpty())
        val highlightedChars = phrase.spanStyles.filter { it.item.color == accent }
        assertEquals("TVComp".length, highlightedChars.size)
    }

    @Test
    fun `each onboarding goal provides distinct tailored guidance`() {
        val titles = TvCompGoal.entries.map { it.title }.toSet()
        val tips = TvCompGoal.entries.map { it.tailoredTip }.toSet()
        assertEquals(3, titles.size)
        assertEquals(3, tips.size)
    }
}
