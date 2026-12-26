package com.example.tvremote

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.widget.Toast

/** Optional, session-scoped keyboard capture. Never records or transmits typing outside sessions. */
class KeyboardCaptureService : AccessibilityService() {

    private val repeatHandler = Handler(Looper.getMainLooper())
    private var repeatEvent: KeyEvent? = null
    private var repeatRole: DeviceRole = DeviceRole.KEYBOARD
    @Volatile private var serviceBound = false

    private val repeatRunnable = object : Runnable {
        override fun run() {
            val base = repeatEvent
            if (base == null || !serviceBound) {
                stopRepeat()
                return
            }
            val prefEnabled = enabled(this@KeyboardCaptureService)
            val mode = captureMode(this@KeyboardCaptureService)
            if (!prefEnabled || mode == CaptureMode.DISABLED || !SessionInputRouter.global.isSessionEligible()) {
                stopRepeat()
                return
            }
            val next = KeyEvent.changeTimeRepeat(
                base,
                SystemClock.uptimeMillis(),
                base.repeatCount + 1,
            )
            val result = SessionInputRouter.global.routeFromAccessibility(
                input = RouterKeyInput.from(next),
                role = repeatRole,
                captureEnabled = true,
                captureMode = mode,
                allowHomeAsWin = allowHomeAsWin(this@KeyboardCaptureService),
                isSynthesizedRepeat = true,
            )
            if (!result.consume || result.stopRepeat) {
                stopRepeat()
                return
            }
            repeatEvent = next
            repeatHandler.postDelayed(this, ViewConfiguration.getKeyRepeatDelay().toLong())
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceBound = true
        val info = AccessibilityServiceInfo().apply {
            packageNames = arrayOf(applicationContext.packageName)
            eventTypes = AccessibilityEvent.TYPES_ALL_MASK
            notificationTimeout = 100
            flags = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
        }
        serviceInfo = info
        SessionInputRouter.global.captureInterruptedListener = {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                stopRepeat()
            } else {
                repeatHandler.post { stopRepeat() }
            }
        }
        InputDiagnostics.global.updateServiceStatus(
            bound = true,
            prefEnabled = enabled(this),
            mode = captureMode(this),
        )
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() {
        stopRepeat()
        SessionInputRouter.global.onCaptureDisabledByUser()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        serviceBound = false
        stopRepeat()
        SessionInputRouter.global.captureInterruptedListener = null
        InputDiagnostics.global.updateServiceStatus(
            bound = false,
            prefEnabled = enabled(this),
            mode = captureMode(this),
        )
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        serviceBound = false
        stopRepeat()
        SessionInputRouter.global.captureInterruptedListener = null
        InputDiagnostics.global.updateServiceStatus(
            bound = false,
            prefEnabled = enabled(this),
            mode = captureMode(this),
        )
        super.onDestroy()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) {
            return false
        }
        // Side buttons of a mouse look like Back/Forward keys; the session screen handles those.
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) return false
        val prefEnabled = enabled(this)
        val mode = captureMode(this)
        val role = DeviceClassifier.classifyEventDevice(this, event.device)
        val result = SessionInputRouter.global.routeFromAccessibility(
            input = RouterKeyInput.from(event),
            role = role,
            captureEnabled = prefEnabled,
            captureMode = mode,
            allowHomeAsWin = allowHomeAsWin(this),
            isSynthesizedRepeat = false,
        )
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (result.consume && result.startRepeat) {
                stopRepeat()
                repeatRole = role
                repeatEvent = KeyEvent(event)
                repeatHandler.postDelayed(repeatRunnable, ViewConfiguration.getKeyRepeatTimeout().toLong())
            } else if (result.stopRepeat || event.repeatCount == 0) {
                stopRepeat()
            }
        } else {
            val activeRepeat = repeatEvent
            if (result.stopRepeat ||
                (activeRepeat != null &&
                    activeRepeat.deviceId == result.repeatDeviceId &&
                    RdpKeyMapper.normalizeKeyCode(activeRepeat.keyCode, activeRepeat.scanCode, repeatRole) == result.repeatKeyCode)
            ) {
                stopRepeat()
            }
        }
        return result.consume
    }

    private fun stopRepeat() {
        repeatHandler.removeCallbacks(repeatRunnable)
        repeatEvent = null
    }

    companion object {
        private const val PREF_NAME = "keyboard_capture"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_MODE = "capture_mode"
        private const val KEY_HOME_AS_WIN = "home_as_win"
        private const val KEY_AWAITING_SYS_ENABLE = "awaiting_sys_enable"
        private const val KEY_DISCLOSURE_ACCEPTED = "disclosure_accepted"

        @Volatile var foreground = false

        private fun prefs(context: Context) =
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

        /**
         * The app-level opt-in is retired: special keys are mandatory, so the app side is always
         * "on". Only the system Accessibility switch (and capture mode) decide whether keys flow.
         */
        @Suppress("UNUSED_PARAMETER")
        fun enabled(context: Context): Boolean = true

        /**
         * Legacy entry point. Turning "on" records that the user accepted the disclosure; turning
         * "off" is ignored (nothing in the app can switch capture off any more).
         */
        fun setEnabled(context: Context, value: Boolean) {
            if (value) recordDisclosureConsent(context)
            syncDiagnostics(context)
        }

        /** Persists that the user confirmed the Accessibility privacy disclosure. */
        fun recordDisclosureConsent(context: Context) {
            prefs(context).edit().putBoolean(KEY_DISCLOSURE_ACCEPTED, true).apply()
        }

        /**
         * True once the user confirmed the disclosure, or (migration) had the legacy opt-in
         * pref switched on in an earlier version.
         */
        fun hasDisclosureConsent(context: Context): Boolean {
            val p = prefs(context)
            if (p.getBoolean(KEY_DISCLOSURE_ACCEPTED, false)) return true
            if (p.getBoolean(KEY_ENABLED, false)) {
                p.edit().putBoolean(KEY_DISCLOSURE_ACCEPTED, true).apply()
                return true
            }
            return false
        }

        /**
         * Turns the Accessibility service on without the TV Settings round trip, but only when
         * the user already gave consent AND WRITE_SECURE_SETTINGS was granted via adb. Silent
         * no-op (returns the current state) otherwise. Never writes without consent.
         */
        fun ensureServiceEnabledIfPossible(context: Context): Boolean {
            if (isServiceEnabledInSystem(context)) return true
            if (!hasDisclosureConsent(context)) return false
            if (context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) !=
                PackageManager.PERMISSION_GRANTED
            ) return false
            return try {
                val resolver = context.contentResolver
                val flat = ComponentName(context, KeyboardCaptureService::class.java).flattenToString()
                val current = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                val entries = current?.split(':')?.filter { it.isNotBlank() } ?: emptyList()
                val alreadyListed = entries.any { it.equals(flat, ignoreCase = true) }
                if (!alreadyListed) {
                    val updated = if (current.isNullOrBlank()) flat else "$current:$flat"
                    Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, updated)
                }
                Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
                isServiceEnabledInSystem(context)
            } catch (_: SecurityException) {
                false
            } catch (_: Exception) {
                false
            }
        }

        /** Called when the user is about to be sent to TV Settings after the disclosure dialog. */
        fun setAwaitingSystemEnable(context: Context, waiting: Boolean) {
            if (waiting) recordDisclosureConsent(context)
            prefs(context).edit().putBoolean(KEY_AWAITING_SYS_ENABLE, waiting).apply()
        }

        fun isAwaitingSystemEnable(context: Context): Boolean =
            prefs(context).getBoolean(KEY_AWAITING_SYS_ENABLE, false)

        /**
         * Synchronizes pending opt-in capture state when the activity resumes from TV Settings.
         * Returns true if the user tried enabling capture in TV Settings and backed out without
         * turning on the system Accessibility switch.
         */
        fun onHostResumed(context: Context): Boolean {
            val sysOn = isServiceEnabledInSystem(context)
            var incompleteAttempt = false
            if (isAwaitingSystemEnable(context)) {
                prefs(context).edit().putBoolean(KEY_AWAITING_SYS_ENABLE, false).apply()
                if (!sysOn) incompleteAttempt = true
            }
            syncDiagnostics(context)
            return incompleteAttempt
        }

        fun captureMode(context: Context): CaptureMode {
            val raw = prefs(context).getString(KEY_MODE, CaptureMode.FULL_SESSION.name)
            return runCatching { CaptureMode.valueOf(raw ?: CaptureMode.FULL_SESSION.name) }
                .getOrDefault(CaptureMode.FULL_SESSION)
        }

        fun setCaptureMode(context: Context, mode: CaptureMode) {
            prefs(context).edit().putString(KEY_MODE, mode.name).apply()
            syncDiagnostics(context)
        }

        fun allowHomeAsWin(context: Context): Boolean =
            prefs(context).getBoolean(KEY_HOME_AS_WIN, false)

        fun setAllowHomeAsWin(context: Context, allow: Boolean) {
            prefs(context).edit().putBoolean(KEY_HOME_AS_WIN, allow).apply()
        }

        fun isServiceEnabledInSystem(context: Context): Boolean {
            val am = context.getSystemService(AccessibilityManager::class.java) ?: return false
            val enabledList = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            val expectedName = KeyboardCaptureService::class.java.name
            return enabledList.any { info ->
                val svc = info.resolveInfo?.serviceInfo
                svc != null && svc.packageName == context.packageName && svc.name == expectedName
            }
        }

        fun isSpecialKeysActive(context: Context): Boolean =
            isServiceEnabledInSystem(context) && captureMode(context) != CaptureMode.DISABLED

        fun syncDiagnostics(context: Context) {
            InputDiagnostics.global.updateServiceStatus(
                bound = InputDiagnostics.global.snapshot().serviceBound || isServiceEnabledInSystem(context),
                prefEnabled = enabled(context),
                mode = captureMode(context),
            )
        }

        fun openAccessibilitySettings(context: Context): Boolean {
            val actions = listOf(
                Settings.ACTION_ACCESSIBILITY_SETTINGS,
                "android.settings.ACCESSIBILITY_TV_OEM_LINK",
                Settings.ACTION_SETTINGS,
            )
            for (action in actions) {
                val intent = Intent(action)
                val candidates = context.packageManager.queryIntentActivities(
                    intent,
                    PackageManager.MATCH_DEFAULT_ONLY,
                )
                for (candidate in candidates) {
                    val info = candidate.activityInfo ?: continue
                    if (!info.exported || !info.enabled ||
                        info.packageName.contains("frameworkpackagestubs") ||
                        info.name.contains("Stub", ignoreCase = true)
                    ) continue
                    try {
                        context.startActivity(
                            Intent(intent).setComponent(ComponentName(info.packageName, info.name)),
                        )
                        if (action == Settings.ACTION_SETTINGS) {
                            Toast.makeText(
                                context,
                                "Open Accessibility → TVComp keyboard capture",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                        return true
                    } catch (_: ActivityNotFoundException) {
                        // Try next supported TV settings screen.
                    } catch (_: SecurityException) {
                        // Ignore inaccessible OEM settings components.
                    }
                }
            }
            AlertDialog.Builder(context)
                .setTitle("Open Accessibility on your TV")
                .setMessage(
                    "Your TV did not open Accessibility settings directly. Use your TV remote to go to ${FormFactor.word} Settings → Accessibility → TVComp keyboard capture and turn it On.",
                )
                .setPositiveButton("OK", null)
                .show()
            return false
        }

        fun showSetup(context: Context) {
            syncDiagnostics(context)
            val sysOn = isServiceEnabledInSystem(context)
            val mode = captureMode(context)
            val devices = DeviceClassifier.connectedDevices(context)
            val kbdCount = devices.count { it.role == DeviceRole.KEYBOARD }
            val rmtCount = devices.count { it.role == DeviceRole.REMOTE }

            val modeText = when {
                !sysOn -> "Waiting for ${FormFactor.word} Accessibility"
                mode == CaptureMode.FULL_SESSION -> "Full session capture"
                mode == CaptureMode.NARROW_META_ONLY -> "Win & system keys only"
                mode == CaptureMode.OBSERVATION_ONLY -> "Observe only (no consume)"
                else -> "Disabled"
            }

            AlertDialog.Builder(context)
                .setTitle("Keyboard capture & input")
                .setMessage(
                    "Status: App = $modeText\n" +
                        "${FormFactor.word} Accessibility service = ${if (sysOn) "Enabled" else "Off"}\n" +
                        "Detected: $kbdCount keyboard(s), $rmtCount remote(s)\n\n" +
                        "TVComp needs the Accessibility service so physical Win/Start and OS-intercepted keys reach your computer during an active desktop session. " +
                        "Key contents are never recorded or stored.",
                )
                .setPositiveButton(if (sysOn) "Open TV settings" else "Enable and open settings") { _, _ ->
                    setAwaitingSystemEnable(context, true)
                    openAccessibilitySettings(context)
                }
                .setNeutralButton("Options & devices") { _, _ ->
                    showOptionsDialog(context)
                }
                .setNegativeButton("Close", null)
                .show()
        }

        private fun showOptionsDialog(context: Context) {
            val mode = captureMode(context)
            val homeAsWin = allowHomeAsWin(context)
            val hudOn = InputDiagnostics.global.hudEnabled.get()
            val traceOn = InputDiagnostics.global.verboseFixedTestEnabled.get()
            val items = arrayOf(
                "Capture mode: ${modeLabel(mode)}",
                "Home key on keyboard: ${if (homeAsWin) "Send as Win key" else "Keep TV Home"}",
                "On-screen Input HUD: ${if (hudOn) "On" else "Off"}",
                "Fixed-test Logcat trace (RdpInputDiag): ${if (traceOn) "On" else "Off"}",
                "Connected input devices & roles…",
                "Reset HUD counters",
            )
            AlertDialog.Builder(context)
                .setTitle("Capture mode & diagnostics")
                .setItems(items) { _, which ->
                    when (which) {
                        0 -> showModePicker(context)
                        1 -> {
                            setAllowHomeAsWin(context, !homeAsWin)
                            showOptionsDialog(context)
                        }
                        2 -> {
                            InputDiagnostics.global.setHudEnabled(!hudOn)
                            showOptionsDialog(context)
                        }
                        3 -> {
                            InputDiagnostics.global.setVerboseFixedTestEnabled(!traceOn)
                            showOptionsDialog(context)
                        }
                        4 -> showDevicesDialog(context)
                        5 -> {
                            InputDiagnostics.global.resetCounters()
                            showOptionsDialog(context)
                        }
                    }
                }
                .setNegativeButton("Back") { _, _ -> showSetup(context) }
                .show()
        }

        private fun showModePicker(context: Context) {
            val modes = arrayOf(
                CaptureMode.FULL_SESSION,
                CaptureMode.NARROW_META_ONLY,
                CaptureMode.OBSERVATION_ONLY,
            )
            val labels = arrayOf(
                "Full session capture (capture all keyboard keys + Win in session)",
                "Win & system keys only (ordinary keys go directly to App)",
                "Observe only (count keys in HUD, never consume)",
            )
            AlertDialog.Builder(context)
                .setTitle("Select Accessibility capture mode")
                .setItems(labels) { _, which ->
                    setCaptureMode(context, modes[which])
                    showOptionsDialog(context)
                }
                .setNegativeButton("Cancel") { _, _ -> showOptionsDialog(context) }
                .show()
        }

        private fun showDevicesDialog(context: Context) {
            val devices = DeviceClassifier.connectedDevices(context)
            if (devices.isEmpty()) {
                AlertDialog.Builder(context)
                    .setTitle("Input devices")
                    .setMessage("No external or physical input devices detected.")
                    .setPositiveButton("OK") { _, _ -> showOptionsDialog(context) }
                    .show()
                return
            }
            val labels = devices.map { dev ->
                val ext = if (dev.descriptor.isExternal) "ext" else "int"
                val ov = if (dev.override == DeviceRoleOverride.AUTO) "Auto" else "Manual: ${dev.override.label}"
                "${dev.descriptor.name.ifBlank { "Device ${dev.descriptor.id}" }} → ${dev.effectiveRoleLabel()} ($ext, $ov)"
            }.toTypedArray()
            AlertDialog.Builder(context)
                .setTitle("Tap a device to cycle Auto / Keyboard / Mouse / TV remote / Ignore")
                .setItems(labels) { _, idx ->
                    val target = devices[idx]
                    val next = target.override.next()
                    DeviceRoleStore.setOverride(context, target.descriptor.stableKey, next)
                    showDevicesDialog(context)
                }
                .setNegativeButton("Back") { _, _ -> showOptionsDialog(context) }
                .show()
        }

        private fun modeLabel(mode: CaptureMode): String = when (mode) {
            CaptureMode.FULL_SESSION -> "Full session"
            CaptureMode.NARROW_META_ONLY -> "Win & system keys only"
            CaptureMode.OBSERVATION_ONLY -> "Observe only"
            CaptureMode.DISABLED -> "Disabled"
        }
    }
}
