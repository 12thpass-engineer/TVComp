package com.example.tvremote

import android.view.KeyCharacterMap
import android.view.KeyEvent

/**
 * Translates Android hardware KeyEvents to Windows Virtual-Key codes (plus KBD_EXT 0x0100
 * required by FreeRDP/WinPR scancode.c KBD4X) and provides safe, privacy-preserving
 * key classification and shortcut chords.
 */
object RdpKeyMapper {
    const val KBD_EXT = 0x0100

    const val VK_BACK = 0x08
    const val VK_TAB = 0x09
    const val VK_RETURN = 0x0D
    const val VK_PAUSE = 0x13
    const val VK_CAPITAL = 0x14
    const val VK_ESCAPE = 0x1B
    const val VK_SPACE = 0x20
    const val VK_PRIOR = 0x21
    const val VK_NEXT = 0x22
    const val VK_END = 0x23
    const val VK_HOME = 0x24
    const val VK_LEFT = 0x25
    const val VK_UP = 0x26
    const val VK_RIGHT = 0x27
    const val VK_DOWN = 0x28
    const val VK_SNAPSHOT = 0x2C
    const val VK_INSERT = 0x2D
    const val VK_DELETE = 0x2E
    const val VK_KEY_A = 0x41
    const val VK_KEY_R = 0x52
    const val VK_LWIN = 0x5B
    const val VK_RWIN = 0x5C
    const val VK_APPS = 0x5D
    const val VK_MULTIPLY = 0x6A
    const val VK_ADD = 0x6B
    const val VK_SUBTRACT = 0x6D
    const val VK_DECIMAL = 0x6E
    const val VK_DIVIDE = 0x6F
    const val VK_NUMLOCK = 0x90
    const val VK_SCROLL = 0x91
    const val VK_LSHIFT = 0xA0
    const val VK_RSHIFT = 0xA1
    const val VK_LCONTROL = 0xA2
    const val VK_RCONTROL = 0xA3
    const val VK_LMENU = 0xA4
    const val VK_RMENU = 0xA5

    val CHORD_START_MENU = intArrayOf(VK_LWIN or KBD_EXT)
    val CHORD_WIN_RUN = intArrayOf(VK_LWIN or KBD_EXT, VK_KEY_R)
    val CHORD_ALT_TAB = intArrayOf(VK_LMENU, VK_TAB)
    val CHORD_TASK_MANAGER = intArrayOf(VK_LCONTROL, VK_LSHIFT, VK_ESCAPE)
    val CHORD_CTRL_ALT_DELETE = intArrayOf(VK_LCONTROL, VK_LMENU, VK_DELETE or KBD_EXT)
    val TEST_PLAIN_KEYS = intArrayOf(VK_KEY_A, VK_RETURN)

    private const val LINUX_SCANCODE_ESC = 1

    fun normalizeKeyCode(keyCode: Int, scanCode: Int, role: DeviceRole): Int {
        // Some OEM BT keyboards / tablets map physical Esc (Linux scancode 1) to KEYCODE_BACK.
        if (scanCode == LINUX_SCANCODE_ESC && keyCode == KeyEvent.KEYCODE_BACK) {
            return KeyEvent.KEYCODE_ESCAPE
        }
        // Physical keyboards on Android often emit KEYCODE_BACK for their Esc key even without
        // Linux scanCode == 1 (e.g. scanCode 158). Remotes must keep KEYCODE_BACK for disconnect.
        if (role == DeviceRole.KEYBOARD && keyCode == KeyEvent.KEYCODE_BACK) {
            return KeyEvent.KEYCODE_ESCAPE
        }
        return keyCode
    }

