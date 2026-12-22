package com.example.tvremote

import android.view.KeyCharacterMap
import android.view.KeyEvent
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RdpKeyMapperTest {
    @Test
    fun extendedKeysIncludeKbdExtFlagForWinPrScancodeLookup() {
        val extFlag = RdpKeyMapper.KBD_EXT
        assertEquals(0x26 or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_DPAD_UP))
        assertEquals(0x28 or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_DPAD_DOWN))
        assertEquals(0x25 or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_DPAD_LEFT))
        assertEquals(0x27 or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals(0x24 or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_MOVE_HOME))
        assertEquals(0x23 or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_MOVE_END))
        assertEquals(0x21 or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_PAGE_UP))
        assertEquals(0x22 or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_PAGE_DOWN))
        assertEquals(0x2D or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_INSERT))
        assertEquals(0x2E or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_FORWARD_DEL))
        assertEquals(0x2C or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_SYSRQ))
        assertEquals(0x13 or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_BREAK))
        assertEquals(0xA3 or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_CTRL_RIGHT))
        assertEquals(0xA5 or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_ALT_RIGHT))
        assertEquals(0x5B or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_META_LEFT))
        assertEquals(0x5C or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_META_RIGHT))
        assertEquals(0x5D or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_MENU, role = DeviceRole.KEYBOARD))
        assertEquals(0x6F or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_NUMPAD_DIVIDE))
        assertEquals(0x0D or extFlag, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_NUMPAD_ENTER))
    }

    @Test
    fun numpadCommaMapsToDecimalSupportedByKbd4t() {
        assertEquals(RdpKeyMapper.VK_DECIMAL, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_NUMPAD_COMMA))
    }

    @Test
    fun homeAndMenuAndBackRespectDeviceRoleAndHomePreference() {
        assertEquals(0, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_HOME, allowHomeAsWin = false, role = DeviceRole.KEYBOARD))
        assertEquals(0x15B, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_HOME, allowHomeAsWin = true, role = DeviceRole.KEYBOARD))
        assertEquals(0, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_HOME, allowHomeAsWin = true, role = DeviceRole.REMOTE))

        assertEquals(0x15D, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_MENU, role = DeviceRole.KEYBOARD))
        assertEquals(0, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_MENU, role = DeviceRole.REMOTE))

        assertEquals(RdpKeyMapper.VK_ESCAPE, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_BACK, role = DeviceRole.KEYBOARD))
        assertEquals(0, RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_BACK, role = DeviceRole.REMOTE))
        assertEquals(KeyEvent.KEYCODE_ESCAPE, RdpKeyMapper.normalizeKeyCode(KeyEvent.KEYCODE_BACK, scanCode = 1, role = DeviceRole.REMOTE))
    }

    @Test
    fun shortcutChordsUseLeftModifiersAndKbdExt() {
        assertArrayEquals(intArrayOf(0x15B), RdpKeyMapper.CHORD_START_MENU)
        assertArrayEquals(intArrayOf(0x15B, 0x52), RdpKeyMapper.CHORD_WIN_RUN)
        assertArrayEquals(intArrayOf(0xA4, 0x09), RdpKeyMapper.CHORD_ALT_TAB)
        assertArrayEquals(intArrayOf(0xA2, 0xA0, 0x1B), RdpKeyMapper.CHORD_TASK_MANAGER)
        assertArrayEquals(intArrayOf(0xA2, 0xA4, 0x12E), RdpKeyMapper.CHORD_CTRL_ALT_DELETE)
        assertArrayEquals(intArrayOf(0x41, 0x0D), RdpKeyMapper.TEST_PLAIN_KEYS)
    }

    @Test
    fun printableUnicodeRespectsModifiersControlCharsAndCombiningAccents() {
        assertEquals('€'.code, RdpKeyMapper.printableUnicode(vk = 0, unicodeChar = '€'.code, isCtrlPressed = false, isAltPressed = false, isMetaPressed = false))
        assertEquals(0, RdpKeyMapper.printableUnicode(vk = 0x41, unicodeChar = 'a'.code, isCtrlPressed = false, isAltPressed = false, isMetaPressed = false))
        assertEquals(0, RdpKeyMapper.printableUnicode(vk = 0, unicodeChar = 'c'.code, isCtrlPressed = true, isAltPressed = false, isMetaPressed = false))
        assertEquals(0, RdpKeyMapper.printableUnicode(vk = 0, unicodeChar = 0x0A, isCtrlPressed = false, isAltPressed = false, isMetaPressed = false))
        assertEquals(0, RdpKeyMapper.printableUnicode(vk = 0, unicodeChar = KeyCharacterMap.COMBINING_ACCENT or '`'.code, isCtrlPressed = false, isAltPressed = false, isMetaPressed = false))
    }

    @Test
    fun modifierAndLockKeysDoNotAutoRepeatWhileLettersDo() {
        assertTrue(RdpKeyMapper.isRepeatable(KeyEvent.KEYCODE_A))
        assertTrue(RdpKeyMapper.isRepeatable(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertTrue(RdpKeyMapper.isRepeatable(KeyEvent.KEYCODE_DEL))

        assertFalse(RdpKeyMapper.isRepeatable(KeyEvent.KEYCODE_SHIFT_LEFT))
        assertFalse(RdpKeyMapper.isRepeatable(KeyEvent.KEYCODE_CTRL_LEFT))
        assertFalse(RdpKeyMapper.isRepeatable(KeyEvent.KEYCODE_META_LEFT))
        assertFalse(RdpKeyMapper.isRepeatable(KeyEvent.KEYCODE_CAPS_LOCK))
        assertFalse(RdpKeyMapper.isRepeatable(KeyEvent.KEYCODE_NUM_LOCK))
    }

    @Test
    fun coarseCategoriesHideExactCharacters() {
        assertEquals("ALPHA", RdpKeyMapper.coarseCategory(KeyEvent.KEYCODE_A, DeviceRole.KEYBOARD))
        assertEquals("ALPHA", RdpKeyMapper.coarseCategory(KeyEvent.KEYCODE_Z, DeviceRole.KEYBOARD))
        assertEquals("DIGIT", RdpKeyMapper.coarseCategory(KeyEvent.KEYCODE_4, DeviceRole.KEYBOARD))
        assertEquals("META", RdpKeyMapper.coarseCategory(KeyEvent.KEYCODE_META_LEFT, DeviceRole.KEYBOARD))
        assertEquals("BACK_RMT", RdpKeyMapper.coarseCategory(KeyEvent.KEYCODE_BACK, DeviceRole.REMOTE))
        assertEquals("DPAD_RMT", RdpKeyMapper.coarseCategory(KeyEvent.KEYCODE_DPAD_CENTER, DeviceRole.REMOTE))
    }
}
