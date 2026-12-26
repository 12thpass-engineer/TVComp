package com.example.tvremote

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.InputDevice
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Which of the two apps this is. The TV rules, such as the mandatory keyboard and mouse, are TV only. */
internal object FormFactor {
    val isTv: Boolean = BuildConfig.IS_TV

    @Volatile private var tablet = false

    fun init(context: Context) {
        // The device's own screen, not the window or an attached monitor.
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
        val own = display?.let { context.applicationContext.createDisplayContext(it) } ?: context.applicationContext
        tablet = own.resources.configuration.smallestScreenWidthDp >= 600
    }

    /** How texts name this device. */
    val word: String get() = if (isTv) "TV" else if (tablet) "tablet" else "phone"
    val isTablet: Boolean get() = !isTv && tablet

    /** Handhelds need the window to report the on-screen keyboard's height. */
    @Suppress("DEPRECATION")
    val adjustMode: Int get() = if (isTv) 0 else WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE

    /** External full keyboard and external mouse; a phone's own buttons never count. */
    fun externalKeyboardAndMouse(): Pair<Boolean, Boolean> {
        var keyboard = false
        var mouse = false
        InputDevice.getDeviceIds().forEach { id ->
            val d = InputDevice.getDevice(id) ?: return@forEach
            if (d.isVirtual) return@forEach
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !d.isExternal) return@forEach
            if (d.supportsSource(InputDevice.SOURCE_KEYBOARD) &&
                d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC
            ) {
                keyboard = true
            }
            if (d.supportsSource(InputDevice.SOURCE_MOUSE)) mouse = true
        }
        return keyboard to mouse
    }
}

internal enum class TouchMode { TOUCHPAD, DIRECT }

/** AUTO follows the device: desktop layout in a desktop mode, touch layout otherwise. */
internal enum class ScreenMode { AUTO, TOUCH, DESKTOP }

/**
 * Finds desktop modes. There is no single Android API for them, so several independent signs are used
 * and none is required: Samsung DeX, Motorola, vivo, Huawei, Xiaomi, Lenovo and stock Android all show
 * at least one. The user can always choose by hand.
 */
internal object DesktopMode {
    class Signs(
        val makerSaysDesktop: Boolean,
        val deskUiMode: Boolean,
        val onOtherDisplay: Boolean,
        val wideWindow: Boolean,
        val mouse: Boolean,
    )

    fun decide(choice: ScreenMode, s: Signs): Boolean = when (choice) {
        ScreenMode.DESKTOP -> true
        ScreenMode.TOUCH -> false
        ScreenMode.AUTO -> s.makerSaysDesktop || s.deskUiMode || s.onOtherDisplay ||
            (s.wideWindow && s.mouse)
    }

    fun isActive(activity: Activity, choice: ScreenMode): Boolean {
        if (FormFactor.isTv) return false
        val config = activity.resources.configuration
        @Suppress("DEPRECATION")
        val displayId = activity.windowManager.defaultDisplay.displayId
        return decide(
            choice,
            Signs(
                makerSaysDesktop = samsungDex(config),
                deskUiMode = config.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_DESK,
                onOtherDisplay = displayId != Display.DEFAULT_DISPLAY,
                wideWindow = config.screenWidthDp >= 600,
                mouse = FormFactor.externalKeyboardAndMouse().second,
            ),
        )
    }

    /** Samsung's documented way to ask whether DeX is on; absent on other makers' devices. */
    private fun samsungDex(config: Configuration): Boolean = runCatching {
        val c = config.javaClass
        c.getField("SEM_DESKTOP_MODE_ENABLED").getInt(c) == c.getField("semDesktopModeEnabled").getInt(config)
    }.getOrDefault(false)
}

/** Choices a phone or tablet user can make. Read when a connection starts. */
internal class HandheldPrefs(private val context: Context) {
    private val prefs = context.getSharedPreferences("handheld_v1", Context.MODE_PRIVATE)

    var touchMode: TouchMode
        get() = when (prefs.getString("touch", null)) {
            "direct" -> TouchMode.DIRECT
            "touchpad" -> TouchMode.TOUCHPAD
            else -> if (FormFactor.isTablet) TouchMode.DIRECT else TouchMode.TOUCHPAD
        }
        set(value) = prefs.edit().putString("touch", if (value == TouchMode.DIRECT) "direct" else "touchpad").apply()

    var screenMode: ScreenMode
        get() = runCatching { ScreenMode.valueOf(prefs.getString("screen", null)!!) }.getOrDefault(ScreenMode.AUTO)
        set(value) = prefs.edit().putString("screen", value.name).apply()

    var microphone: Boolean
        get() = prefs.getBoolean("microphone", false)
        set(value) = prefs.edit().putBoolean("microphone", value).apply()

    var sound: Boolean
        get() = prefs.getBoolean("sound", true)
        set(value) = prefs.edit().putBoolean("sound", value).apply()

    var largeText: Boolean
        get() = prefs.getBoolean("large_text", true)
        set(value) = prefs.edit().putBoolean("large_text", value).apply()

