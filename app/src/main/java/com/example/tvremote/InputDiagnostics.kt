package com.example.tvremote

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Privacy-safe diagnostic telemetry and opt-in live HUD / fixed-test tracing.
 * Never records or logs typed characters, passwords, unicode values, or clipboard text.
 */
class InputDiagnostics(
    private val logger: (String) -> Unit = { msg -> android.util.Log.i(TAG, msg) },
) {
    data class Snapshot(
        val a11yRx: Long = 0,
        val a11yConsumed: Long = 0,
        val a11yObserved: Long = 0,
        val a11yRepeats: Long = 0,
        val actRx: Long = 0,
        val routerFwd: Long = 0,
        val jniOk: Long = 0,
        val jniDrop: Long = 0,
        val lastSource: String = "-",
        val lastAction: String = "-",
        val lastCategory: String = "-",
        val lastRole: String = "-",
        val lastVkHex: String = "-",
        val lastDecision: String = "IDLE",
        val hudEnabled: Boolean = false,
        val verboseFixedTestEnabled: Boolean = false,
        val serviceBound: Boolean = false,
        val serviceEnabledPref: Boolean = false,
        val captureMode: CaptureMode = CaptureMode.FULL_SESSION,
        val activeGeneration: Long = 0,
        val eligible: Boolean = false,
        val circuitBroken: Boolean = false,
    )

    private val a11yRx = AtomicLong()
    private val a11yConsumed = AtomicLong()
    private val a11yObserved = AtomicLong()
    private val a11yRepeats = AtomicLong()
    private val actRx = AtomicLong()
    private val routerFwd = AtomicLong()
    private val jniOk = AtomicLong()
    private val jniDrop = AtomicLong()

    @Volatile private var lastSource = "-"
    @Volatile private var lastAction = "-"
    @Volatile private var lastCategory = "-"
    @Volatile private var lastRole = "-"
    @Volatile private var lastVkHex = "-"
    @Volatile private var lastDecision = "IDLE"
    @Volatile private var activeGeneration = 0L
    @Volatile private var eligible = false
    @Volatile private var circuitBroken = false
    @Volatile private var serviceBound = false
    @Volatile private var serviceEnabledPref = false
    @Volatile private var captureMode = CaptureMode.FULL_SESSION

    val hudEnabled = AtomicBoolean(false)
    val verboseFixedTestEnabled = AtomicBoolean(false)
    private val version = AtomicInteger(0)

    private val _state = MutableStateFlow(Snapshot())
    val state: StateFlow<Snapshot> = _state.asStateFlow()

    fun setHudEnabled(enabled: Boolean) {
        hudEnabled.set(enabled)
        publish()
    }

    fun setVerboseFixedTestEnabled(enabled: Boolean) {
        verboseFixedTestEnabled.set(enabled)
        publish()
    }

    fun updateServiceStatus(bound: Boolean, prefEnabled: Boolean, mode: CaptureMode) {
        serviceBound = bound
        serviceEnabledPref = prefEnabled
        captureMode = mode
        publish()
    }

    fun updateSessionStatus(generation: Long, isEligible: Boolean, isCircuitBroken: Boolean) {
        activeGeneration = generation
        eligible = isEligible
        circuitBroken = isCircuitBroken
        publish()
    }

    fun recordAccessibilityRx(
        category: String,
        role: DeviceRole,
        action: String,
        eligibleForTrace: Boolean,
        decision: String,
        consumed: Boolean,
        observedOnly: Boolean,
        isSynthesizedRepeat: Boolean = false,
        forwarded: Boolean = false,
        jniSucceeded: Boolean? = null,
        vk: Int = 0,
    ) {
        a11yRx.incrementAndGet()
        if (consumed) a11yConsumed.incrementAndGet()
        if (observedOnly) a11yObserved.incrementAndGet()
        if (isSynthesizedRepeat && forwarded) a11yRepeats.incrementAndGet()
        if (forwarded) routerFwd.incrementAndGet()
        if (jniSucceeded == true) jniOk.incrementAndGet()
        if (jniSucceeded == false) jniDrop.incrementAndGet()
        updateLast("A11Y", action, category, role, vk, decision, eligibleForTrace)
    }

    fun recordActivityRx(
        category: String,
        role: DeviceRole,
        action: String,
        eligibleForTrace: Boolean,
        decision: String,
        forwarded: Boolean = false,
        jniSucceeded: Boolean? = null,
        vk: Int = 0,
    ) {
        actRx.incrementAndGet()
        if (forwarded) routerFwd.incrementAndGet()
        if (jniSucceeded == true) jniOk.incrementAndGet()
        if (jniSucceeded == false) jniDrop.incrementAndGet()
        updateLast("ACT", action, category, role, vk, decision, eligibleForTrace)
    }

    fun recordMenuAction(category: String, jniSucceeded: Boolean, vk: Int, decision: String) {
        routerFwd.incrementAndGet()
        if (jniSucceeded) jniOk.incrementAndGet() else jniDrop.incrementAndGet()
        updateLast("MENU", "CHORD", category, DeviceRole.OTHER, vk, decision, eligibleForTrace = true)
    }

    fun recordReleaseAll(releasedCount: Int) {
        if (releasedCount > 0) {
            jniOk.addAndGet(releasedCount.toLong())
        }
        updateLast("SYS", "RELEASE", "ALL", DeviceRole.OTHER, 0, "RELEASED($releasedCount)", eligibleForTrace = false)
    }

    fun resetCounters() {
        a11yRx.set(0)
        a11yConsumed.set(0)
        a11yObserved.set(0)
        a11yRepeats.set(0)
        actRx.set(0)
        routerFwd.set(0)
        jniOk.set(0)
        jniDrop.set(0)
        lastDecision = "RESET"
        publish()
    }

    fun snapshot(): Snapshot = Snapshot(
        a11yRx = a11yRx.get(),
        a11yConsumed = a11yConsumed.get(),
        a11yObserved = a11yObserved.get(),
        a11yRepeats = a11yRepeats.get(),
        actRx = actRx.get(),
        routerFwd = routerFwd.get(),
        jniOk = jniOk.get(),
        jniDrop = jniDrop.get(),
        lastSource = lastSource,
        lastAction = lastAction,
        lastCategory = lastCategory,
        lastRole = lastRole,
        lastVkHex = lastVkHex,
        lastDecision = lastDecision,
        hudEnabled = hudEnabled.get(),
        verboseFixedTestEnabled = verboseFixedTestEnabled.get(),
        serviceBound = serviceBound,
        serviceEnabledPref = serviceEnabledPref,
        captureMode = captureMode,
        activeGeneration = activeGeneration,
        eligible = eligible,
        circuitBroken = circuitBroken,
    )

    private fun updateLast(
        source: String,
        action: String,
        category: String,
        role: DeviceRole,
        vk: Int,
        decision: String,
        eligibleForTrace: Boolean,
    ) {
        lastSource = source
        lastAction = action
        lastCategory = category
        lastRole = role.name
        lastVkHex = if (vk != 0) "0x" + vk.toString(16).uppercase() else "-"
        lastDecision = decision
        if (verboseFixedTestEnabled.get() && eligibleForTrace) {
            logger(
                "gen=$activeGeneration src=$source role=${role.name} cat=$category act=$action vk=$lastVkHex dec=$decision",
            )
        }
        publish()
    }

    private fun publish() {
        version.incrementAndGet()
        _state.value = snapshot()
    }

    companion object {
        const val TAG = "RdpInputDiag"
        val global = InputDiagnostics()
    }
}
