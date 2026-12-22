package com.example.tvremote

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import java.util.concurrent.ConcurrentHashMap

enum class DeviceRole {
    KEYBOARD,
    REMOTE,
    VIRTUAL,
    OTHER,
    MOUSE,
    IGNORED,
}

/** Per-device manual role. Stored by [name] in prefs; unknown stored values fall back to AUTO. */
enum class DeviceRoleOverride(val label: String) {
    AUTO("Auto"),
    KEYBOARD("Keyboard"),
    MOUSE("Mouse"),
    REMOTE("TV remote"),
    IGNORE("Ignore");

    /** UI cycle order: Auto -> Keyboard -> Mouse -> TV remote -> Ignore -> Auto. */
    fun next(): DeviceRoleOverride = when (this) {
        AUTO -> KEYBOARD
        KEYBOARD -> MOUSE
        MOUSE -> REMOTE
        REMOTE -> IGNORE
        IGNORE -> AUTO
    }
}

data class DeviceDescriptor(
    val id: Int,
    val stableKey: String,
    val name: String,
    val vendorId: Int,
    val productId: Int,
    val isVirtual: Boolean,
    val isExternal: Boolean,
    val keyboardType: Int,
    val sources: Int,
    val hasQwertyKeys: Boolean = false,
)

data class ClassifiedDevice(
    val descriptor: DeviceDescriptor,
    val role: DeviceRole,
    val override: DeviceRoleOverride,
    /** True when [DeviceClassifier.isMouseDevice] says this node acts as a mouse (may also be a keyboard). */
    val isMouse: Boolean = false,
)

/** Plain-language effective role for device lists (reflects overrides, Mouse and Ignored). */
fun ClassifiedDevice.effectiveRoleLabel(): String = when {
    role == DeviceRole.IGNORED -> "Ignored"
    role == DeviceRole.KEYBOARD -> if (isMouse) "Keyboard + Mouse ✓" else "Keyboard ✓"
    role == DeviceRole.MOUSE || isMouse -> "Mouse ✓"
    role == DeviceRole.REMOTE -> "TV remote"
    else -> "Accessory"
}

/**
 * Classifies input devices into KEYBOARD, REMOTE, MOUSE, IGNORED, VIRTUAL, or OTHER without trusting
 * OEM KEYBOARD_TYPE_ALPHABETIC alone (for example, Hisense TV IR receivers report ALPHABETIC).
 */
object DeviceClassifier {
    private val QWERTY_SAMPLE_KEYS = intArrayOf(
        KeyEvent.KEYCODE_Q,
        KeyEvent.KEYCODE_A,
        KeyEvent.KEYCODE_Z,
        KeyEvent.KEYCODE_SPACE,
        KeyEvent.KEYCODE_ENTER,
    )

    fun classify(
        device: DeviceDescriptor?,
        override: DeviceRoleOverride = DeviceRoleOverride.AUTO,
    ): DeviceRole {
        if (device == null || device.isVirtual || device.id < 0) return DeviceRole.VIRTUAL
        if (override == DeviceRoleOverride.IGNORE) return DeviceRole.IGNORED
        if (override == DeviceRoleOverride.MOUSE) return DeviceRole.MOUSE
        if (override == DeviceRoleOverride.KEYBOARD) return DeviceRole.KEYBOARD
        if (override == DeviceRoleOverride.REMOTE) return DeviceRole.REMOTE

        val lowerName = device.name.lowercase()
        // A full QWERTY board from a keyboard/mouse maker is a keyboard, even when its receiver
        // merges media keys and arrows into one node (Logitech Unifying/Bolt, K400 and similar).
        if (PeripheralVendors.isKnown(device.vendorId) && device.hasQwertyKeys &&
            hasSource(device.sources, InputDevice.SOURCE_KEYBOARD) && !hasHardRemoteName(lowerName)
        ) {
            return DeviceRole.KEYBOARD
        }
        val supportsKeyboard = hasSource(device.sources, InputDevice.SOURCE_KEYBOARD)
        val supportsDpad = hasSource(device.sources, InputDevice.SOURCE_DPAD)
        val supportsGamepad = hasSource(device.sources, InputDevice.SOURCE_GAMEPAD) ||
            hasSource(device.sources, InputDevice.SOURCE_JOYSTICK)
        val supportsMouse = hasSource(device.sources, InputDevice.SOURCE_MOUSE)

        if (!supportsKeyboard) {
            return if (supportsDpad) DeviceRole.REMOTE else DeviceRole.OTHER
        }

        if (looksLikeTvRemoteName(lowerName) && !device.hasQwertyKeys) {
            return DeviceRole.REMOTE
        }

        // Built-in TV receivers/controllers are remotes unless they prove to be a real QWERTY board
        // with no TV-remote characteristics.
        if (!device.isExternal) {
            if (supportsDpad || looksLikeTvRemoteName(lowerName) || !device.hasQwertyKeys) {
                return DeviceRole.REMOTE
            }
        }

        if (supportsGamepad && !device.hasQwertyKeys) {
            return DeviceRole.OTHER
        }

        if (device.hasQwertyKeys && ((device.isExternal && !supportsDpad) || !looksLikeTvRemoteName(lowerName))) {
            return DeviceRole.KEYBOARD
        }

        if (device.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC) {
            if (device.isExternal && !supportsDpad && !looksLikeTvRemoteName(lowerName)) {
                return DeviceRole.KEYBOARD
            }
            return DeviceRole.REMOTE
        }

        if (supportsMouse && !device.hasQwertyKeys) {
            return DeviceRole.OTHER
        }

        if (supportsDpad || looksLikeTvRemoteName(lowerName)) {
            return DeviceRole.REMOTE
        }

        return DeviceRole.OTHER
    }