    fun microphoneAllowed(): Boolean =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** The microphone is sent only when the user switched it on here and Android allows it. */
    val microphoneActive: Boolean get() = microphone && microphoneAllowed()
}

/** Size of the remote desktop for a window of this device. */
internal object RemoteSize {
    fun forWindow(width: Int, height: Int, smallScreen: Boolean): Pair<Int, Int> {
        // Computers are wide: a phone held upright still gets a wide desktop, shown smaller.
        val wide = maxOf(width, height).coerceAtLeast(1)
        val high = minOf(width, height).coerceAtLeast(1)
        val maxW = if (smallScreen) 1920.0 else 2560.0
        val maxH = if (smallScreen) 1080.0 else 1440.0
        val scale = minOf(1.0, maxW / wide, maxH / high)
        return even(wide * scale) to even(high * scale)
    }

    private fun even(v: Double): Int = (v.roundToInt().coerceIn(200, 8192)) and 1.inv()
}

/** Ctrl, Alt, Shift and Windows keys tapped on screen; they apply to the next key and then let go. */
internal object KeyLatch {
    val keys = mutableStateListOf<Int>()

    fun toggle(vk: Int) {
        if (!keys.remove(vk)) keys.add(vk)
    }

    fun take(): List<Int> = keys.toList().also { keys.clear() }
}

/** US keyboard position of a character, for shortcuts such as Ctrl+C typed on the on-screen keyboard. */
internal object AsciiKeys {
    class Key(val vk: Int, val shift: Boolean)

    private const val PLAIN = "`-=[]\\;',./"
    private const val SHIFTED = "~_+{}|:\"<>?"
    private val CODES = intArrayOf(0xC0, 0xBD, 0xBB, 0xDB, 0xDD, 0xDC, 0xBA, 0xDE, 0xBC, 0xBE, 0xBF)
    private const val DIGIT_SHIFT = ")!@#$%^&*("

    fun of(c: Char): Key? = when (c) {
        in 'a'..'z' -> Key(c - 'a' + 0x41, false)
        in 'A'..'Z' -> Key(c - 'A' + 0x41, true)
        in '0'..'9' -> Key(c - '0' + 0x30, false)
        ' ' -> Key(RdpKeyMapper.VK_SPACE, false)
        else -> {
            val plain = PLAIN.indexOf(c)
            val shifted = SHIFTED.indexOf(c)
            val digit = DIGIT_SHIFT.indexOf(c)
            when {
                plain >= 0 -> Key(CODES[plain], false)
                shifted >= 0 -> Key(CODES[shifted], true)
                digit >= 0 -> Key(0x30 + digit, true)
                else -> null
            }
        }
    }
}

/** On-screen keyboards rewrite the word being typed. This finds the smallest edit that does the same. */
internal object TextEdit {
    class Change(val deletes: Int, val insert: String)

    fun between(old: String, new: String): Change {
        val same = old.commonPrefixWith(new)
        val rest = old.substring(same.length)
        return Change(rest.codePointCount(0, rest.length), new.substring(same.length))
    }
}

internal interface TouchActions {
    fun moveBy(dx: Float, dy: Float)
    fun moveTo(x: Float, y: Float)
    fun button(right: Boolean, down: Boolean)
    fun scroll(dx: Float, dy: Float)
    fun zoom(factor: Float, x: Float, y: Float)
    fun pan(dx: Float, dy: Float)
    fun startHoldTimer()
    fun cancelHoldTimer()
    fun holdFeedback()
}

/**
 * Turns fingers into mouse actions.
 * Touchpad: slide moves the pointer, tap clicks, tap-then-slide or hold-then-slide drags.
 * Direct: tap clicks where you touch, slide drags, hold right-clicks.
 * Both: two-finger tap right-clicks, two-finger slide scrolls, pinch zooms.
 */
internal class TouchGestures(private val slop: Float, private val out: TouchActions) {
    private enum class State { IDLE, ONE, MOVING, DRAGGING, TWO, SCROLLING, PINCHING, DONE }

    var mode = TouchMode.TOUCHPAD
    private var state = State.IDLE
    private var startX = 0f
    private var startY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var startSpread = 0f
    private var lastSpread = 0f
    private var twoAtMs = 0L
    private var tapAtMs = -10_000L
    private var tapX = 0f
    private var tapY = 0f
    private var dragAfterTap = false

    fun down(x: Float, y: Float, atMs: Long) {
        state = State.ONE
        startX = x; startY = y; lastX = x; lastY = y
        dragAfterTap = mode == TouchMode.TOUCHPAD && atMs - tapAtMs < 280 && hypot(x - tapX, y - tapY) < slop * 6
        out.startHoldTimer()
    }

    fun secondDown(x1: Float, y1: Float, x2: Float, y2: Float, atMs: Long) {
        out.cancelHoldTimer()
        if (state == State.DRAGGING) out.button(right = false, down = false)
        state = State.TWO
        twoAtMs = atMs
        startX = (x1 + x2) / 2; startY = (y1 + y2) / 2
        lastX = startX; lastY = startY
        startSpread = hypot(x1 - x2, y1 - y2)
        lastSpread = startSpread
    }

