package com.example.tvremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandheldSupportTest {
    private class Log : TouchActions {
        val events = mutableListOf<String>()
        override fun moveBy(dx: Float, dy: Float) { events += "by ${dx.toInt()},${dy.toInt()}" }
        override fun moveTo(x: Float, y: Float) { events += "to ${x.toInt()},${y.toInt()}" }
        override fun button(right: Boolean, down: Boolean) { events += (if (right) "R" else "L") + (if (down) "+" else "-") }
        override fun scroll(dx: Float, dy: Float) { events += "scroll ${dy.toInt()}" }
        override fun zoom(factor: Float, x: Float, y: Float) { events += "zoom" }
        override fun pan(dx: Float, dy: Float) = Unit
        override fun startHoldTimer() = Unit
        override fun cancelHoldTimer() = Unit
        override fun holdFeedback() { events += "buzz" }
    }

    private fun gestures(mode: TouchMode, run: TouchGestures.() -> Unit): List<String> {
        val log = Log()
        TouchGestures(10f, log).apply { this.mode = mode }.run()
        return log.events
    }

    @Test
    fun touchpadTapSlideAndDrag() {
        assertEquals(listOf("L+", "L-"), gestures(TouchMode.TOUCHPAD) { down(50f, 50f, 0); up(80) })
        assertEquals(listOf("by 20,0", "by 5,5"), gestures(TouchMode.TOUCHPAD) { down(0f, 0f, 0); move(20f, 0f); move(25f, 5f); up(300) })
        assertEquals(
            listOf("L+", "L-", "L+", "by 30,0", "L-"),
            gestures(TouchMode.TOUCHPAD) { down(0f, 0f, 0); up(60); down(0f, 0f, 150); move(30f, 0f); up(600) },
        )
        assertEquals(
            listOf("buzz", "L+", "by 30,0", "L-"),
            gestures(TouchMode.TOUCHPAD) { down(0f, 0f, 0); held(); move(30f, 0f); up(900) },
        )
    }

    @Test
    fun directTouchActsWhereTheFingerIs() {
        assertEquals(listOf("to 50,60", "L+", "L-"), gestures(TouchMode.DIRECT) { down(50f, 60f, 0); up(80) })
        assertEquals(listOf("buzz", "to 50,60", "R+", "R-"), gestures(TouchMode.DIRECT) { down(50f, 60f, 0); held(); up(900) })
        assertEquals(
            listOf("to 0,0", "L+", "to 40,0", "L-"),
            gestures(TouchMode.DIRECT) { down(0f, 0f, 0); move(40f, 0f); up(300) },
        )
    }

    @Test
    fun twoFingersRightClickScrollOrZoom() {
        assertEquals(
            listOf("R+", "R-"),
            gestures(TouchMode.TOUCHPAD) { down(0f, 0f, 0); secondDown(0f, 0f, 100f, 0f, 30); secondUp(150); up(160) },
        )
        assertEquals(
            listOf("scroll 40"),
            gestures(TouchMode.TOUCHPAD) { down(0f, 0f, 0); secondDown(0f, 0f, 100f, 0f, 30); moveTwo(0f, 40f, 100f, 40f); secondUp(300); up(310) },
        )
        assertEquals(
            listOf("zoom", "zoom"),
            gestures(TouchMode.DIRECT) {
                down(0f, 0f, 0); secondDown(0f, 0f, 100f, 0f, 30)
                moveTwo(-30f, 0f, 130f, 0f); moveTwo(-50f, 0f, 150f, 0f); secondUp(500); up(510)
            },
        )
    }

    @Test
    fun aDragNeverLeavesTheButtonPressed() {
        assertEquals("L-", gestures(TouchMode.DIRECT) { down(0f, 0f, 0); move(40f, 0f); cancel() }.last())
        assertEquals("L-", gestures(TouchMode.DIRECT) { down(0f, 0f, 0); move(40f, 0f); secondDown(40f, 0f, 90f, 0f, 50) }.last())
    }

    @Test
    fun remoteDesktopIsWideEvenAndLimited() {
        assertEquals(1920 to 864, RemoteSize.forWindow(1260, 2800, smallScreen = true))
        assertEquals(1920 to 1080, RemoteSize.forWindow(1920, 1080, smallScreen = false))
        assertEquals(2560 to 1440, RemoteSize.forWindow(3840, 2160, smallScreen = false))
        assertEquals(1000 to 700, RemoteSize.forWindow(1001, 701, smallScreen = false))
    }

    @Test
    fun pictureStaysInViewAndClearOfTheKeyboard() {
        val f = PictureFrame()
        f.layout(2000, 1000, 0, 1000, 500)
        assertEquals(2f, f.scale, 0.001f)
        assertEquals(0f, f.top, 0.001f)
        // Keyboard covers the lower half; the pointer near the bottom must move above it.
        f.layout(2000, 1000, 500, 1000, 500)
        f.reveal(500f, 480f, 2000, 500, 40f)
        f.layout(2000, 1000, 500, 1000, 500)
        assertTrue(f.top + 480f * f.scale <= 500f)
        // Zooming out fully puts it back.
        f.zoomBy(3f, 0f, 0f); f.zoomBy(0.1f, 0f, 0f)
        f.layout(2000, 1000, 0, 1000, 500)
        assertEquals(1f, f.zoom, 0.001f)
        assertEquals(0f, f.left, 0.001f)
    }

    @Test
    fun onScreenKeyboardEdits() {
        TextEdit.between("helo", "hello").let { assertEquals(1, it.deletes); assertEquals("lo", it.insert) }
        TextEdit.between("", "a").let { assertEquals(0, it.deletes); assertEquals("a", it.insert) }
        TextEdit.between("ab", "ab").let { assertEquals(0, it.deletes); assertEquals("", it.insert) }
    }

    @Test
    fun shortcutsFindTheirKeys() {
        assertEquals(0x43, AsciiKeys.of('c')!!.vk)
        assertTrue(AsciiKeys.of('C')!!.shift)
        assertEquals(0x32, AsciiKeys.of('@')!!.vk)
        assertFalse(AsciiKeys.of('/')!!.shift)
        assertNull(AsciiKeys.of('\u0928'))
    }

    @Test
    fun desktopModeIsFoundOnAnyMakersDeviceAndCanBeOverridden() {
        fun signs(maker: Boolean = false, desk: Boolean = false, other: Boolean = false, wide: Boolean = false, mouse: Boolean = false) =
            DesktopMode.Signs(maker, desk, other, wide, mouse)
        val auto = ScreenMode.AUTO
        assertFalse(DesktopMode.decide(auto, signs()))
        assertFalse("a tablet alone is not a desktop", DesktopMode.decide(auto, signs(wide = true)))
        assertFalse("a mouse on an upright phone is not a desktop", DesktopMode.decide(auto, signs(mouse = true)))
        assertTrue(DesktopMode.decide(auto, signs(maker = true)))
        assertTrue(DesktopMode.decide(auto, signs(desk = true)))
        assertTrue(DesktopMode.decide(auto, signs(other = true)))
        assertTrue(DesktopMode.decide(auto, signs(wide = true, mouse = true)))
        assertTrue(DesktopMode.decide(ScreenMode.DESKTOP, signs()))
        assertFalse(DesktopMode.decide(ScreenMode.TOUCH, signs(maker = true, other = true)))
    }

    @Test
    fun microphoneIsOnlySentWhenAskedFor() {
        val off = RdpConnectionArgs.build("h", 3389, "u", 1920, 1080)
        assertFalse(off.any { it.startsWith("/microphone") })
        val on = RdpConnectionArgs.build("h", 3389, "u", 1920, 1080, microphone = true, scalePercent = 150, liveResize = true)
        assertTrue("/microphone" in on && "/scale-desktop:150" in on && "/dynamic-resolution" in on)
        assertTrue("/sec:rdp:off" in on && "-clipboard" in on)
    }
}