    private fun stableKeyOf(device: InputDevice): String {
        val desc = device.descriptor.orEmpty()
        val name = device.name.orEmpty()
        return "${device.vendorId}:${device.productId}:${desc.ifBlank { name }}"
    }

    fun descriptorFrom(device: InputDevice): DeviceDescriptor {
        val external = readIsExternal(device)
        val hasQwerty = runCatching {
            val present = device.hasKeys(*QWERTY_SAMPLE_KEYS)
            present.size == QWERTY_SAMPLE_KEYS.size && present.all { it }
        }.getOrDefault(false)
        val vid = device.vendorId
        val pid = device.productId
        val name = device.name.orEmpty()
        val stableKey = stableKeyOf(device)
        return DeviceDescriptor(
            id = device.id,
            stableKey = stableKey,
            name = name,
            vendorId = vid,
            productId = pid,
            isVirtual = device.isVirtual,
            isExternal = external,
            keyboardType = device.keyboardType,
            sources = device.sources,
            hasQwertyKeys = hasQwerty,
        )
    }

    fun classifyEventDevice(
        context: Context,
        device: InputDevice?,
    ): DeviceRole {
        if (device == null || device.isVirtual || device.id < 0) return DeviceRole.VIRTUAL
        val desc = descriptorFrom(device)
        val override = DeviceRoleStore.getOverride(context, desc.stableKey)
        return classify(desc, override)
    }

    fun connectedDevices(context: Context): List<ClassifiedDevice> {
        return InputDevice.getDeviceIds().toList()
            .mapNotNull { InputDevice.getDevice(it) }
            .filterNot { it.isVirtual }
            .map { dev ->
                val desc = descriptorFrom(dev)
                val override = DeviceRoleStore.getOverride(context, desc.stableKey)
                ClassifiedDevice(desc, classify(desc, override), override, isMouseDevice(context, dev))
            }
    }

    fun supportsMouse(descriptor: DeviceDescriptor): Boolean =
        hasSource(descriptor.sources, InputDevice.SOURCE_MOUSE)

    fun hasReadyKeyboardAndMouse(context: Context): Pair<Boolean, Boolean> {
        val rawDevices = InputDevice.getDeviceIds().toList()
            .mapNotNull { InputDevice.getDevice(it) }
            .filterNot { it.isVirtual }
        val hasKeyboard = rawDevices.any { dev ->
            val desc = descriptorFrom(dev)
            val override = DeviceRoleStore.getOverride(context, desc.stableKey)
            classify(desc, override) == DeviceRole.KEYBOARD
        }
        val hasMouse = rawDevices.any { isMouseDevice(context, it) } || VirtualPointer.confirmed
        return hasKeyboard to hasMouse
    }

    // ---------------------------------------------------------------------------------------
    // Mouse detection
    // ---------------------------------------------------------------------------------------

    private const val MOUSE_CACHE_TTL_MS = 2000L

    private class MouseCacheEntry(val atMs: Long, val value: Boolean)

    private val mouseCache = ConcurrentHashMap<Int, MouseCacheEntry>()

    /** Drops cached [isMouseDevice] results (call after device hot-plug or override changes). */
    fun invalidateMouseCache() {
        mouseCache.clear()
    }

