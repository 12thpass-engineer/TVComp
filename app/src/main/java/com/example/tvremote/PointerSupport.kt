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
 * USB / Bluetooth vendor ids of companies that make keyboards and mice. This is evidence, not a
 * driver: it only stops TVComp from mistaking their devices for a TV remote. Chip makers whose parts
 * also end up in pointer remotes (Telink, Nordic) are left out on purpose.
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