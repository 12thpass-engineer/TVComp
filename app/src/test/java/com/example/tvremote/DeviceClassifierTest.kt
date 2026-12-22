package com.example.tvremote

import android.view.InputDevice
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceClassifierTest {
    @Test
    fun hisenseIrReceiverWithAlphabeticFlagIsClassifiedAsRemote() {
        val hisenseIr = DeviceDescriptor(
            id = 2,
            stableKey = "0:0:MStar Smart TV IR Receiver",
            name = "MStar Smart TV IR Receiver",
            vendorId = 0,
            productId = 0,
            isVirtual = false,
            isExternal = false,
            keyboardType = InputDevice.KEYBOARD_TYPE_ALPHABETIC,
            sources = InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_DPAD,
            hasQwertyKeys = false,
        )
        assertEquals(DeviceRole.REMOTE, DeviceClassifier.classify(hisenseIr))
    }

    @Test
    fun smartRcConsumerControlIsClassifiedAsRemote() {
        val smartRc = DeviceDescriptor(
            id = 4,
            stableKey = "0:0:SmartRC Consumer Control",
            name = "SmartRC Consumer Control",
            vendorId = 0,
            productId = 0,
            isVirtual = false,
            isExternal = false,
            keyboardType = InputDevice.KEYBOARD_TYPE_NON_ALPHABETIC,
            sources = 0x81000311.toInt(),
            hasQwertyKeys = false,
        )
        assertEquals(DeviceRole.REMOTE, DeviceClassifier.classify(smartRc))
    }

    @Test
    fun virtualKeyboardIsClassifiedAsVirtual() {
        val virtual = DeviceDescriptor(
            id = -1,
            stableKey = "0:0:Virtual",
            name = "Virtual",
            vendorId = 0,
            productId = 0,
            isVirtual = true,
            isExternal = false,
            keyboardType = InputDevice.KEYBOARD_TYPE_ALPHABETIC,
            sources = InputDevice.SOURCE_KEYBOARD,
            hasQwertyKeys = true,
        )
        assertEquals(DeviceRole.VIRTUAL, DeviceClassifier.classify(virtual))
        assertEquals(DeviceRole.VIRTUAL, DeviceClassifier.classify(virtual, DeviceRoleOverride.KEYBOARD))
    }

    @Test
    fun externalBluetoothKeyboardIsClassifiedAsKeyboard() {
        val btKeyboard = DeviceDescriptor(
            id = 9,
            stableKey = "1234:5678:desc",
            name = "Logitech K380",
            vendorId = 0x1234,
            productId = 0x5678,
            isVirtual = false,
            isExternal = true,
            keyboardType = InputDevice.KEYBOARD_TYPE_ALPHABETIC,
            sources = InputDevice.SOURCE_KEYBOARD,
            hasQwertyKeys = true,
        )
        assertEquals(DeviceRole.KEYBOARD, DeviceClassifier.classify(btKeyboard))
    }

    @Test
    fun externalNonAlphabeticQwertyKeyboardIsStillKeyboard() {
        val quirkyKeyboard = DeviceDescriptor(
            id = 10,
            stableKey = "9999:1111:desc",
            name = "Keychron K3",
            vendorId = 0x9999,
            productId = 0x1111,
            isVirtual = false,
            isExternal = true,
            keyboardType = InputDevice.KEYBOARD_TYPE_NON_ALPHABETIC,
            sources = InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_DPAD,
            hasQwertyKeys = true,
        )
        assertEquals(DeviceRole.KEYBOARD, DeviceClassifier.classify(quirkyKeyboard))
    }

    @Test
    fun externalBleRemoteWithoutQwertyIsRemoteAndMouseKeyboardNodeIsOther() {
        val bleRemote = DeviceDescriptor(
            id = 11,
            stableKey = "1111:2222:rc",
            name = "Xiaomi RC",
            vendorId = 0x1111,
            productId = 0x2222,
            isVirtual = false,
            isExternal = true,
            keyboardType = InputDevice.KEYBOARD_TYPE_NON_ALPHABETIC,
            sources = InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_DPAD,
            hasQwertyKeys = false,
        )
        val gamingMouse = DeviceDescriptor(
            id = 12,
            stableKey = "046d:c077:mouse",
            name = "Logitech USB Optical Mouse",
            vendorId = 0x046d,
            productId = 0xc077,
            isVirtual = false,
            isExternal = true,
            keyboardType = InputDevice.KEYBOARD_TYPE_NONE,
            sources = InputDevice.SOURCE_MOUSE or InputDevice.SOURCE_KEYBOARD,
            hasQwertyKeys = false,
        )
        assertEquals(DeviceRole.REMOTE, DeviceClassifier.classify(bleRemote))
        assertEquals(DeviceRole.OTHER, DeviceClassifier.classify(gamingMouse))
    }

    @Test
    fun userOverrideWinsForPhysicalDevices() {
        val unknown = DeviceDescriptor(
            id = 15,
            stableKey = "aaaa:bbbb:custom",
            name = "Custom HID",
            vendorId = 0xaaaa,
            productId = 0xbbbb,
            isVirtual = false,
            isExternal = true,
            keyboardType = InputDevice.KEYBOARD_TYPE_NON_ALPHABETIC,
            sources = InputDevice.SOURCE_KEYBOARD,
            hasQwertyKeys = false,
        )
        assertEquals(DeviceRole.KEYBOARD, DeviceClassifier.classify(unknown, DeviceRoleOverride.KEYBOARD))
        assertEquals(DeviceRole.REMOTE, DeviceClassifier.classify(unknown, DeviceRoleOverride.REMOTE))
    }

    @Test
    fun compositeBluetoothKeyboardWithConsumerControlSourcesIsKeyboard() {
        val highKeyNormal = DeviceDescriptor(
            id = 22,
            stableKey = "0:0:ce6181d7",
            name = "HighKEY718 5.0 Keyboard",
            vendorId = 0,
            productId = 0,
            isVirtual = false,
            isExternal = true,
            keyboardType = InputDevice.KEYBOARD_TYPE_ALPHABETIC,
            sources = 0x81002113.toInt(),
            hasQwertyKeys = true,
        )
        val highKeyMergedName = highKeyNormal.copy(name = "HighKEY718 5.0 Consumer Control")
        assertEquals(DeviceRole.KEYBOARD, DeviceClassifier.classify(highKeyNormal))
        assertEquals(DeviceRole.KEYBOARD, DeviceClassifier.classify(highKeyMergedName))
    }
}
