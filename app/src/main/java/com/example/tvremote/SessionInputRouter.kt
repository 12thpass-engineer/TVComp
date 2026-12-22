package com.example.tvremote

import android.view.KeyEvent

enum class CaptureMode {
    DISABLED,
    OBSERVATION_ONLY,
    NARROW_META_ONLY,
    FULL_SESSION,
}

data class RouterKeyInput(
    val deviceId: Int,
    val keyCode: Int,
    val scanCode: Int,
    val actionDown: Boolean,
    val repeatCount: Int,
    val metaState: Int,
    val unicodeChar: Int,
    val eventTimeMs: Long,
    val isCtrlPressed: Boolean,
    val isAltPressed: Boolean,
    val isMetaPressed: Boolean,
) {
    companion object {
        fun from(event: KeyEvent): RouterKeyInput = RouterKeyInput(
            deviceId = event.deviceId,
            keyCode = event.keyCode,
            scanCode = event.scanCode,
            actionDown = event.action == KeyEvent.ACTION_DOWN,
            repeatCount = event.repeatCount,
            metaState = event.metaState,
            unicodeChar = event.unicodeChar,
            eventTimeMs = event.eventTime,
            isCtrlPressed = event.isCtrlPressed,
            isAltPressed = event.isAltPressed,
            isMetaPressed = event.isMetaPressed,
        )
    }
}

interface SessionInputSink {
    val generation: Long
    fun sendVirtualKey(vk: Int, down: Boolean, expectedGeneration: Long): Boolean
    fun sendUnicodeChar(codePoint: Int, expectedGeneration: Long): Boolean
    fun moveRemotePointer(keyCode: Int, actionDown: Boolean)
    fun openShortcutMenu()
    fun releaseHeldKeys(): Int
}

data class A11yRouteResult(
    val consume: Boolean,
    val startRepeat: Boolean = false,
    val stopRepeat: Boolean = false,
    val repeatDeviceId: Int = 0,
    val repeatKeyCode: Int = 0,
)

sealed class ActivityRouteResult {
    data object PassThrough : ActivityRouteResult()
    data object Consume : ActivityRouteResult()
    data object DisconnectToHome : ActivityRouteResult()
}

/**
 * Coordinates key routing between AccessibilityService, MainActivity Window.Callback, and
 * the active RdpSessionView sink with single-owner key tracking and fail-closed safety.
 */
