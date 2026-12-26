package com.example.tvremote

import android.view.InputDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PointerSupportTest {
    private val mouse = InputDevice.SOURCE_MOUSE
    private val mouseKeysArrows = InputDevice.SOURCE_MOUSE or InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_DPAD

    private fun judge(
        name: String,
        vendor: Int = 0,
        sources: Int = mouse,
        external: Boolean = true,
        qwerty: Boolean = false,
        axes: Boolean = false,
        mic: Boolean = false,
    ) = DeviceClassifier.judgePointer(PointerTraits(name, vendor, sources, external, qwerty, axes, mic))

    private fun descriptor(name: String, key: String = name) = DeviceDescriptor(
        id = 5, stableKey = key, name = name, vendorId = 0, productId = 0, isVirtual = false,
        isExternal = true, keyboardType = InputDevice.KEYBOARD_TYPE_NONE, sources = mouse,
    )

    @Test
    fun logitechReceiverThatMergesMediaKeysIsStillAMouse() {
        assertEquals(PointerVerdict.MOUSE, judge("Logitech USB Receiver", 0x046D, mouseKeysArrows))
        assertEquals(PointerVerdict.MOUSE, judge("Logitech USB Receiver Consumer Control", 0x046D, mouseKeysArrows))
        assertEquals(PointerVerdict.MOUSE, judge("Logitech M185", 0x046D, mouse, external = false))
    }

    @Test
    fun ownersCurrentMouseAndPlainMiceKeepWorking() {
        assertEquals(PointerVerdict.MOUSE, judge("Compx 2.4G Receiver Mouse", 0x25A7, 0x00002002))
        assertEquals(PointerVerdict.MOUSE, judge("Amazon Basics Mouse", 0x1234))
        assertEquals(PointerVerdict.MOUSE, judge("USB OPTICAL MOUSE", 0x0000))
    }

    @Test
    fun ownersRemotesAreNeverMice() {
        assertEquals(PointerVerdict.NO_POINTER, judge("SmartRC Consumer Control", 0, 0x81000311.toInt(), external = false, mic = true))
        assertEquals(PointerVerdict.NO_POINTER, judge("MStar Smart TV IR Receiver", 0, 0x301, external = false))
        assertEquals(PointerVerdict.NO_POINTER, judge("MTK TV KEYPAD", 0, 0x101, external = false))
    }

    @Test
    fun pointerRemotesAreNeverMiceEvenFromAMouseMaker() {
        assertEquals(PointerVerdict.REMOTE, judge("Xiaomi Remote", 0x2717, mouseKeysArrows))
        assertEquals(PointerVerdict.REMOTE, judge("SmartRC Mouse", 0, mouse))
        assertEquals(PointerVerdict.REMOTE, judge("Logitech Harmony Remote", 0x046D, mouseKeysArrows))
        assertEquals(PointerVerdict.REMOTE, judge("Logitech Device", 0x046D, mouse, mic = true))
        assertEquals(PointerVerdict.REMOTE, judge("2.4G Air Mouse", 0x1915, mouse))
        assertEquals(PointerVerdict.REMOTE, judge("Bluetooth Keypad", 0x1234, mouseKeysArrows, external = false))
    }

    @Test
    fun anyBrandOfMouseThatIsPluggedInOrPairedIsAccepted() {
        for (vendor in listOf(0, 0x1234, 0x1915, 0x248A, 0x25A7, 0x18F8, 0xFFFF)) {
            for (sources in listOf(mouse, mouse or InputDevice.SOURCE_KEYBOARD, mouseKeysArrows)) {
                for (name in listOf("", "2.4G Composite Device", "Wireless Receiver Consumer Control", "BT5.0 Mouse")) {
                    assertEquals("$name $vendor $sources", PointerVerdict.MOUSE, judge(name, vendor, sources))
                }
            }
        }
    }

    @Test
    fun anyBrandOfFullKeyboardIsAccepted() {
        val board = DeviceDescriptor(
            id = 8, stableKey = "x", name = "Zebronics Wireless Consumer Control", vendorId = 0x9999, productId = 1,
            isVirtual = false, isExternal = true, keyboardType = InputDevice.KEYBOARD_TYPE_ALPHABETIC,
            sources = InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_DPAD, hasQwertyKeys = true,
        )
        assertEquals(DeviceRole.KEYBOARD, DeviceClassifier.classify(board))
        assertEquals(DeviceRole.REMOTE, DeviceClassifier.classify(board.copy(name = "SmartRC Keypad", isExternal = false)))
    }

    @Test
    fun eachMouseButtonIsSentOnceAndOnlyAsItself() {
        val b = MouseButtons()
        // Android reports a right click as a touch first, then as a button press.
        assertEquals(listOf(0xA000), b.update(android.view.MotionEvent.BUTTON_SECONDARY, touching = true))
        assertEquals(emptyList<Int>(), b.update(android.view.MotionEvent.BUTTON_SECONDARY, touching = false))
        assertEquals(listOf(0x2000), b.update(0, touching = false))
        assertEquals(emptyList<Int>(), b.releaseAll())
        // A click without button details is a normal click.
        assertEquals(listOf(0x9000), b.update(0, touching = true))
        assertEquals(listOf(0x1000), b.releaseAll())
        // Side buttons are never clicks.
        assertEquals(emptyList<Int>(), b.update(android.view.MotionEvent.BUTTON_BACK, touching = true))
    }

    @Test
    fun wheelWorksForNotchedAndSmoothMice() {
        val w = WheelSteps(0x0200)
        assertEquals(0x0200 or 120, w.add(1f))
        assertEquals(0x0200 or 0x188, w.add(-1f))
        assertEquals(0x0200 or 15, w.add(0.125f))
        assertEquals(null, w.add(0f))
        assertEquals(0x0200 or 255, w.add(5f))
    }

    @Test
    fun pointersBuiltIntoTheTvAreAskedAboutNotGuessed() {
        assertEquals(PointerVerdict.UNSURE, judge("Paired pointer", 0x1915, mouseKeysArrows, external = false, axes = true))
        assertEquals(PointerVerdict.UNSURE, judge("Unnamed pointer", 0, mouse, external = false))
        // A keyboard with a touchpad has a full set of letters.
        assertEquals(PointerVerdict.MOUSE, judge("Mini Keyboard", 0x1234, mouseKeysArrows, qwerty = true))
    }

    @Test
    fun knownMakersKeyboardWithMergedNodeIsAKeyboard() {
        val k400 = DeviceDescriptor(
            id = 7, stableKey = "k400", name = "Logitech K400 Consumer Control", vendorId = 0x046D, productId = 1,
            isVirtual = false, isExternal = true, keyboardType = InputDevice.KEYBOARD_TYPE_ALPHABETIC,
            sources = mouseKeysArrows, hasQwertyKeys = true,
        )
        assertEquals(DeviceRole.KEYBOARD, DeviceClassifier.classify(k400))
        assertEquals(DeviceRole.REMOTE, DeviceClassifier.classify(k400.copy(name = "Logitech Voice Remote", hasQwertyKeys = false)))
    }

    @Test
    fun diagnosisPrefersTheAnswerTheUserCanActOn() {
        val unsure = listOf(descriptor("2.4G Composite Device", "key1"))
        assertEquals(
            MouseProblem.AskAboutDevice("2.4G Composite Device", "key1"),
            MouseDiagnosis.decide(unsure, hiddenPointerMoving = true, usbReceivers = listOf("Logitech")),
        )
        assertEquals(MouseProblem.AskAboutHiddenPointer, MouseDiagnosis.decide(emptyList(), true, listOf("Logitech")))
        assertEquals(MouseProblem.ReceiverWithoutMouse("Logitech"), MouseDiagnosis.decide(emptyList(), false, listOf("Logitech")))
        assertTrue(MouseDiagnosis.decide(emptyList(), false, emptyList()) is MouseProblem.NothingFound)
    }
}