    fun virtualKey(
        keyCode: Int,
        allowHomeAsWin: Boolean = false,
        role: DeviceRole = DeviceRole.KEYBOARD,
    ): Int = when (keyCode) {
        KeyEvent.KEYCODE_HOME -> if (allowHomeAsWin && role == DeviceRole.KEYBOARD) VK_LWIN or KBD_EXT else 0
        KeyEvent.KEYCODE_BACK -> if (role == DeviceRole.KEYBOARD) VK_ESCAPE else 0

        in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z ->
            0x41 + (keyCode - KeyEvent.KEYCODE_A)
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 ->
            0x30 + (keyCode - KeyEvent.KEYCODE_0)
        in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 ->
            0x70 + (keyCode - KeyEvent.KEYCODE_F1)
        in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 ->
            0x60 + (keyCode - KeyEvent.KEYCODE_NUMPAD_0)

        KeyEvent.KEYCODE_ENTER -> VK_RETURN
        KeyEvent.KEYCODE_DEL -> VK_BACK
        KeyEvent.KEYCODE_TAB -> VK_TAB
        KeyEvent.KEYCODE_SPACE -> VK_SPACE
        KeyEvent.KEYCODE_ESCAPE -> VK_ESCAPE

        // Extended keys in KBD4X MUST include KBD_EXT (0x0100) for WinPR GetVirtualScanCodeFromVirtualKeyCode
        KeyEvent.KEYCODE_DPAD_UP -> VK_UP or KBD_EXT
        KeyEvent.KEYCODE_DPAD_DOWN -> VK_DOWN or KBD_EXT
        KeyEvent.KEYCODE_DPAD_LEFT -> VK_LEFT or KBD_EXT
        KeyEvent.KEYCODE_DPAD_RIGHT -> VK_RIGHT or KBD_EXT
        KeyEvent.KEYCODE_MOVE_HOME -> VK_HOME or KBD_EXT
        KeyEvent.KEYCODE_MOVE_END -> VK_END or KBD_EXT
        KeyEvent.KEYCODE_PAGE_UP -> VK_PRIOR or KBD_EXT
        KeyEvent.KEYCODE_PAGE_DOWN -> VK_NEXT or KBD_EXT
        KeyEvent.KEYCODE_INSERT -> VK_INSERT or KBD_EXT
        KeyEvent.KEYCODE_FORWARD_DEL -> VK_DELETE or KBD_EXT
        KeyEvent.KEYCODE_SYSRQ -> VK_SNAPSHOT or KBD_EXT
        KeyEvent.KEYCODE_BREAK -> VK_PAUSE or KBD_EXT

        KeyEvent.KEYCODE_SHIFT_LEFT -> VK_LSHIFT
        KeyEvent.KEYCODE_SHIFT_RIGHT -> VK_RSHIFT
        KeyEvent.KEYCODE_CTRL_LEFT -> VK_LCONTROL
        KeyEvent.KEYCODE_CTRL_RIGHT -> VK_RCONTROL or KBD_EXT
        KeyEvent.KEYCODE_ALT_LEFT -> VK_LMENU
        KeyEvent.KEYCODE_ALT_RIGHT -> VK_RMENU or KBD_EXT
        KeyEvent.KEYCODE_META_LEFT -> VK_LWIN or KBD_EXT
        KeyEvent.KEYCODE_META_RIGHT -> VK_RWIN or KBD_EXT
        KeyEvent.KEYCODE_MENU -> if (role == DeviceRole.KEYBOARD) VK_APPS or KBD_EXT else 0

        KeyEvent.KEYCODE_CAPS_LOCK -> VK_CAPITAL
        KeyEvent.KEYCODE_SCROLL_LOCK -> VK_SCROLL
        KeyEvent.KEYCODE_NUM_LOCK -> VK_NUMLOCK

        KeyEvent.KEYCODE_NUMPAD_DIVIDE -> VK_DIVIDE or KBD_EXT
        KeyEvent.KEYCODE_NUMPAD_MULTIPLY -> VK_MULTIPLY
        KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> VK_SUBTRACT
        KeyEvent.KEYCODE_NUMPAD_ADD -> VK_ADD
        KeyEvent.KEYCODE_NUMPAD_DOT -> VK_DECIMAL
        KeyEvent.KEYCODE_NUMPAD_COMMA -> VK_DECIMAL
        KeyEvent.KEYCODE_NUMPAD_ENTER -> VK_RETURN or KBD_EXT

        KeyEvent.KEYCODE_COMMA -> 0xBC
        KeyEvent.KEYCODE_PERIOD -> 0xBE
        KeyEvent.KEYCODE_GRAVE -> 0xC0
        KeyEvent.KEYCODE_MINUS -> 0xBD
        KeyEvent.KEYCODE_EQUALS -> 0xBB
        KeyEvent.KEYCODE_LEFT_BRACKET -> 0xDB
        KeyEvent.KEYCODE_RIGHT_BRACKET -> 0xDD
        KeyEvent.KEYCODE_BACKSLASH -> 0xDC
        KeyEvent.KEYCODE_SEMICOLON -> 0xBA
        KeyEvent.KEYCODE_APOSTROPHE -> 0xDE
        KeyEvent.KEYCODE_SLASH -> 0xBF
        else -> 0
    }

    fun printableUnicode(
        vk: Int,
        unicodeChar: Int,
        isCtrlPressed: Boolean,
        isAltPressed: Boolean,
        isMetaPressed: Boolean,
    ): Int {
        if (vk != 0 || isCtrlPressed || isAltPressed || isMetaPressed) return 0
        if (unicodeChar <= 0 || (unicodeChar and KeyCharacterMap.COMBINING_ACCENT) != 0) return 0
        if (unicodeChar < 0x20 || unicodeChar in 0x7F..0x9F || unicodeChar > 0xFFFF) return 0
        return unicodeChar
    }