class SessionInputRouter(
    val diagnostics: InputDiagnostics = InputDiagnostics.global,
) {
    private val lock = Any()
    private val a11yPolicy = KeyCapturePolicy()
    private val orphanedA11yUps = mutableSetOf<Pair<Int, Int>>()
    private val activeActivityKeys = mutableSetOf<Pair<Int, Int>>()

    private var sink: SessionInputSink? = null
    private var currentGeneration: Long = 0L
    private var sessionUiActive: Boolean = false
    private var activityResumed: Boolean = false
    private var activityWindowFocus: Boolean = false
    private var viewAttached: Boolean = false
    private var viewWindowFocus: Boolean = false
    private var sessionReady: Boolean = false
    private var closedOrClosing: Boolean = false
    private var localDialogCount: Int = 0
    private var circuitBrokenGeneration: Long = 0L

    private var pendingRemoteBackDeviceId: Int? = null
    private var pendingShortcutConsumeUp: Pair<Int, Int>? = null
    private var lastActivityEventSig: EventSignature? = null

    @Volatile
    var captureInterruptedListener: (() -> Unit)? = null

    private data class EventSignature(
        val deviceId: Int,
        val keyCode: Int,
        val actionDown: Boolean,
        val repeatCount: Int,
        val eventTimeMs: Long,
    )

    fun isSessionEligible(): Boolean = synchronized(lock) { isSessionEligibleLocked() }

    private fun isSessionEligibleLocked(): Boolean {
        return sessionUiActive &&
            activityResumed &&
            activityWindowFocus &&
            viewAttached &&
            viewWindowFocus &&
            sessionReady &&
            !closedOrClosing &&
            localDialogCount == 0 &&
            currentGeneration > 0L &&
            sink?.generation == currentGeneration
    }

    fun setSessionUiActive(active: Boolean) {
        val interrupt: Boolean
        synchronized(lock) {
            if (sessionUiActive == active) return
            sessionUiActive = active
            if (!active) {
                interrupt = true
                releaseAndOrphanLocked(resetDiagnosticsGen = false)
                localDialogCount = 0
            } else {
                interrupt = false
                pendingRemoteBackDeviceId = null
            }
            publishStateLocked()
        }
        if (interrupt) notifyInterrupt()
    }

    fun setActivityResumed(resumed: Boolean) {
        val interrupt: Boolean
        synchronized(lock) {
            if (activityResumed == resumed) return
            activityResumed = resumed
            interrupt = !resumed
            if (!resumed) releaseAndOrphanLocked(resetDiagnosticsGen = false)
            publishStateLocked()
        }
        if (interrupt) notifyInterrupt()
    }

    fun setActivityWindowFocus(hasFocus: Boolean) {
        val interrupt: Boolean
        synchronized(lock) {
            if (activityWindowFocus == hasFocus) return
            activityWindowFocus = hasFocus
            interrupt = !hasFocus
            if (!hasFocus) releaseAndOrphanLocked(resetDiagnosticsGen = false)
            publishStateLocked()
        }
        if (interrupt) notifyInterrupt()
    }

    fun onSessionAttached(newSink: SessionInputSink) {
        synchronized(lock) {
            sink = newSink
            currentGeneration = newSink.generation
            viewAttached = true
            closedOrClosing = false
            sessionReady = false
            circuitBrokenGeneration = 0L
            publishStateLocked()
        }
    }

    fun onSessionDetached(generation: Long) {
        val interrupt: Boolean
        synchronized(lock) {
            if (currentGeneration != generation) return
            viewAttached = false
            sessionReady = false
            interrupt = true
            releaseAndOrphanLocked(resetDiagnosticsGen = true)
            if (sink?.generation == generation) sink = null
            currentGeneration = 0L
            publishStateLocked()
        }
        if (interrupt) notifyInterrupt()
    }

    fun setViewWindowFocus(generation: Long, hasFocus: Boolean) {
        val interrupt: Boolean
        synchronized(lock) {
            if (currentGeneration != generation) return
            viewWindowFocus = hasFocus
            interrupt = !hasFocus
            if (!hasFocus) releaseAndOrphanLocked(resetDiagnosticsGen = false)
            publishStateLocked()
        }
        if (interrupt) notifyInterrupt()
    }

    fun setSessionReady(generation: Long, ready: Boolean) {
        val interrupt: Boolean
        synchronized(lock) {
            if (currentGeneration != generation) return
            sessionReady = ready && !closedOrClosing
            interrupt = !sessionReady
            if (!sessionReady) releaseAndOrphanLocked(resetDiagnosticsGen = false)
            publishStateLocked()
        }
        if (interrupt) notifyInterrupt()
    }

    fun onDialogShown(generation: Long) {
        synchronized(lock) {
            if (currentGeneration != generation && generation != 0L) return
            localDialogCount++
            releaseAndOrphanLocked(resetDiagnosticsGen = false)
            publishStateLocked()
        }
        notifyInterrupt()
    }

    fun onDialogDismissed(generation: Long) {
        synchronized(lock) {
            if (generation != 0L && currentGeneration != 0L && currentGeneration != generation) return
            if (localDialogCount > 0) localDialogCount--
            publishStateLocked()
        }
    }

    fun onSessionClosing(generation: Long) {
        synchronized(lock) {
            if (currentGeneration != generation) return
            closedOrClosing = true
            sessionReady = false
            releaseAndOrphanLocked(resetDiagnosticsGen = true)
            localDialogCount = 0
            if (sink?.generation == generation) sink = null
            currentGeneration = 0L
            publishStateLocked()
        }
        notifyInterrupt()
    }

    fun onInputDeviceRemoved(deviceId: Int) {
        synchronized(lock) {
            a11yPolicy.removeDevice(deviceId)
            orphanedA11yUps.removeAll { it.first == deviceId }
            activeActivityKeys.removeAll { it.first == deviceId }
            if (pendingRemoteBackDeviceId == deviceId) pendingRemoteBackDeviceId = null
            if (pendingShortcutConsumeUp?.first == deviceId) pendingShortcutConsumeUp = null
            sink?.let {
                val released = it.releaseHeldKeys()
                if (released > 0) diagnostics.recordReleaseAll(released)
            }
        }
        notifyInterrupt()
    }

    fun onCaptureDisabledByUser() {
        synchronized(lock) {
            releaseAndOrphanLocked(resetDiagnosticsGen = false)
            publishStateLocked()
        }
        notifyInterrupt()
    }

    fun routeFromAccessibility(
        input: RouterKeyInput,
        role: DeviceRole,
        captureEnabled: Boolean,
        captureMode: CaptureMode,
        allowHomeAsWin: Boolean = false,
        isSynthesizedRepeat: Boolean = false,
    ): A11yRouteResult {
        if (RdpKeyMapper.isSystemProtectedKey(input.keyCode)) {
            return A11yRouteResult(consume = false)
        }

        val normalizedCode = RdpKeyMapper.normalizeKeyCode(input.keyCode, input.scanCode, role)
        val key = input.deviceId to normalizedCode
        val category = RdpKeyMapper.coarseCategory(input.keyCode, role)
        val actStr = when {
            !input.actionDown -> "UP"
            isSynthesizedRepeat || input.repeatCount > 0 -> "RPT"
            else -> "DOWN"
        }

        var menuSinkToOpen: SessionInputSink? = null
        val result: A11yRouteResult = synchronized(lock) {
            val activeSink = sink
            val eligibleNow = isSessionEligibleLocked() &&
                activeSink != null &&
                circuitBrokenGeneration != currentGeneration

            if (role != DeviceRole.KEYBOARD) {
                if (!input.actionDown && (orphanedA11yUps.remove(key) || a11yPolicy.isConsumed(key.first, key.second))) {
                    a11yPolicy.rollback(key.first, key.second)
                    return@synchronized A11yRouteResult(consume = true, stopRepeat = true, repeatDeviceId = input.deviceId, repeatKeyCode = normalizedCode)
                }
                return@synchronized A11yRouteResult(consume = false)
            }

            if (!captureEnabled || captureMode == CaptureMode.DISABLED) {
                if (!input.actionDown && (orphanedA11yUps.remove(key) || a11yPolicy.isConsumed(key.first, key.second))) {
                    a11yPolicy.rollback(key.first, key.second)
                    return@synchronized A11yRouteResult(consume = true, stopRepeat = true, repeatDeviceId = input.deviceId, repeatKeyCode = normalizedCode)
                }
                if (input.actionDown && input.repeatCount == 0) {
                    orphanedA11yUps.remove(key)
                    a11yPolicy.rollback(key.first, key.second)
                }
                return@synchronized A11yRouteResult(consume = false)
            }

            if (captureMode == CaptureMode.OBSERVATION_ONLY) {
                if (!input.actionDown && orphanedA11yUps.remove(key)) {
                    return@synchronized A11yRouteResult(consume = true, stopRepeat = true, repeatDeviceId = input.deviceId, repeatKeyCode = normalizedCode)
                }
                diagnostics.recordAccessibilityRx(
                    category = category,
                    role = role,
                    action = actStr,
                    eligibleForTrace = eligibleNow,
                    decision = if (eligibleNow) "OBSERVE_ONLY" else "OBSERVE(IDLE)",
                    consumed = false,
                    observedOnly = true,
                )
                return@synchronized A11yRouteResult(consume = false)
            }

            if (key in orphanedA11yUps) {
                if (!input.actionDown) {
                    orphanedA11yUps.remove(key)
                    diagnostics.recordAccessibilityRx(category, role, actStr, eligibleNow, "CONSUME_ORPHAN_UP", consumed = true, observedOnly = false)
                    return@synchronized A11yRouteResult(consume = true, stopRepeat = true, repeatDeviceId = input.deviceId, repeatKeyCode = normalizedCode)
                }
                if (input.repeatCount > 0) {
                    diagnostics.recordAccessibilityRx(category, role, actStr, eligibleNow, "CONSUME_ORPHAN_RPT", consumed = true, observedOnly = false)
                    return@synchronized A11yRouteResult(consume = true)
                }
                // Fresh DOWN (repeat == 0) means the earlier UP was lost. Recover cleanly.
                orphanedA11yUps.remove(key)
            }

            if (captureMode == CaptureMode.NARROW_META_ONLY &&
                !a11yPolicy.isConsumed(key.first, key.second) &&
                !RdpKeyMapper.isNarrowMetaTarget(normalizedCode, input.keyCode, input.scanCode, allowHomeAsWin) &&
                !(input.isCtrlPressed && input.isAltPressed && normalizedCode == KeyEvent.KEYCODE_SPACE)
            ) {
                return@synchronized A11yRouteResult(consume = false)
            }

            if (normalizedCode == KeyEvent.KEYCODE_HOME && !allowHomeAsWin && !a11yPolicy.isConsumed(key.first, key.second)) {
                return@synchronized A11yRouteResult(consume = false)
            }

            // Intercept Ctrl+Alt+Space for TV session shortcut menu when captured by Accessibility.
            if (normalizedCode == KeyEvent.KEYCODE_SPACE &&
                input.isCtrlPressed &&
                input.isAltPressed &&
                input.actionDown &&
                input.repeatCount == 0 &&
                eligibleNow
            ) {
                releaseAndOrphanLocked(resetDiagnosticsGen = false)
                orphanedA11yUps.add(key)
                menuSinkToOpen = activeSink
                diagnostics.recordAccessibilityRx(category, role, actStr, true, "OPEN_SHORTCUT_MENU", consumed = true, observedOnly = false)
                return@synchronized A11yRouteResult(consume = true, stopRepeat = true)
            }

            val decision = a11yPolicy.decide(key.first, key.second, input.actionDown, input.repeatCount, eligibleNow)
            if (!decision.consume) {
                val reason = when {
                    circuitBrokenGeneration == currentGeneration && currentGeneration > 0L -> "PASS(CIRCUIT)"
                    !eligibleNow -> "PASS(INELIGIBLE)"
                    else -> "PASS(UNTRACKED)"
                }
                diagnostics.recordAccessibilityRx(category, role, actStr, false, reason, consumed = false, observedOnly = false)
                return@synchronized A11yRouteResult(consume = false)
            }

            if (!decision.forward || activeSink == null) {
                diagnostics.recordAccessibilityRx(category, role, actStr, false, "CONSUME_TAIL", consumed = true, observedOnly = false)
                return@synchronized A11yRouteResult(
                    consume = true,
                    stopRepeat = !input.actionDown,
                    repeatDeviceId = input.deviceId,
                    repeatKeyCode = normalizedCode,
                )
            }

            val vk = RdpKeyMapper.virtualKey(normalizedCode, allowHomeAsWin, DeviceRole.KEYBOARD)
            val unicode = if (input.actionDown) {
                RdpKeyMapper.printableUnicode(vk, input.unicodeChar, input.isCtrlPressed, input.isAltPressed, input.isMetaPressed)
            } else {
                0
            }

            if (vk == 0 && unicode == 0) {
                if (input.actionDown && input.repeatCount == 0) {
                    a11yPolicy.rollback(key.first, key.second)
                    diagnostics.recordAccessibilityRx(category, role, actStr, eligibleNow, "PASS(UNMAPPED)", consumed = false, observedOnly = false)
                    return@synchronized A11yRouteResult(consume = false)
                }
                return@synchronized A11yRouteResult(
                    consume = true,
                    stopRepeat = !input.actionDown,
                    repeatDeviceId = input.deviceId,
                    repeatKeyCode = normalizedCode,
                )
            }

            if (vk != 0 && input.actionDown && input.repeatCount > 0 && RdpKeyMapper.isModifierOrLockKey(normalizedCode)) {
                return@synchronized A11yRouteResult(consume = true)
            }

            val ok = if (vk != 0) {
                activeSink.sendVirtualKey(vk, input.actionDown, currentGeneration)
            } else if (input.actionDown) {
                activeSink.sendUnicodeChar(unicode, currentGeneration)
            } else {
                true
            }

            if (!ok) {
                if (input.actionDown && input.repeatCount == 0) {
                    a11yPolicy.rollback(key.first, key.second)
                    tripCircuitBreakerLocked(activeSink)
                    diagnostics.recordAccessibilityRx(
                        category = category,
                        role = role,
                        action = actStr,
                        eligibleForTrace = eligibleNow,
                        decision = "ROLLBACK_FAIL(CIRCUIT)",
                        consumed = false,
                        observedOnly = false,
                        forwarded = true,
                        jniSucceeded = false,
                        vk = vk,
                    )
                    return@synchronized A11yRouteResult(consume = false, stopRepeat = true)
                }
                tripCircuitBreakerLocked(activeSink)
                diagnostics.recordAccessibilityRx(
                    category = category,
                    role = role,
                    action = actStr,
                    eligibleForTrace = eligibleNow,
                    decision = "FAIL_CIRCUIT_OPEN",
                    consumed = true,
                    observedOnly = false,
                    isSynthesizedRepeat = isSynthesizedRepeat,
                    forwarded = true,
                    jniSucceeded = false,
                    vk = vk,
                )
                return@synchronized A11yRouteResult(
                    consume = true,
                    stopRepeat = true,
                    repeatDeviceId = input.deviceId,
                    repeatKeyCode = normalizedCode,
                )
            }

            val shouldRepeat = input.actionDown &&
                input.repeatCount == 0 &&
                RdpKeyMapper.isRepeatable(normalizedCode)
            diagnostics.recordAccessibilityRx(
                category = category,
                role = role,
                action = actStr,
                eligibleForTrace = eligibleNow,
                decision = "CONSUME+FWD",
                consumed = true,
                observedOnly = false,
                isSynthesizedRepeat = isSynthesizedRepeat,
                forwarded = true,
                jniSucceeded = true,
                vk = vk,
            )
            A11yRouteResult(
                consume = true,
                startRepeat = shouldRepeat,
                stopRepeat = !input.actionDown,
                repeatDeviceId = input.deviceId,
                repeatKeyCode = normalizedCode,
            )
        }

        menuSinkToOpen?.let {
            notifyInterrupt()
            it.openShortcutMenu()
        }
        return result
    }

    fun routeFromActivity(
        input: RouterKeyInput,
        role: DeviceRole,
        allowHomeAsWin: Boolean = false,
    ): ActivityRouteResult {
        var menuSinkToOpen: SessionInputSink? = null
        val result: ActivityRouteResult = synchronized(lock) {
            if (!input.actionDown &&
                pendingRemoteBackDeviceId == input.deviceId &&
                input.keyCode == KeyEvent.KEYCODE_BACK
            ) {
                pendingRemoteBackDeviceId = null
                return@synchronized ActivityRouteResult.Consume
            }

            if (!sessionUiActive || localDialogCount > 0) {
                if (input.actionDown && input.keyCode == KeyEvent.KEYCODE_BACK) {
                    pendingRemoteBackDeviceId = null
                }
                return@synchronized ActivityRouteResult.PassThrough
            }

            val sig = EventSignature(input.deviceId, input.keyCode, input.actionDown, input.repeatCount, input.eventTimeMs)
            if (sig == lastActivityEventSig) {
                return@synchronized ActivityRouteResult.Consume
            }

            val shortcutPair = input.deviceId to input.keyCode
            if (pendingShortcutConsumeUp == shortcutPair) {
                if (!input.actionDown) pendingShortcutConsumeUp = null
                lastActivityEventSig = sig
                return@synchronized ActivityRouteResult.Consume
            }

            val category = RdpKeyMapper.coarseCategory(input.keyCode, role)
            val actStr = when {
                !input.actionDown -> "UP"
                input.repeatCount > 0 -> "RPT"
                else -> "DOWN"
            }

            // Shortcut chord or Remote Menu button opens Android shortcut menu cleanly.
            val isShortcutTrigger = (input.keyCode == KeyEvent.KEYCODE_SPACE && input.isCtrlPressed && input.isAltPressed) ||
                (input.keyCode == KeyEvent.KEYCODE_MENU && role != DeviceRole.KEYBOARD)
            if (isShortcutTrigger) {
                if (input.actionDown && input.repeatCount == 0 && sink != null && !closedOrClosing) {
                    releaseAndOrphanLocked(resetDiagnosticsGen = false)
                    pendingShortcutConsumeUp = shortcutPair
                    menuSinkToOpen = sink
                    diagnostics.recordActivityRx(category, role, actStr, true, "OPEN_SHORTCUT_MENU")
                }
                lastActivityEventSig = sig
                return@synchronized ActivityRouteResult.Consume
            }

            if (RdpKeyMapper.isSystemProtectedKey(input.keyCode)) {
                return@synchronized ActivityRouteResult.PassThrough
            }

            val activeSink = sink
            val sessionReadyAndActive = isSessionEligibleLocked() && activeSink != null

            // TV remote handling (plus non-keyboard D-pad/Back).
            // A device the user marked 'Ignore' must never type or navigate while a session is up.
            if (role == DeviceRole.IGNORED && sessionReadyAndActive) {
                diagnostics.recordActivityRx(category, role, actStr, false, "DROP_IGNORED")
                lastActivityEventSig = sig
                return@synchronized ActivityRouteResult.Consume
            }
            // A mouse's extra buttons (e.g. side Back) behave like remote keys, as before.
            val isRemoteLike = role == DeviceRole.REMOTE || role == DeviceRole.OTHER || role == DeviceRole.MOUSE
            if (isRemoteLike || (role == DeviceRole.VIRTUAL && isVirtualRemoteKey(input.keyCode))) {
                if (input.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (input.actionDown && input.repeatCount == 0) {
                        pendingRemoteBackDeviceId = input.deviceId
                        releaseAndOrphanLocked(resetDiagnosticsGen = false)
                        diagnostics.recordActivityRx(category, role, actStr, sessionReadyAndActive, "REMOTE_BACK_DISCONNECT")
                        lastActivityEventSig = sig
                        return@synchronized ActivityRouteResult.DisconnectToHome
                    }
                    lastActivityEventSig = sig
                    return@synchronized ActivityRouteResult.Consume
                }

                if (isRemoteNavigationKey(input.keyCode, role)) {
                    // Product rule: a TV remote never drives the remote pointer. Consume
                    // navigation/OK keys so they do not leak to the Android UI behind the session.
                    diagnostics.recordActivityRx(category, role, actStr, false, "DROP_RMT(NO_POINTER)")
                    lastActivityEventSig = sig
                    return@synchronized ActivityRouteResult.Consume
                }

                return@synchronized ActivityRouteResult.PassThrough
            }

            // Keyboard (or non-remote key from VIRTUAL soft IME).
            val normalizedCode = RdpKeyMapper.normalizeKeyCode(input.keyCode, input.scanCode, DeviceRole.KEYBOARD)
            if (normalizedCode == KeyEvent.KEYCODE_HOME && !allowHomeAsWin) {
                return@synchronized ActivityRouteResult.PassThrough
            }

            val vk = RdpKeyMapper.virtualKey(normalizedCode, allowHomeAsWin, DeviceRole.KEYBOARD)
            val unicode = if (input.actionDown) {
                RdpKeyMapper.printableUnicode(vk, input.unicodeChar, input.isCtrlPressed, input.isAltPressed, input.isMetaPressed)
            } else {
                0
            }
            val key = input.deviceId to normalizedCode

            if (vk == 0 && unicode == 0) {
                return@synchronized ActivityRouteResult.PassThrough
            }

            if (!isSessionEligibleLocked() || activeSink == null) {
                if (!input.actionDown) activeActivityKeys.remove(key)
                diagnostics.recordActivityRx(category, role, actStr, false, "DROP(NOT_READY)", vk = vk)
                lastActivityEventSig = sig
                return@synchronized ActivityRouteResult.Consume
            }

            // Avoid sending duplicate press if Accessibility already holds this key.
            if (a11yPolicy.isConsumed(key.first, key.second)) {
                diagnostics.recordActivityRx(category, role, actStr, true, "SKIP(A11Y_OWNED)", vk = vk)
                lastActivityEventSig = sig
                return@synchronized ActivityRouteResult.Consume
            }

            if (vk != 0 && input.actionDown && input.repeatCount > 0 && RdpKeyMapper.isModifierOrLockKey(normalizedCode)) {
                lastActivityEventSig = sig
                return@synchronized ActivityRouteResult.Consume
            }

            val ok = if (vk != 0) {
                if (input.actionDown) activeActivityKeys.add(key) else activeActivityKeys.remove(key)
                activeSink.sendVirtualKey(vk, input.actionDown, currentGeneration)
            } else if (input.actionDown) {
                activeSink.sendUnicodeChar(unicode, currentGeneration)
            } else {
                true
            }

            diagnostics.recordActivityRx(
                category = category,
                role = role,
                action = actStr,
                eligibleForTrace = true,
                decision = if (ok) "ACT_FWD" else "ACT_JNI_DROP",
                forwarded = true,
                jniSucceeded = ok,
                vk = vk,
            )
            lastActivityEventSig = sig
            ActivityRouteResult.Consume
        }

        menuSinkToOpen?.let {
            notifyInterrupt()
            it.openShortcutMenu()
        }
        return result
    }

    private fun isVirtualRemoteKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_BACK ||
            keyCode == KeyEvent.KEYCODE_MENU ||
            keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER

    private fun isRemoteNavigationKey(keyCode: Int, role: DeviceRole): Boolean =
        keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER ||
            (role == DeviceRole.REMOTE && keyCode == KeyEvent.KEYCODE_ENTER)

    private fun tripCircuitBreakerLocked(activeSink: SessionInputSink?) {
        if (currentGeneration > 0L) {
            circuitBrokenGeneration = currentGeneration
        }
        val activeKeys = a11yPolicy.snapshotAndClear()
        orphanedA11yUps.addAll(activeKeys)
        activeSink?.let {
            val released = it.releaseHeldKeys()
            if (released > 0) diagnostics.recordReleaseAll(released)
        }
        publishStateLocked()
    }

    private fun releaseAndOrphanLocked(resetDiagnosticsGen: Boolean) {
        val activeKeys = a11yPolicy.snapshotAndClear()
        orphanedA11yUps.addAll(activeKeys)
        activeActivityKeys.clear()
        lastActivityEventSig = null
        sink?.let {
            val released = it.releaseHeldKeys()
            if (released > 0) diagnostics.recordReleaseAll(released)
        }
        if (resetDiagnosticsGen) {
            circuitBrokenGeneration = 0L
        }
    }

    private fun publishStateLocked() {
        diagnostics.updateSessionStatus(
            generation = currentGeneration,
            isEligible = isSessionEligibleLocked(),
            isCircuitBroken = circuitBrokenGeneration == currentGeneration && currentGeneration > 0L,
        )
    }

    private fun notifyInterrupt() {
        captureInterruptedListener?.invoke()
    }

    companion object {
        val global = SessionInputRouter()
    }
}
