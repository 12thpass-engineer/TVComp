package com.example.tvremote

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent

/** What the mouse rules look at. A plain value so the rules can be unit tested without a TV. */
internal data class PointerTraits(
    val name: String,
    val vendorId: Int,
    val sources: Int,
    val isExternal: Boolean,
    val hasQwertyKeys: Boolean = false,
    val hasAxes: Boolean = false,
    val hasMicrophone: Boolean = false,
)

internal enum class PointerVerdict { MOUSE, REMOTE, NO_POINTER, UNSURE }

/**
 * Names of common keyboard and mouse makers. Other brands are NOT locked out: every external mouse or
 * keyboard is accepted. The list only names a silent USB receiver in the setup dialog, and helps when
 * a TV wrongly reports such a device as built in.
 */
internal object PeripheralVendors {
    private val NAMES = mapOf(
        0x046D to "Logitech",
        0x045E to "Microsoft",
        0x413C to "Dell",
        0x03F0 to "HP",
        0x17EF to "Lenovo",
        0x05AC to "Apple",
        0x004C to "Apple",
        0x0B05 to "ASUS",
        0x1532 to "Razer",
        0x1038 to "SteelSeries",
        0x1B1C to "Corsair",
        0x047D to "Kensington",
        0x046A to "Cherry",
        0x056E to "Elecom",
        0x0458 to "Genius",
        0x09DA to "A4Tech",
        0x24AE to "Rapoo",
        0x04F2 to "Chicony",
        0x0461 to "Primax",
        0x3434 to "Keychron",
    )

    fun isKnown(vendorId: Int): Boolean = vendorId in NAMES
    fun nameOf(vendorId: Int): String? = NAMES[vendorId]
}

/**
 * Some TVs move the pointer through a nameless system device and never say which gadget is behind
 * it. TVComp cannot tell a mouse from a pointer remote there, so it asks. The answer lasts until the
 * app is closed, so an unplugged mouse is never remembered as connected.
 */
internal object VirtualPointer {
    private const val RECENT_MS = 8000L

    @Volatile var confirmed = false
        private set

    @Volatile private var lastSeenMs = 0L

    /** Returns true when this is the first movement after a quiet period (the UI should refresh). */
    fun observe(event: MotionEvent): Boolean {
        val device = event.device
        val nameless = device == null || device.isVirtual || device.id < 0
        val fromMouse = (event.source and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE
        if (!nameless || !fromMouse) return false
        val wasRecent = seenRecently()
        lastSeenMs = SystemClock.elapsedRealtime()
        return !wasRecent
    }

    fun seenRecently(): Boolean =
        lastSeenMs != 0L && SystemClock.elapsedRealtime() - lastSeenMs < RECENT_MS

    fun confirm() {
        confirmed = true
    }
}

/**
 * Turns Android mouse events into Remote Desktop button events. Android reports one press twice (as a
 * touch and as a button event) and calls every button a "touch", so only real changes are sent.
 */
internal class MouseButtons {
    private var down = 0

    /** Flags to send for a mouse event. A click without button details counts as the main button. */
    fun update(buttonState: Int, touching: Boolean): List<Int> {
        var wanted = buttonState and (MotionEvent.BUTTON_PRIMARY or MotionEvent.BUTTON_SECONDARY or MotionEvent.BUTTON_TERTIARY)
        if (touching && buttonState == 0) wanted = MotionEvent.BUTTON_PRIMARY
        val changes = BUTTONS.filter { (button, _) -> (wanted xor down) and button != 0 }
            .map { (button, flag) -> if (wanted and button != 0) flag or PRESSED else flag }
        down = wanted
        return changes
    }

    fun releaseAll(): List<Int> = update(0, touching = false)

    companion object {
        private const val PRESSED = 0x8000
        private val BUTTONS = listOf(
            MotionEvent.BUTTON_PRIMARY to 0x1000,
            MotionEvent.BUTTON_SECONDARY to 0x2000,
            MotionEvent.BUTTON_TERTIARY to 0x4000,
        )
    }
}

/** Turns wheel movement into Remote Desktop wheel steps, keeping the fractions smooth wheels send. */
internal class WheelSteps(private val baseFlag: Int) {
    private var rest = 0f

    /** Flags to send, or null while less than one unit has built up. One full notch is 120 units. */
    fun add(notches: Float): Int? {
        if (rest * notches < 0) rest = 0f
        rest += notches * 120f
        val units = rest.toInt().coerceIn(-255, 255)
        if (units == 0) return null
        rest = (rest - units).coerceIn(-255f, 255f)
        return baseFlag or (units and 0x1FF)
    }
}

/** Why no mouse is ready, from most to least actionable. */
internal sealed class MouseProblem {
    /** The TV reports a pointer device, but it might be a remote: let the user decide. */
    data class AskAboutDevice(val name: String, val stableKey: String) : MouseProblem()

    /** The pointer moves, but the TV does not say which device moves it. */
    data object AskAboutHiddenPointer : MouseProblem()

    /** The USB receiver is plugged in, but the TV made no mouse out of it. */
    data class ReceiverWithoutMouse(val name: String) : MouseProblem()

    /** The TV reports nothing at all. */
    data object NothingFound : MouseProblem()
}

internal object MouseDiagnosis {
    fun decide(
        unsure: List<DeviceDescriptor>,
        hiddenPointerMoving: Boolean,
        usbReceivers: List<String>,
    ): MouseProblem {
        unsure.firstOrNull()?.let {
            return MouseProblem.AskAboutDevice(it.name.ifBlank { "Unnamed device" }, it.stableKey)
        }
        if (hiddenPointerMoving) return MouseProblem.AskAboutHiddenPointer
        usbReceivers.firstOrNull()?.let { return MouseProblem.ReceiverWithoutMouse(it) }
        return MouseProblem.NothingFound
    }

    fun current(context: Context): MouseProblem = decide(
        unsure = DeviceClassifier.unsurePointers(context),
        hiddenPointerMoving = VirtualPointer.seenRecently(),
        usbReceivers = usbReceivers(context),
    )

    /**
     * USB input gadgets from known makers. Android hides devices that only offer a basic mouse or
     * keyboard interface, so an empty list proves nothing. Reading the list needs no permission and
     * the devices are never opened.
     */
    private fun usbReceivers(context: Context): List<String> = runCatching {
        val manager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
        manager?.deviceList?.values.orEmpty()
            .filter { dev ->
                (0 until dev.interfaceCount).any {
                    dev.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_HID
                }
            }
            .mapNotNull { dev -> PeripheralVendors.nameOf(dev.vendorId) }
            .distinct()
    }.getOrDefault(emptyList())
}