    fun isModifierOrLockKey(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_SHIFT_LEFT,
        KeyEvent.KEYCODE_SHIFT_RIGHT,
        KeyEvent.KEYCODE_CTRL_LEFT,
        KeyEvent.KEYCODE_CTRL_RIGHT,
        KeyEvent.KEYCODE_ALT_LEFT,
        KeyEvent.KEYCODE_ALT_RIGHT,
        KeyEvent.KEYCODE_META_LEFT,
        KeyEvent.KEYCODE_META_RIGHT,
        KeyEvent.KEYCODE_SYM,
        KeyEvent.KEYCODE_FUNCTION,
        KeyEvent.KEYCODE_CAPS_LOCK,
        KeyEvent.KEYCODE_NUM_LOCK,
        KeyEvent.KEYCODE_SCROLL_LOCK,
        -> true
        else -> false
    }

    fun isRepeatable(keyCode: Int): Boolean = !isModifierOrLockKey(keyCode) &&
        keyCode != KeyEvent.KEYCODE_SYSRQ &&
        keyCode != KeyEvent.KEYCODE_BREAK &&
        keyCode != KeyEvent.KEYCODE_HOME &&
        keyCode != KeyEvent.KEYCODE_BACK &&
        keyCode != KeyEvent.KEYCODE_MENU

    fun isSystemProtectedKey(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP,
        KeyEvent.KEYCODE_VOLUME_DOWN,
        KeyEvent.KEYCODE_VOLUME_MUTE,
        KeyEvent.KEYCODE_POWER,
        KeyEvent.KEYCODE_TV_POWER,
        KeyEvent.KEYCODE_SLEEP,
        KeyEvent.KEYCODE_WAKEUP,
        KeyEvent.KEYCODE_ASSIST,
        KeyEvent.KEYCODE_VOICE_ASSIST,
        KeyEvent.KEYCODE_CAMERA,
        KeyEvent.KEYCODE_HEADSETHOOK,
        KeyEvent.KEYCODE_MUTE,
        -> true
        else -> false
    }

    fun isNarrowMetaTarget(
        normalizedKeyCode: Int,
        originalKeyCode: Int,
        scanCode: Int,
        allowHomeAsWin: Boolean,
    ): Boolean = when {
        normalizedKeyCode == KeyEvent.KEYCODE_META_LEFT -> true
        normalizedKeyCode == KeyEvent.KEYCODE_META_RIGHT -> true
        originalKeyCode == KeyEvent.KEYCODE_BACK && scanCode == LINUX_SCANCODE_ESC -> true
        normalizedKeyCode == KeyEvent.KEYCODE_HOME && allowHomeAsWin -> true
        normalizedKeyCode == KeyEvent.KEYCODE_MENU -> true
        normalizedKeyCode == KeyEvent.KEYCODE_SYSRQ -> true
        normalizedKeyCode == KeyEvent.KEYCODE_BREAK -> true
        else -> false
    }

    /** Coarse, non-identifying key category for privacy-safe HUD/diagnostic display. */
    fun coarseCategory(keyCode: Int, role: DeviceRole): String {
        if (isSystemProtectedKey(keyCode)) return "SYS"
        if (role != DeviceRole.KEYBOARD) {
            return when (keyCode) {
                KeyEvent.KEYCODE_BACK -> "BACK_RMT"
                KeyEvent.KEYCODE_MENU -> "MENU_RMT"
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                -> "DPAD_RMT"
                else -> "RMT_OTHER"
            }
        }
        return when (keyCode) {
            in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> "ALPHA"
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> "DIGIT"
            in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> "FN"
            in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_ENTER -> "NUMPAD"
            KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT, KeyEvent.KEYCODE_HOME -> "META"
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BACK -> "ESC"
            KeyEvent.KEYCODE_ENTER -> "ENTER"
            KeyEvent.KEYCODE_SPACE -> "SPACE"
            KeyEvent.KEYCODE_DEL -> "BKSP"
            KeyEvent.KEYCODE_TAB -> "TAB"
            KeyEvent.KEYCODE_MENU -> "APPS"
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_MOVE_HOME,
            KeyEvent.KEYCODE_MOVE_END,
            KeyEvent.KEYCODE_PAGE_UP,
            KeyEvent.KEYCODE_PAGE_DOWN,
            KeyEvent.KEYCODE_INSERT,
            KeyEvent.KEYCODE_FORWARD_DEL,
            KeyEvent.KEYCODE_SYSRQ,
            KeyEvent.KEYCODE_BREAK,
            -> "EXT_NAV"
            KeyEvent.KEYCODE_COMMA,
            KeyEvent.KEYCODE_PERIOD,
            KeyEvent.KEYCODE_GRAVE,
            KeyEvent.KEYCODE_MINUS,
            KeyEvent.KEYCODE_EQUALS,
            KeyEvent.KEYCODE_LEFT_BRACKET,
            KeyEvent.KEYCODE_RIGHT_BRACKET,
            KeyEvent.KEYCODE_BACKSLASH,
            KeyEvent.KEYCODE_SEMICOLON,
            KeyEvent.KEYCODE_APOSTROPHE,
            KeyEvent.KEYCODE_SLASH,
            -> "PUNCT"
            else -> if (isModifierOrLockKey(keyCode)) "MOD" else "OTHER"
        }
    }
}