    fun move(x: Float, y: Float) {
        if (state == State.ONE && hypot(x - startX, y - startY) > slop) {
            out.cancelHoldTimer()
            if (mode == TouchMode.DIRECT) out.moveTo(startX, startY)
            if (mode == TouchMode.DIRECT || dragAfterTap) {
                out.button(right = false, down = true)
                state = State.DRAGGING
            } else {
                state = State.MOVING
            }
        }
        if (state == State.MOVING || state == State.DRAGGING) {
            if (mode == TouchMode.DIRECT) out.moveTo(x, y) else out.moveBy(x - lastX, y - lastY)
            lastX = x; lastY = y
        }
    }

    fun moveTwo(x1: Float, y1: Float, x2: Float, y2: Float) {
        val cx = (x1 + x2) / 2
        val cy = (y1 + y2) / 2
        val spread = hypot(x1 - x2, y1 - y2)
        if (state == State.TWO) {
            if (abs(spread - startSpread) > slop * 2) {
                state = State.PINCHING
                lastSpread = spread
            } else if (hypot(cx - startX, cy - startY) > slop) {
                state = State.SCROLLING
            }
        }
        when (state) {
            State.SCROLLING -> out.scroll(cx - lastX, cy - lastY)
            State.PINCHING -> {
                out.pan(cx - lastX, cy - lastY)
                if (lastSpread > 1f && spread > 1f) out.zoom(spread / lastSpread, cx, cy)
                lastSpread = spread
            }
            else -> return
        }
        lastX = cx; lastY = cy
    }

    /** One of several fingers was lifted. The rest of the touch is ignored. */
    fun secondUp(atMs: Long) {
        if (state == State.TWO && atMs - twoAtMs < 400) {
            if (mode == TouchMode.DIRECT) out.moveTo(startX, startY)
            click(right = true)
        }
        state = State.DONE
    }

    fun up(atMs: Long) {
        out.cancelHoldTimer()
        when (state) {
            State.ONE -> {
                if (mode == TouchMode.DIRECT) out.moveTo(startX, startY)
                click(right = false)
                tapAtMs = atMs; tapX = startX; tapY = startY
            }
            State.DRAGGING -> out.button(right = false, down = false)
            else -> Unit
        }
        state = State.IDLE
    }

    fun held() {
        if (state != State.ONE) return
        out.holdFeedback()
        if (mode == TouchMode.DIRECT) {
            out.moveTo(startX, startY)
            click(right = true)
            state = State.DONE
        } else {
            out.button(right = false, down = true)
            state = State.DRAGGING
        }
    }

    fun cancel() {
        out.cancelHoldTimer()
        if (state == State.DRAGGING) out.button(right = false, down = false)
        state = State.IDLE
    }

    private fun click(right: Boolean) {
        out.button(right, down = true)
        out.button(right, down = false)
    }
}

/** Where the remote picture sits in the view: fitted, zoomed, and moved clear of the on-screen keyboard. */
internal class PictureFrame {
    var zoom = 1f
        private set
    var left = 0f
        private set
    var top = 0f
        private set
    var scale = 1f
        private set

    fun layout(viewW: Int, viewH: Int, covered: Int, picW: Int, picH: Int) {
        if (viewW <= 0 || viewH <= 0 || picW <= 0 || picH <= 0) return
        scale = minOf(viewW.toFloat() / picW, viewH.toFloat() / picH) * zoom
        left = place(left, picW * scale, viewW.toFloat())
        top = place(top, picH * scale, (viewH - covered).coerceAtLeast(1).toFloat())
    }

    private fun place(offset: Float, size: Float, room: Float): Float =
        if (size <= room) (room - size) / 2 else offset.coerceIn(room - size, 0f)

    fun zoomBy(factor: Float, x: Float, y: Float) {
        val next = (zoom * factor).coerceIn(1f, 5f)
        val real = next / zoom
        zoom = next
        left = x - (x - left) * real
        top = y - (y - top) * real
    }

    fun panBy(dx: Float, dy: Float) {
        left += dx
        top += dy
    }

    /** Moves the picture so a point of it stays in the uncovered part of the view. */
    fun reveal(px: Float, py: Float, viewW: Int, visibleH: Int, margin: Float) {
        val x = left + px * scale
        val y = top + py * scale
        left += (margin - x).coerceAtLeast(0f) - (x - (viewW - margin)).coerceAtLeast(0f)
        top += (margin - y).coerceAtLeast(0f) - (y - (visibleH - margin)).coerceAtLeast(0f)
    }
}

/** Compose-visible state of the running session on a handheld. */
internal object HandheldSession {
    var touchMode by mutableStateOf(TouchMode.TOUCHPAD)
    var microphoneOn by mutableStateOf(false)
    var desktop by mutableStateOf(false)
}