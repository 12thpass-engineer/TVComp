package com.example.tvremote

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionInputRouterTest {
    private class RecordingSink(override val generation: Long) : SessionInputSink {
        val sentVks = mutableListOf<Pair<Int, Boolean>>()
        val sentUnicode = mutableListOf<Int>()
        val remoteMoves = mutableListOf<Pair<Int, Boolean>>()
        var shortcutMenuOpened = 0
        var failNextSend = false
        private val held = mutableSetOf<Int>()

        override fun sendVirtualKey(vk: Int, down: Boolean, expectedGeneration: Long): Boolean {
            if (failNextSend || expectedGeneration != generation) return false
            sentVks.add(vk to down)
            if (down) held.add(vk) else held.remove(vk)
            return true
        }

        override fun sendUnicodeChar(codePoint: Int, expectedGeneration: Long): Boolean {
            if (failNextSend || expectedGeneration != generation) return false
            sentUnicode.add(codePoint)
            return true
        }

        override fun moveRemotePointer(keyCode: Int, actionDown: Boolean) {
            remoteMoves.add(keyCode to actionDown)
        }

        override fun openShortcutMenu() {
            shortcutMenuOpened++
        }

        override fun releaseHeldKeys(): Int {
            val count = held.size
            held.toList().forEach { vk ->
                sentVks.add(vk to false)
            }
            held.clear()
            return count
        }
    }

    private fun key(
        deviceId: Int,
        keyCode: Int,
        down: Boolean,
        repeat: Int = 0,
        scanCode: Int = 0,
        unicode: Int = 0,
        time: Long = 100L,
        ctrl: Boolean = false,
        alt: Boolean = false,
        meta: Boolean = false,
    ): RouterKeyInput = RouterKeyInput(
        deviceId = deviceId,
        keyCode = keyCode,
        scanCode = scanCode,
        actionDown = down,
        repeatCount = repeat,
        metaState = 0,
        unicodeChar = unicode,
        eventTimeMs = time,
        isCtrlPressed = ctrl,
        isAltPressed = alt,
        isMetaPressed = meta,
    )

    private fun setupActiveSession(
        router: SessionInputRouter,
        sink: RecordingSink,
    ) {
        router.setSessionUiActive(true)
        router.setActivityResumed(true)
        router.setActivityWindowFocus(true)
        router.onSessionAttached(sink)
        router.setViewWindowFocus(sink.generation, true)
        router.setSessionReady(sink.generation, true)
    }

    @Test
    fun accessibilityOffAllowsOrdinaryTypingThroughActivity() {
        val logs = mutableListOf<String>()
        val router = SessionInputRouter(InputDiagnostics { logs.add(it) })
        val sink = RecordingSink(1L)
        setupActiveSession(router, sink)

        val aDown = key(deviceId = 8, keyCode = KeyEvent.KEYCODE_A, down = true)
        val aUp = key(deviceId = 8, keyCode = KeyEvent.KEYCODE_A, down = false)

        assertFalse(router.routeFromAccessibility(aDown, DeviceRole.KEYBOARD, captureEnabled = false, captureMode = CaptureMode.FULL_SESSION).consume)
        assertEquals(ActivityRouteResult.Consume, router.routeFromActivity(aDown, DeviceRole.KEYBOARD))
        assertEquals(ActivityRouteResult.Consume, router.routeFromActivity(aUp, DeviceRole.KEYBOARD))

        assertEquals(listOf(0x41 to true, 0x41 to false), sink.sentVks)
        assertEquals(0L, router.diagnostics.snapshot().a11yConsumed)
        assertEquals(2L, router.diagnostics.snapshot().jniOk)
    }

    @Test
    fun accessibilityDisabledOutsideSessionDoesNotConsumeOrLeak() {
        val router = SessionInputRouter(InputDiagnostics {})
        val sink = RecordingSink(1L)
        router.onSessionAttached(sink)
        // Missing sessionUiActive / resumed / ready / focus
        val aDown = key(8, KeyEvent.KEYCODE_A, down = true)
        assertFalse(router.routeFromAccessibility(aDown, DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.FULL_SESSION).consume)
        assertEquals(ActivityRouteResult.PassThrough, router.routeFromActivity(aDown, DeviceRole.KEYBOARD))
        assertTrue(sink.sentVks.isEmpty())
    }

    @Test
    fun fullCaptureModeRoutesOnceWithCorrectRepeatSignals() {
        val router = SessionInputRouter(InputDiagnostics {})
        val sink = RecordingSink(1L)
        setupActiveSession(router, sink)

        val aDown = key(8, KeyEvent.KEYCODE_A, down = true, time = 10)
        val aRpt = key(8, KeyEvent.KEYCODE_A, down = true, repeat = 1, time = 40)
        val aUp = key(8, KeyEvent.KEYCODE_A, down = false, time = 80)

        val r1 = router.routeFromAccessibility(aDown, DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.FULL_SESSION)
        assertTrue(r1.consume)
        assertTrue(r1.startRepeat)

        val r2 = router.routeFromAccessibility(aRpt, DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.FULL_SESSION, isSynthesizedRepeat = true)
        assertTrue(r2.consume)
        assertFalse(r2.startRepeat)

        val r3 = router.routeFromAccessibility(aUp, DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.FULL_SESSION)
        assertTrue(r3.consume)
        assertTrue(r3.stopRepeat)

        assertEquals(listOf(0x41 to true, 0x41 to true, 0x41 to false), sink.sentVks)

        // Non-repeatable Meta/Win key sends 0x15B without starting repeat timer
        val metaDown = key(8, KeyEvent.KEYCODE_META_LEFT, down = true, time = 100)
        val metaRes = router.routeFromAccessibility(metaDown, DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.FULL_SESSION)
        assertTrue(metaRes.consume)
        assertFalse(metaRes.startRepeat)
        val metaUp = key(8, KeyEvent.KEYCODE_META_LEFT, down = false, time = 120)
        assertTrue(router.routeFromAccessibility(metaUp, DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.FULL_SESSION).consume)
        assertTrue(sink.sentVks.contains(0x15B to true))
        assertTrue(sink.sentVks.contains(0x15B to false))
    }

    @Test
    fun observationAndNarrowMetaModesIsolateCorrectly() {
        val router = SessionInputRouter(InputDiagnostics {})
        val sink = RecordingSink(1L)
        setupActiveSession(router, sink)

        val aDown = key(8, KeyEvent.KEYCODE_A, down = true)
        val aUp = key(8, KeyEvent.KEYCODE_A, down = false)
        // Observation mode never consumes
        assertFalse(router.routeFromAccessibility(aDown, DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.OBSERVATION_ONLY).consume)
        assertEquals(ActivityRouteResult.Consume, router.routeFromActivity(aDown, DeviceRole.KEYBOARD))
        assertEquals(ActivityRouteResult.Consume, router.routeFromActivity(aUp, DeviceRole.KEYBOARD))
        assertEquals(1L, router.diagnostics.snapshot().a11yObserved)
        assertEquals(listOf(0x41 to true, 0x41 to false), sink.sentVks)

        sink.sentVks.clear()
        // Narrow Meta mode captures META_LEFT in Accessibility and leaves typing to Activity
        val winDown = key(8, KeyEvent.KEYCODE_META_LEFT, down = true, time = 200)
        val winUp = key(8, KeyEvent.KEYCODE_META_LEFT, down = false, time = 210)
        val bDown = key(8, KeyEvent.KEYCODE_B, down = true, time = 220)
        val bUp = key(8, KeyEvent.KEYCODE_B, down = false, time = 230)

        assertTrue(router.routeFromAccessibility(winDown, DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.NARROW_META_ONLY).consume)
        assertTrue(router.routeFromAccessibility(winUp, DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.NARROW_META_ONLY).consume)
        assertFalse(router.routeFromAccessibility(bDown, DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.NARROW_META_ONLY).consume)
        assertEquals(ActivityRouteResult.Consume, router.routeFromActivity(bDown, DeviceRole.KEYBOARD))
        assertEquals(ActivityRouteResult.Consume, router.routeFromActivity(bUp, DeviceRole.KEYBOARD))

        assertEquals(listOf(0x15B to true, 0x15B to false, 0x42 to true, 0x42 to false), sink.sentVks)
    }

    @Test
    fun tvRemoteAndSystemKeysKeepDistinctRoles() {
        val router = SessionInputRouter(InputDiagnostics {})
        val sink = RecordingSink(1L)
        setupActiveSession(router, sink)

        // Volume keys always pass through system
        val volDown = key(8, KeyEvent.KEYCODE_VOLUME_UP, down = true)
        assertFalse(router.routeFromAccessibility(volDown, DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.FULL_SESSION).consume)
        assertEquals(ActivityRouteResult.PassThrough, router.routeFromActivity(volDown, DeviceRole.KEYBOARD))

        // Product rule: a TV remote never drives the remote pointer. D-pad is consumed but moves nothing. Remote Back disconnects cleanly (DOWN + matching UP consumed)
        val rmtDpad = key(2, KeyEvent.KEYCODE_DPAD_RIGHT, down = true)
        assertFalse(router.routeFromAccessibility(rmtDpad, DeviceRole.REMOTE, captureEnabled = true, captureMode = CaptureMode.FULL_SESSION).consume)
        assertEquals(ActivityRouteResult.Consume, router.routeFromActivity(rmtDpad, DeviceRole.REMOTE))
        assertTrue(sink.remoteMoves.isEmpty())

        val rmtBackDown = key(2, KeyEvent.KEYCODE_BACK, down = true)
        val rmtBackUp = key(2, KeyEvent.KEYCODE_BACK, down = false)
        assertEquals(ActivityRouteResult.DisconnectToHome, router.routeFromActivity(rmtBackDown, DeviceRole.REMOTE))
        router.setSessionUiActive(false)
        assertEquals(ActivityRouteResult.Consume, router.routeFromActivity(rmtBackUp, DeviceRole.REMOTE))

        // Keyboard Back sends ESC, NOT disconnect!
        val sink2 = RecordingSink(2L)
        setupActiveSession(router, sink2)
        val kbdBackDown = key(8, KeyEvent.KEYCODE_BACK, down = true)
        assertEquals(ActivityRouteResult.Consume, router.routeFromActivity(kbdBackDown, DeviceRole.KEYBOARD))
        assertEquals(listOf(RdpKeyMapper.VK_ESCAPE to true), sink2.sentVks)
    }

    @Test
    fun failedForwardOpensCircuitBreakerAndFallsBackSafely() {
        val router = SessionInputRouter(InputDiagnostics {})
        val sink = RecordingSink(1L)
        setupActiveSession(router, sink)

        sink.failNextSend = true
        val aDown = key(8, KeyEvent.KEYCODE_A, down = true, time = 10)
        // Failed enqueue MUST NOT consume in Accessibility
        val rFail = router.routeFromAccessibility(aDown, DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.FULL_SESSION)
        assertFalse(rFail.consume)
        assertTrue(rFail.stopRepeat)
        assertTrue(router.diagnostics.snapshot().circuitBroken)

        // Recovery: sink works again, circuit breaker blocks Accessibility for gen=1 until reconnect
        sink.failNextSend = false
        val bDown = key(8, KeyEvent.KEYCODE_B, down = true, time = 20)
        assertFalse(router.routeFromAccessibility(bDown, DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.FULL_SESSION).consume)
        assertEquals(ActivityRouteResult.Consume, router.routeFromActivity(bDown, DeviceRole.KEYBOARD))
        assertEquals(listOf(0x42 to true), sink.sentVks)

        // New generation resets circuit breaker
        val sink2 = RecordingSink(2L)
        setupActiveSession(router, sink2)
        assertFalse(router.diagnostics.snapshot().circuitBroken)
        assertTrue(router.routeFromAccessibility(key(8, KeyEvent.KEYCODE_C, down = true, time = 30), DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.FULL_SESSION).consume)
    }

    @Test
    fun dialogAndDeviceDisconnectReleaseHeldKeysWithoutLeaks() {
        val router = SessionInputRouter(InputDiagnostics {})
        val sink = RecordingSink(1L)
        var interruptedCount = 0
        router.captureInterruptedListener = { interruptedCount++ }
        setupActiveSession(router, sink)

        val aDown = key(8, KeyEvent.KEYCODE_A, down = true, time = 10)
        assertTrue(router.routeFromAccessibility(aDown, DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.FULL_SESSION).consume)

        // Opening a local dialog releases held VK 0x41 and suspends capture
        router.onDialogShown(sink.generation)
        assertEquals(listOf(0x41 to true, 0x41 to false), sink.sentVks)
        assertTrue(interruptedCount >= 1)

        // Typing inside dialog passes through uncaptured
        val dDown = key(8, KeyEvent.KEYCODE_D, down = true, time = 20)
        assertFalse(router.routeFromAccessibility(dDown, DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.FULL_SESSION).consume)
        assertEquals(ActivityRouteResult.PassThrough, router.routeFromActivity(dDown, DeviceRole.KEYBOARD))

        // Late release of 'a' consumes orphan UP without forwarding duplicate 0x41 UP
        val aUp = key(8, KeyEvent.KEYCODE_A, down = false, time = 30)
        assertTrue(router.routeFromAccessibility(aUp, DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.FULL_SESSION).consume)
        assertEquals(2, sink.sentVks.size)

        router.onDialogDismissed(sink.generation)

        // Bluetooth keyboard disconnect mid-hold releases VK immediately
        assertTrue(router.routeFromAccessibility(key(8, KeyEvent.KEYCODE_SHIFT_LEFT, down = true, time = 40), DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.FULL_SESSION).consume)
        router.onInputDeviceRemoved(8)
        assertEquals(RdpKeyMapper.VK_LSHIFT to false, sink.sentVks.last())
    }

    @Test
    fun fixedTestLogcatNeverLogsCharactersOrNonSessionTyping() {
        val logs = mutableListOf<String>()
        val diagnostics = InputDiagnostics { logs.add(it) }
        diagnostics.setVerboseFixedTestEnabled(true)
        val router = SessionInputRouter(diagnostics)
        val sink = RecordingSink(1L)

        // Password entry outside session -> must produce ZERO logs
        router.routeFromActivity(key(8, KeyEvent.KEYCODE_S, down = true, unicode = 'S'.code), DeviceRole.KEYBOARD)
        router.routeFromAccessibility(key(8, KeyEvent.KEYCODE_P, down = true, unicode = 'P'.code), DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.FULL_SESSION)
        assertTrue(logs.isEmpty())

        // Inside session -> only coarse category + hex VK, never the typed character
        setupActiveSession(router, sink)
        router.routeFromAccessibility(key(8, KeyEvent.KEYCODE_Q, down = true, unicode = 'q'.code), DeviceRole.KEYBOARD, captureEnabled = true, captureMode = CaptureMode.FULL_SESSION)
        assertEquals(1, logs.size)
        val logLine = logs.single()
        assertTrue(logLine.contains("cat=ALPHA"))
        assertTrue(logLine.contains("vk=0x51"))
        assertFalse(logLine.contains("q"))
        assertFalse(logLine.contains("unicode"))
    }
}