    /**
     * Compatibility hints (hints / negative evidence only, never the sole rule).
     *
     * STRONG names identify a TV remote / receiver / keypad node wherever they appear.
     * BRAND names are OEM or platform names that many TV remotes carry, but a genuine external
     * mouse may carry too (for example "Amazon Basics Mouse"); they only count as negative
     * evidence when the node is internal or its vendor id is a known remote vendor.
     * The legacy [looksLikeTvRemoteName] is kept unchanged because keyboard/remote classification
     * depends on it; [hasStrongRemoteName] extends it for mouse detection only.
     */
    private val STRONG_REMOTE_NAME_HINTS = arrayOf(
        "remote", "smartrc", "_rc", "ir receiver", "keypad", "cec", "consumer control",
        "voice", "alexa", "fire tv", "firetv", "mi remote", "virtual-search", "air mouse remote",
    )
    private val BRAND_REMOTE_NAME_HINTS = arrayOf(
        "amazon", "xiaomi", "mibox", "mi box", "chromecast", "google tv", "shield", "tcl",
        "realme", "bravia", "hisense", "mstar", "mtk",
    )

    /** Vendor ids of OEMs shipping TV remotes: Amazon, Google, Xiaomi, NVIDIA. */
    private val REMOTE_VENDOR_IDS = intArrayOf(0x1949, 0x18D1, 0x2717, 0x0955)

    /** The "rc " hint is matched as a whole token so words such as "source " do not hit. */
    private fun hasRcToken(lowerName: String): Boolean =
        lowerName.startsWith("rc ") || lowerName.contains(" rc ") || lowerName.endsWith(" rc")

    private fun hasStrongRemoteName(lowerName: String): Boolean =
        looksLikeTvRemoteName(lowerName) ||
            hasRcToken(lowerName) ||
            STRONG_REMOTE_NAME_HINTS.any { lowerName.contains(it) }

    private fun hasBrandRemoteName(lowerName: String): Boolean =
        BRAND_REMOTE_NAME_HINTS.any { lowerName.contains(it) }

    /**
     * Names that mean "TV remote" whoever made the device. "Consumer Control" and "Keypad" are left
     * out: keyboard and mouse receivers from known makers use them for their media-key node.
     */
    private fun hasHardRemoteName(lowerName: String): Boolean =
        hasRcToken(lowerName) || HARD_REMOTE_NAME_HINTS.any { lowerName.contains(it) }

    private val HARD_REMOTE_NAME_HINTS = arrayOf(
        "remote", "smartrc", "_rc", "ir receiver", "cec", "voice", "alexa", "fire tv", "firetv",
        "virtual-search", "air mouse", "airmouse", "fly mouse", "harmony",
    )

    /**
     * True when [device] should be treated as a real mouse (pointer producing relative motion),
     * never a TV remote. Cheap: results are cached per deviceId for about 2 seconds.
     *
     * Fixtures (owner's TV) and expected results:
     *  - 'Compx 2.4G Receiver Mouse'            sources 0x00002002, external          -> true
     *  - 'SmartRC Consumer Control'             sources 0x81000311, internal, HasMic  -> false (remote)
     *  - 'Compx 2.4G Receiver' (keyboard)       sources 0x80000101, external          -> false (no mouse source)
     *  - 'Compx 2.4G Receiver Consumer Control' sources 0x01000111, external          -> false (no mouse source)
     *  - 'MStar Smart TV IR Receiver'           sources 0x301, internal               -> false (IR receiver)
     *  - 'MTK TV KEYPAD'                        sources 0x101, internal               -> false (keypad)
     * A composite keyboard+mouse node with SOURCE_MOUSE and motion axes counts as a mouse.
     * Overrides win: IGNORE or REMOTE -> false, MOUSE -> true.
     */
    fun isMouseDevice(context: Context, device: InputDevice?): Boolean {
        if (device == null || device.isVirtual || device.id < 0) return false
        val now = SystemClock.elapsedRealtime()
        val cached = mouseCache[device.id]
        if (cached != null && now - cached.atMs in 0..MOUSE_CACHE_TTL_MS) return cached.value
        val result = computeIsMouse(context, device)
        mouseCache[device.id] = MouseCacheEntry(now, result)
        return result
    }

    private fun computeIsMouse(context: Context, device: InputDevice): Boolean {
        when (DeviceRoleStore.getOverride(context, stableKeyOf(device))) {
            DeviceRoleOverride.IGNORE, DeviceRoleOverride.REMOTE -> return false
            DeviceRoleOverride.MOUSE -> return true
            DeviceRoleOverride.AUTO, DeviceRoleOverride.KEYBOARD -> Unit
        }
        return judgePointer(pointerTraits(device)) == PointerVerdict.MOUSE
    }

    internal fun pointerTraits(device: InputDevice): PointerTraits {
        val desc = descriptorFrom(device)
        return PointerTraits(
            name = desc.name,
            vendorId = desc.vendorId,
            sources = desc.sources,
            isExternal = desc.isExternal,
            hasQwertyKeys = desc.hasQwertyKeys,
            hasAxes = device.getMotionRange(MotionEvent.AXIS_X) != null ||
                device.getMotionRange(MotionEvent.AXIS_RELATIVE_X) != null,
            hasMicrophone = runCatching { device.hasMicrophone() }.getOrDefault(false),
        )
    }

    /** Pure decision used by [isMouseDevice]; manual overrides are applied before it. */
    internal fun judgePointer(t: PointerTraits): PointerVerdict {
        // TOUCHPAD / TOUCH_NAVIGATION / JOYSTICK / TRACKBALL alone are not a mouse.
        if (!hasSource(t.sources, InputDevice.SOURCE_MOUSE) &&
            !hasSource(t.sources, InputDevice.SOURCE_MOUSE_RELATIVE)
        ) {
            return PointerVerdict.NO_POINTER
        }
        val lowerName = t.name.lowercase()
        // Remote-only evidence always wins, whoever made the device.
        if (t.hasMicrophone || hasHardRemoteName(lowerName)) return PointerVerdict.REMOTE

        // Mouse makers' receivers often merge media keys into the mouse node. That adds a D-pad
        // source or a "Consumer Control" name, which must not turn a real mouse into a remote.
        if (PeripheralVendors.isKnown(t.vendorId)) return PointerVerdict.MOUSE

        if (hasStrongRemoteName(lowerName)) return PointerVerdict.REMOTE
        // Brand names only reject internal nodes and nodes from vendors that ship TV remotes; a
        // genuine external mouse may carry them too (for example "Amazon Basics Mouse").
        val vendorHint = t.vendorId in REMOTE_VENDOR_IDS
        if (hasBrandRemoteName(lowerName) && (vendorHint || !t.isExternal)) return PointerVerdict.REMOTE

        // Real USB/2.4G mice often declare NO motion ranges (confirmed on the owner's TV), so axes
        // are only asked of internal nodes.
        if (!t.hasAxes && !t.isExternal) return PointerVerdict.UNSURE
        // Pointer plus arrow keys is either a keyboard with a touchpad or a pointer remote. Only a
        // full external QWERTY board is accepted without asking the user.
        if (hasSource(t.sources, InputDevice.SOURCE_DPAD) && !(t.isExternal && t.hasQwertyKeys)) {
            return PointerVerdict.UNSURE
        }
        return PointerVerdict.MOUSE
    }

    /** Pointer devices the rules were not sure about, offered to the user in the setup dialog. */
    fun unsurePointers(context: Context): List<DeviceDescriptor> = InputDevice.getDeviceIds().toList()
        .mapNotNull { InputDevice.getDevice(it) }
        .filterNot { it.isVirtual || it.id < 0 }
        .filter { DeviceRoleStore.getOverride(context, stableKeyOf(it)) == DeviceRoleOverride.AUTO }
        .filter { judgePointer(pointerTraits(it)) == PointerVerdict.UNSURE }
        .map { descriptorFrom(it) }

    private fun readIsExternal(device: InputDevice): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return device.isExternal
        }
        val reflected = runCatching {
            val method = InputDevice::class.java.getMethod("isExternal")
            method.invoke(device) as? Boolean
        }.getOrNull()
        if (reflected != null) return reflected
        val lower = device.name.orEmpty().lowercase()
        return !looksLikeTvRemoteName(lower)
    }

    private fun hasSource(sources: Int, target: Int): Boolean = (sources and target) == target

    private fun looksLikeTvRemoteName(lowerName: String): Boolean {
        return lowerName.contains("ir receiver") ||
            lowerName.contains("smartrc") ||
            lowerName.contains("remote") ||
            lowerName.contains("tv_keypad") ||
            lowerName.contains("keypad") ||
            lowerName.contains("cec") ||
            lowerName.contains("consumer control")
    }
}

object DeviceRoleStore {
    private const val PREFS_NAME = "device_roles_v1"

    fun getOverride(context: Context, stableKey: String): DeviceRoleOverride {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(stableKey, null) ?: return DeviceRoleOverride.AUTO
        return runCatching { DeviceRoleOverride.valueOf(raw) }.getOrDefault(DeviceRoleOverride.AUTO)
    }

    fun setOverride(context: Context, stableKey: String, override: DeviceRoleOverride) {
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        if (override == DeviceRoleOverride.AUTO) {
            editor.remove(stableKey)
        } else {
            editor.putString(stableKey, override.name)
        }
        editor.apply()
        DeviceClassifier.invalidateMouseCache()
    }
}
