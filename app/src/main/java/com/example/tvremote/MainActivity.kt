package com.example.tvremote

import android.app.Activity
import android.hardware.input.InputManager
import android.media.AudioManager
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var inputManager: InputManager? = null
    private val uiRefreshTick = MutableStateFlow(0)
    private val incompleteA11yAttempt = MutableStateFlow(false)

    private val inputDeviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) {
            DeviceClassifier.invalidateMouseCache()
            uiRefreshTick.value++
        }

        override fun onInputDeviceChanged(deviceId: Int) {
            DeviceClassifier.invalidateMouseCache()
            uiRefreshTick.value++
        }

        override fun onInputDeviceRemoved(deviceId: Int) {
            SessionInputRouter.global.onInputDeviceRemoved(deviceId)
            DeviceClassifier.invalidateMouseCache()
            uiRefreshTick.value++
        }
    }

    // Refresh the UI the moment the system accessibility-service list changes (service enabled,
    // disabled or re-enabled after an update), instead of waiting for an unrelated event.
    private val a11ySettingObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            uiRefreshTick.value++
            // The accessibility manager can lag a moment behind the setting while the service binds.
            val h = Handler(Looper.getMainLooper())
            h.postDelayed({ uiRefreshTick.value++ }, 600L)
            h.postDelayed({ uiRefreshTick.value++ }, 1800L)
        }
    }

    private var leftAtMs = 0L

    // Leaving the app locks it. The one exception is the short trip to TV Settings to turn on
    // Special keys, which the app itself starts.
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        leftAtMs = SystemClock.elapsedRealtime()
        if (KeyboardCaptureService.isAwaitingSystemEnable(this)) return
        // On a phone people hop between apps, so a short trip away keeps the session.
        if (FormFactor.isTv) lock() else lockLater.postDelayed(lockTask, 120_000L)
    }

    private val lockLater = Handler(Looper.getMainLooper())
    private val lockTask = Runnable { lock() }

    private fun lock() {
        if (!AppLock.unlocked) return
        if (SessionState.connected) SessionState.disconnectToHome("Locked. Your computer session remains active.")
        AppLock.unlocked = false
    }

    override fun onResume() {
        super.onResume()
        lockLater.removeCallbacks(lockTask)
        if (leftAtMs != 0L && SystemClock.elapsedRealtime() - leftAtMs > 120_000L) lock()
        leftAtMs = 0L
        KeyboardCaptureService.foreground = true
        KeyboardCaptureService.ensureServiceEnabledIfPossible(this)
        if (KeyboardCaptureService.onHostResumed(this)) {
            incompleteA11yAttempt.value = true
        }
        uiRefreshTick.value++
        SessionInputRouter.global.setActivityResumed(true)
        SessionInputRouter.global.setActivityWindowFocus(hasWindowFocus())
        if (SessionState.suppressSoftIme && !SessionState.allowTempTvKeyboard) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or FormFactor.adjustMode)
            val ime = getSystemService(InputMethodManager::class.java)
            val token = currentFocus?.windowToken ?: window.decorView.windowToken
            ime?.hideSoftInputFromWindow(token, 0)
        }
    }

    override fun onPause() {
        KeyboardCaptureService.foreground = false
        SessionInputRouter.global.setActivityResumed(false)
        RdpSessionView.active?.releaseKeys()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        SessionInputRouter.global.setActivityWindowFocus(hasFocus)
        if (hasFocus && SessionState.suppressSoftIme && !SessionState.allowTempTvKeyboard) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or FormFactor.adjustMode)
            val ime = getSystemService(InputMethodManager::class.java)
            val token = currentFocus?.windowToken ?: window.decorView.windowToken
            ime?.hideSoftInputFromWindow(token, 0)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        FormFactor.init(this)
        CredentialVault.initialize(this)
        KeyboardCaptureService.ensureServiceEnabledIfPossible(this)
        KeyboardCaptureService.syncDiagnostics(this)

        inputManager = getSystemService(InputManager::class.java)?.also { im ->
            im.registerInputDeviceListener(inputDeviceListener, Handler(Looper.getMainLooper()))
        }
        try {
            contentResolver.registerContentObserver(
                android.provider.Settings.Secure.getUriFor(
                    android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                ),
                false,
                a11ySettingObserver,
            )
        } catch (_: Exception) {
        }
        // The service may be re-enabled a moment after launch; re-check shortly after start-up too.
        Handler(Looper.getMainLooper()).postDelayed({ uiRefreshTick.value++ }, 1500L)

        if (FormFactor.isTv) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = 0x00000400 or 0x00000200 or 0x00001000
        } else {
            enableEdgeToEdge(
                androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            )
        }
        window.callback?.let { baseCallback ->
            window.callback = SessionWindowCallback(baseCallback)
        }
        setContent {
            val tick by uiRefreshTick.collectAsState()
            val incomplete by incompleteA11yAttempt.collectAsState()
            if (!AppLock.unlocked) {
                PinScreen()
            } else {
                TvCompApp(
                    refreshTick = tick,
                    incompleteA11yAttempt = incomplete,
                    onClearIncompleteAttempt = { incompleteA11yAttempt.value = false },
                    onRecheckDevices = { uiRefreshTick.value++ },
                )
            }
        }
    }

    override fun onDestroy() {
        lockLater.removeCallbacks(lockTask)
        inputManager?.unregisterInputDeviceListener(inputDeviceListener)
        inputManager = null
        try {
            contentResolver.unregisterContentObserver(a11ySettingObserver)
        } catch (_: Exception) {
        }
        if (isFinishing) {
            TvUiSoundEffects.release()
        }
        super.onDestroy()
    }

    private inner class SessionWindowCallback(
        private val base: Window.Callback,
    ) : Window.Callback by base {
        override fun dispatchKeyShortcutEvent(event: KeyEvent): Boolean {
            return if (handleWindowKeyEvent(event)) true else base.dispatchKeyShortcutEvent(event)
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            return if (handleWindowKeyEvent(event)) true else base.dispatchKeyEvent(event)
        }

        override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
            if (VirtualPointer.observe(event)) uiRefreshTick.value++
            return base.dispatchGenericMotionEvent(event)
        }
    }

    private fun handleWindowKeyEvent(event: KeyEvent): Boolean {
        if (RdpSessionView.active?.handleMouseSideButton(event) == true) return true
        val role = DeviceClassifier.classifyEventDevice(this, event.device)
        val allowHomeAsWin = KeyboardCaptureService.allowHomeAsWin(this)
        // A phone's Back gesture opens the session menu instead of ending the session, and there is no
        // TV remote, so every other key is a keyboard key.
        if (!FormFactor.isTv && role != DeviceRole.KEYBOARD && event.keyCode == KeyEvent.KEYCODE_BACK) return false
        val routed = if (!FormFactor.isTv && role != DeviceRole.IGNORED) DeviceRole.KEYBOARD else role
        when (SessionInputRouter.global.routeFromActivity(RouterKeyInput.from(event), routed, allowHomeAsWin)) {
            ActivityRouteResult.DisconnectToHome -> {
                SessionState.disconnectToHome("Disconnected. Your computer session remains active.")
                return true
            }
            ActivityRouteResult.Consume -> return true
            ActivityRouteResult.PassThrough -> Unit
        }

        if (event.action == KeyEvent.ACTION_DOWN) {
            val shouldSuppress = SessionState.suppressSoftIme ||
                DeviceClassifier.hasReadyKeyboardAndMouse(this).first
            if (role == DeviceRole.KEYBOARD || (shouldSuppress && !SessionState.allowTempTvKeyboard)) {
                window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or FormFactor.adjustMode)
                val ime = getSystemService(InputMethodManager::class.java)
                val token = currentFocus?.windowToken ?: window.decorView.windowToken
                ime?.hideSoftInputFromWindow(token, 0)
            }
        }
        return false
    }
}

data class Profile(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val username: String,
    val saved: Boolean,
)

internal object SessionState {
    var connected by mutableStateOf(false)
    var current by mutableStateOf<Profile?>(null)
    var pendingStatusMessage by mutableStateOf<String?>(null)
    var suppressSoftIme by mutableStateOf(false)
    // The TV on-screen keyboard is never allowed to be re-enabled temporarily.
    val allowTempTvKeyboard: Boolean get() = false

    fun disconnectToHome(statusMessage: String, clearLastSession: Boolean = false) {
        android.util.Log.i("TVCompSession", "disconnectToHome(clear=$clearLastSession): $statusMessage")
        SessionInputRouter.global.setSessionUiActive(false)
        pendingStatusMessage = statusMessage
        if (clearLastSession) {
            current = null
        }
        connected = false
    }
}

@Composable
private fun TvCompApp(
    refreshTick: Int,
    incompleteA11yAttempt: Boolean,
    onClearIncompleteAttempt: () -> Unit,
    onRecheckDevices: () -> Unit,
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val store = remember { ProfileStore(ctx) }
    var profiles by remember { mutableStateOf(store.read()) }
    var editing by remember { mutableStateOf(false) }
    var keyboardSettingsOpen by remember { mutableStateOf(false) }
    var aboutOpen by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf<Profile?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var homeBannerKey by remember { mutableIntStateOf(0) }
    var homeBannerTitle by remember { mutableStateOf("") }
    var homeBannerSubtitle by remember { mutableStateOf("") }
    var homeBannerVisible by remember { mutableStateOf(false) }
    val allowTempTvKeyboard = false

    val scope = rememberCoroutineScope()
    val preferences = remember { ctx.getSharedPreferences("welcome", android.content.Context.MODE_PRIVATE) }
    var welcome by remember { mutableStateOf(FormFactor.isTv && !preferences.getBoolean("complete", false)) }
    val gearState = remember(refreshTick) { DeviceClassifier.hasReadyKeyboardAndMouse(ctx) }
    val hasPhysicalKeyboard = gearState.first
    val hasMouse = gearState.second
    // Special keys (Accessibility service) are mandatory. Recomputed on every refreshTick (device
    // changes, activity resume); first try the silent adb-granted enable, which is idempotent.
    val specialKeysActive = remember(refreshTick) {
        KeyboardCaptureService.ensureServiceEnabledIfPossible(ctx)
        KeyboardCaptureService.isSpecialKeysActive(ctx)
    }
    val gearReady = !FormFactor.isTv || (hasPhysicalKeyboard && hasMouse && specialKeysActive)
    var handheldSettingsOpen by remember { mutableStateOf(false) }
    var showSpecialKeysDisclosure by remember { mutableStateOf(false) }

    // Keyboard + mouse + special keys gate: pending action runs once all three are present.
    var gateOpen by remember { mutableStateOf(false) }
    var gatePending by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun requireGear(action: () -> Unit) {
        if (gearReady) {
            action()
        } else {
            gatePending = action
            gateOpen = true
        }
    }

    // One-time "Good to know" streaming/performance note, once per computer (flag per profile id).
    val disclaimerPrefs = remember { ctx.getSharedPreferences("disclaimers", android.content.Context.MODE_PRIVATE) }
    var streamingPrompt by remember { mutableStateOf<Profile?>(null) }
    fun startConnection(p: Profile) {
        message = null
        homeBannerVisible = false
        SessionInputRouter.global.setSessionUiActive(true)
        SessionState.current = p
        SessionState.connected = true
        active = p
    }

    // The TV keyboard never shows while a physical keyboard is connected, nor anywhere in the wizard.
    val suppressIme = hasPhysicalKeyboard || (editing && FormFactor.isTv)

    LaunchedEffect(suppressIme) {
        SessionState.suppressSoftIme = suppressIme
        val act = ctx as? Activity ?: return@LaunchedEffect
        act.window.setSoftInputMode(
            if (suppressIme) {
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or FormFactor.adjustMode
            } else {
                WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED or FormFactor.adjustMode
            },
        )
        if (suppressIme) {
            hideSoftKeyboardNow(ctx, view)
        }
    }

    LaunchedEffect(Unit) {
        TvUiSoundEffects.preload(ctx)
    }

    LaunchedEffect(SessionState.connected) {
        TvUiSoundEffects.enabled = !SessionState.connected
    }

    LaunchedEffect(SessionState.pendingStatusMessage) {
        SessionState.pendingStatusMessage?.let { pending ->
            message = pending
            if (pending.contains("after 3 attempts", ignoreCase = true) ||
                pending.contains("failed 3 times", ignoreCase = true)
            ) {
                homeBannerTitle = "Sign-in did not succeed after 3 attempts"
                homeBannerSubtitle = pending
                homeBannerKey++
                homeBannerVisible = true
            }
            SessionState.pendingStatusMessage = null
        }
    }

    val wizardShowing = editing && !welcome && !SessionState.connected && !keyboardSettingsOpen && !aboutOpen
    // Home-originated gate stays open until onReady/onDismiss; the wizard overlay closes by itself
    // as soon as the devices are back (the wizard state underneath is never torn down).
    val gateVisible = gateOpen || (wizardShowing && !gearReady)

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = TvInk,
            surface = TvPanel,
            primary = TvBlue,
            onBackground = TvWhite,
            onSurface = TvWhite,
        ),
    ) {
        SuppressSoftImeScope(suppressIme = suppressIme) {
            Surface(Modifier.fillMaxSize(), color = TvInk) {
                // The remote screen may use the whole display; everything else stays clear of the
                // camera hole, the system bars and the on-screen keyboard.
                Box(
                    if (FormFactor.isTv || SessionState.connected) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier.fillMaxSize().safeDrawingPadding()
                    },
                ) {
                    Box(Modifier.fillMaxSize().background(TvInk))

                    if (welcome) {
                        WelcomeOnboardingScreen(
                            context = ctx,
                            refreshTick = refreshTick,
                            incompleteA11yAttempt = incompleteA11yAttempt,
                            onClearIncompleteAttempt = onClearIncompleteAttempt,
                            onFinish = {
                                preferences.edit().putBoolean("complete", true).apply()
                                welcome = false
                            },
                            onAddComputer = {
                                preferences.edit().putBoolean("complete", true).apply()
                                welcome = false
                                requireGear {
                                    active = null
                                    editing = true
                                }
                            },
                        )
                    } else if (SessionState.connected) {
                        if (!FormFactor.isTv) HandheldSessionWindow(refreshTick)
                        SessionView(
                            initialProfile = SessionState.current!!,
                            hasPhysicalKeyboard = hasPhysicalKeyboard,
                            allowTempTvKeyboard = false,
                            onToggleTempTvKeyboard = { hideSoftKeyboardNow(ctx, view) },
                            onProfileUpdated = { updated ->
                                scope.launch {
                                    store.save(updated)
                                    profiles = store.read()
                                    SessionState.current = updated
                                    active = updated
                                }
                            },
                        )
                    } else if (keyboardSettingsOpen) {
                        KeyboardSettingsScreen(
                            context = ctx,
                            refreshTick = refreshTick,
                            incompleteA11yAttempt = incompleteA11yAttempt,
                            onClearIncompleteAttempt = onClearIncompleteAttempt,
                            onReplayWelcome = {
                                keyboardSettingsOpen = false
                                welcome = true
                            },
                            onBack = { keyboardSettingsOpen = false },
                        )
                    } else if (aboutOpen) {
                        AboutScreen(
                            onBack = { aboutOpen = false },
                            onReplayWelcome = {
                                aboutOpen = false
                                welcome = true
                            },
                        )
                    } else if (editing) {
                        // Stays composed (state intact) while the keyboard/mouse gate overlays it.
                        Box(Modifier.fillMaxSize().focusProperties { canFocus = !gateVisible }) {
                            AddEditComputerWizard(
                                initial = active,
                                hasPhysicalKeyboard = hasPhysicalKeyboard,
                                allowTempTvKeyboard = false,
                                onToggleTempTvKeyboard = {},
                                onCancel = { editing = false },
                                onSave = { p ->
                                    scope.launch {
                                        store.save(p)
                                        profiles = store.read()
                                        editing = false
                                    }
                                },
                                inputBlocked = gateVisible,
                            )
                        }
                    } else if (handheldSettingsOpen) {
                        HandheldSettings(
                            onBack = { handheldSettingsOpen = false },
                            onKeyboard = { keyboardSettingsOpen = true },
                        )
                    } else if (!FormFactor.isTv) {
                        HandheldHome(
                            profiles = profiles,
                            message = message,
                            onAdd = {
                                active = null
                                editing = true
                            },
                            onConnect = { p ->
                                HandheldSession.touchMode = HandheldPrefs(ctx).touchMode
                                (ctx as? Activity)?.let {
                                    HandheldSession.desktop = DesktopMode.isActive(it, HandheldPrefs(it).screenMode)
                                }
                                startConnection(p)
                            },
                            onEdit = { p ->
                                active = p
                                editing = true
                            },
                            onDelete = { p ->
                                scope.launch {
                                    store.delete(p.id)
                                    profiles = store.read()
                                }
                            },
                            onSettings = { handheldSettingsOpen = true },
                            onAbout = { aboutOpen = true },
                        )
                    } else {
                        Box(Modifier.fillMaxSize().focusProperties { canFocus = !gateVisible && streamingPrompt == null }) {
                        HomeScreen(
                            profiles = profiles,
                            refreshTick = refreshTick,
                            onAdd = {
                                requireGear {
                                    active = null
                                    editing = true
                                }
                            },
                            onConnect = { p ->
                                requireGear {
                                    if (disclaimerPrefs.getBoolean("streaming_${p.id}", false)) {
                                        startConnection(p)
                                    } else {
                                        streamingPrompt = p
                                    }
                                }
                            },
                            onEdit = { p ->
                                requireGear {
                                    active = p
                                    editing = true
                                }
                            },
                            onDelete = { p ->
                                scope.launch {
                                    store.delete(p.id)
                                    profiles = store.read()
                                }
                            },
                            onOpenKeyboardSettings = { keyboardSettingsOpen = true },
                            onReplayWelcome = { welcome = true },
                            onOpenAbout = { aboutOpen = true },
                            message = message,
                            onNeedSetup = { requireGear { } },
                        )
                        }
                    }

                    if (gateVisible) {
                        GearGateDialog(
                            keyboardConnected = hasPhysicalKeyboard,
                            mouseConnected = hasMouse,
                            specialKeysActive = specialKeysActive,
                            onEnableSpecialKeys = { showSpecialKeysDisclosure = true },
                            onDismiss = {
                                // "Not now" / Back: drop the pending action; leave the wizard if it is open.
                                gateOpen = false
                                gatePending = null
                                editing = false
                            },
                            onReady = {
                                val pending = gatePending
                                gateOpen = false
                                gatePending = null
                                pending?.invoke()
                            },
                            onRecheck = onRecheckDevices,
                        )
                    }
                    if (showSpecialKeysDisclosure) {
                        SpecialKeysDisclosureDialog(onDismiss = { showSpecialKeysDisclosure = false })
                    }
                    streamingPrompt?.takeIf { !gateVisible }?.let { pending ->
                        DsStreamingDisclaimerDialog(
                            onConnect = {
                                disclaimerPrefs.edit().putBoolean("streaming_${pending.id}", true).apply()
                                streamingPrompt = null
                                startConnection(pending)
                            },
                            onCancel = { streamingPrompt = null },
                        )
                    }

                    FloatingTopNotificationBanner(
                        visible = homeBannerVisible && !SessionState.connected,
                        title = homeBannerTitle,
                        subtitle = homeBannerSubtitle,
                        isError = true,
                        bannerKey = homeBannerKey,
                        onDismiss = { homeBannerVisible = false },
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp),
                    )
                }
            }
        }
    }
}

private val HmTileTints = listOf(UxCyan, UxVolt, Color(0xFFB79CFF))
private val HmTileLine = Color(0xFF2B2B3B)

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun HomeScreen(
    profiles: List<Profile>,
    refreshTick: Int,
    onAdd: () -> Unit,
    onConnect: (Profile) -> Unit,
    onEdit: (Profile) -> Unit,
    onDelete: (Profile) -> Unit,
    onOpenKeyboardSettings: () -> Unit,
    onReplayWelcome: () -> Unit,
    onOpenAbout: () -> Unit,
    message: String?,
    onNeedSetup: () -> Unit,
) {
    val context = LocalContext.current
    val spec = rememberTvUiSpec()
    val gearState = remember(refreshTick) { DeviceClassifier.hasReadyKeyboardAndMouse(context) }
    val specialKeysOn = remember(refreshTick) { KeyboardCaptureService.isSpecialKeysActive(context) }
    val hasKeyboard = gearState.first
    val hasMouse = gearState.second
    val gearReady = hasKeyboard && hasMouse && specialKeysOn
    val missing: String? = when {
        !hasKeyboard -> "Keyboard needed"
        !hasMouse -> "Mouse needed"
        !specialKeysOn -> "Special keys off"
        else -> null
    }

    // The last-session computer (same source as the old Resume card) is listed first.
    val lastId = SessionState.current?.id
    val computers = remember(profiles, lastId) {
        val last = profiles.firstOrNull { it.id == lastId }
        if (last == null) profiles else listOf(last) + profiles.filter { it.id != lastId }
    }
    val n = computers.size

    // One requester per tile; index n is the "Add computer" tile (or the big button when empty).
    val tileReqs = remember(n) { List(n + 1) { FocusRequester() } }
    val pillReq = remember { FocusRequester() }
    val editReq = remember { FocusRequester() }
    val removeReq = remember { FocusRequester() }
    val footReqs = remember { List(3) { FocusRequester() } }

    var lastTile by remember { mutableIntStateOf(0) }
    var tileFocus by remember { mutableIntStateOf(-1) }
    var editFocused by remember { mutableStateOf(false) }
    var removeFocused by remember { mutableStateOf(false) }
    var homeFocused by remember { mutableStateOf(false) }
    var confirmFor by remember { mutableStateOf<Profile?>(null) }

    val sel = lastTile.coerceIn(0, n)
    val selComputer = sel.coerceAtMost((n - 1).coerceAtLeast(0))
    val actionsOn = n > 0 && ((tileFocus in 0 until n) || editFocused || removeFocused)

    // Initial focus: the window may not have focus yet on first launch, so retry briefly and again
    // whenever the window gains focus or home loses focus (e.g. after a dialog closes).
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowFocused, homeFocused, n, confirmFor) {
        if (confirmFor != null) return@LaunchedEffect
        // Android can hand Home an invisible initial focus (homeFocused becomes true with no visible
        // item selected), so judge by whether a tile, Edit or Remove really has focus.
        repeat(8) {
            val visibleFocus = tileFocus >= 0 || editFocused || removeFocused
            if (!visibleFocus && confirmFor == null) {
                tileReqs[lastTile.coerceIn(0, n)].requestFocusAfterFrame()
            }
            delay(150)
        }
    }

    fun tryConnect(profile: Profile) {
        // The keyboard + mouse gate (GearGateDialog) is handled by the caller's onConnect.
        onConnect(profile)
    }

    Box(
        Modifier
            .fillMaxSize()
            .onFocusChanged { homeFocused = it.hasFocus }
            // Guarantee: when focus enters Home from nowhere (first key press after launch, or after
            // a dialog closes), it lands on the selected computer, never on the status pill.
            .focusProperties { enter = { tileReqs[lastTile.coerceIn(0, n)] } }
            .focusGroup(),
    ) {
        UxBackground(Modifier.fillMaxSize())

        Box(Modifier.fillMaxSize().focusProperties { canFocus = confirmFor == null }) {
            Column(Modifier.fillMaxSize().padding(vertical = 24.dp)) {
                // Top row: brand left, one status pill right
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 40.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(UxVolt),
                            contentAlignment = Alignment.Center,
                        ) {
                            UxGlyph(UxGlyphKind.Tv, TvInk, Modifier.size(22.dp))
                        }
                        Text("TVComp", color = TvWhite, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    HmStatusPill(
                        text = missing ?: "Ready",
                        ready = missing == null,
                        onClick = { if (missing != null) onNeedSetup() },
                        modifier = Modifier
                            .focusRequester(pillReq)
                            .focusProperties { down = tileReqs[sel] },
                    )
                }

                if (n == 0) {
                    // Empty state
                    Column(
                        Modifier.fillMaxWidth().weight(1f).padding(horizontal = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        HmMonitor(UxCyan, null, Modifier.width(150.dp).height(105.dp))
                        Spacer(Modifier.height(18.dp))
                        Text(
                            "Add your first computer",
                            color = TvWhite,
                            fontSize = 34.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "It takes four short steps. You will need a keyboard, a mouse and Special keys switched on.",
                            color = TvMuted,
                            fontSize = 18.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.widthIn(max = 520.dp),
                        )
                        if (message != null) {
                            Text(message, color = TvBlue, fontSize = 15.sp, modifier = Modifier.padding(top = 10.dp))
                        }
                        Spacer(Modifier.height(20.dp))
                        HmBigButton(
                            label = "Add computer",
                            onClick = onAdd,
                            modifier = Modifier
                                .focusRequester(tileReqs[0])
                                .focusProperties {
                                    up = pillReq
                                    down = footReqs[0]
                                },
                        )
                    }
                } else {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 40.dp).padding(top = 18.dp)) {
                        Text(
                            "Choose a computer",
                            color = TvWhite,
                            fontSize = spec.headingSp(40f),
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.5).sp,
                        )
                        Text(
                            if (missing != null) {
                                "Finish setup to connect: ${missing.lowercase()}."
                            } else {
                                "Press OK on a computer to connect."
                            },
                            color = TvMuted,
                            fontSize = 18.sp,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        if (message != null) {
                            Text(message, color = TvBlue, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
                        }
                    }

                    // Grid + action row grow together; the footer stays at the bottom.
                    Column(Modifier.fillMaxWidth().weight(1f)) {
                        val cells = n + 1
                        val rows = (cells + 2) / 3
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 26.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            for (r in 0 until rows) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                    for (c in 0 until 3) {
                                        val i = r * 3 + c
                                        Box(Modifier.weight(1f)) {
                                            if (i < cells) {
                                                val tileMod = Modifier
                                                    .fillMaxWidth()
                                                    .height(152.dp)
                                                    .focusRequester(tileReqs[i])
                                                    .focusProperties {
                                                        up = if (i >= 3) tileReqs[i - 3] else pillReq
                                                        down = when {
                                                            i + 3 <= n -> tileReqs[i + 3]
                                                            i < n -> editReq
                                                            else -> footReqs[0]
                                                        }
                                                        if (i % 3 != 0) left = tileReqs[i - 1]
                                                        if (i % 3 != 2 && i + 1 <= n) right = tileReqs[i + 1]
                                                    }
                                                val onFocus: (Boolean) -> Unit = { f ->
                                                    if (f) {
                                                        lastTile = i
                                                        tileFocus = i
                                                    } else if (tileFocus == i) {
                                                        tileFocus = -1
                                                    }
                                                }
                                                if (i < n) {
                                                    val p = computers[i]
                                                    HmComputerTile(
                                                        profile = p,
                                                        tint = HmTileTints[i % HmTileTints.size],
                                                        lastUsed = p.id == lastId,
                                                        locked = !gearReady,
                                                        modifier = tileMod,
                                                        onFocus = onFocus,
                                                        onClick = { tryConnect(p) },
                                                    )
                                                } else {
                                                    HmAddTile(modifier = tileMod, onFocus = onFocus, onClick = onAdd)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Quiet action row: only visible while a computer tile (or one of these) has focus.
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .padding(horizontal = 40.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            HmGhost(
                                label = "Edit",
                                enabled = actionsOn,
                                onClick = { onEdit(computers[selComputer]) },
                                modifier = Modifier
                                    .alpha(if (actionsOn) 1f else 0f)
                                    .focusRequester(editReq)
                                    .focusProperties {
                                        up = tileReqs[selComputer]
                                        right = removeReq
                                        down = footReqs[0]
                                    },
                                onFocus = { editFocused = it },
                            )
                            HmGhost(
                                label = "Remove",
                                enabled = actionsOn,
                                onClick = { confirmFor = computers[selComputer] },
                                modifier = Modifier
                                    .alpha(if (actionsOn) 1f else 0f)
                                    .focusRequester(removeReq)
                                    .focusProperties {
                                        up = tileReqs[selComputer]
                                        left = editReq
                                        down = footReqs[0]
                                    },
                                onFocus = { removeFocused = it },
                            )
                            Spacer(Modifier.weight(1f))
                            if (tileFocus in 0 until n) {
                                Text("Press OK to connect", color = UxVolt, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Footer links, reachable with DOWN from the action row / Add tile; UP returns.
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val links = listOf(
                        "Welcome guide" to onReplayWelcome,
                        "Keyboard & keys" to onOpenKeyboardSettings,
                        "About TVComp" to onOpenAbout,
                    )
                    links.forEachIndexed { idx, (label, cb) ->
                        HmGhost(
                            label = label,
                            onClick = cb,
                            modifier = Modifier
                                .focusRequester(footReqs[idx])
                                .focusProperties { up = tileReqs[sel] },
                        )
                    }
                }
            }
        }

        confirmFor?.let { target ->
            HmConfirmRemove(
                name = target.name,
                onCancel = { confirmFor = null },
                onRemove = {
                    confirmFor = null
                    tileFocus = -1
                    editFocused = false
                    removeFocused = false
                    onDelete(target)
                },
            )
        }
    }
}

@Composable
private fun HmStatusPill(
    text: String,
    ready: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .tvFocusGlow(focused, cornerRadius = 24.dp, popScale = 1.06f, glowSpread = 6.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(if (ready) TvPanel.copy(alpha = 0.85f) else UxCoral.copy(alpha = 0.12f), shape)
            .border(
                if (focused) 2.5.dp else 1.5.dp,
                when {
                    focused -> TvWhite
                    ready -> GlassBorderSubtle
                    else -> UxCoral.copy(alpha = 0.7f)
                },
                shape,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                TvUiSoundEffects.playSelectPop(context)
                onClick()
            }
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(12.dp).background(if (ready) UxMint else UxCoral, CircleShape))
        Text(
            text,
            color = if (ready) TvWhite else Color(0xFFFFD9D4),
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/** Shared tile frame: rounded 20dp, panel fill, 1.5dp border, white ring + volt glow + scale when focused. */
@Composable
private fun HmTile(
    modifier: Modifier,
    dashed: Boolean,
    onFocus: (Boolean) -> Unit,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier
            .tvFocusGlow(focused, cornerRadius = 20.dp, popScale = 1.04f, glowSpread = 8.dp)
            .onFocusChanged {
                focused = it.isFocused
                onFocus(it.isFocused)
            }
            .clip(shape)
            .background(TvPanel.copy(alpha = 0.92f), shape)
            .then(
                if (dashed && !focused) {
                    Modifier.drawBehind {
                        val w = 1.5.dp.toPx()
                        drawRoundRect(
                            color = Color(0xFF4A4A66),
                            topLeft = Offset(w / 2f, w / 2f),
                            size = Size(size.width - w, size.height - w),
                            cornerRadius = CornerRadius(20.dp.toPx()),
                            style = Stroke(
                                width = w,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(14.dp.toPx(), 9.dp.toPx())),
                            ),
                        )
                    }
                } else {
                    Modifier.border(
                        if (focused) 2.5.dp else 1.5.dp,
                        if (focused) TvWhite else HmTileLine,
                        shape,
                    )
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                TvUiSoundEffects.playSelectPop(context)
                onClick()
            },
        content = content,
    )
}

@Composable
private fun HmComputerTile(
    profile: Profile,
    tint: Color,
    lastUsed: Boolean,
    locked: Boolean,
    modifier: Modifier,
    onFocus: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    HmTile(modifier = modifier, dashed = false, onFocus = onFocus, onClick = onClick) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(20.dp)
                .alpha(if (locked) 0.7f else 1f),
        ) {
            HmMonitor(
                tint,
                profile.name.trim().firstOrNull()?.uppercase() ?: "?",
                Modifier.width(66.dp).height(46.dp),
            )
            Spacer(Modifier.weight(1f))
            Text(
                profile.name,
                color = TvWhite,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (profile.port == 3389) profile.host else "${profile.host}:${profile.port}",
                color = TvMuted,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (lastUsed || locked) {
            Row(
                Modifier.align(Alignment.TopEnd).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (lastUsed) {
                    Text(
                        "Last used",
                        color = UxVolt,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier
                            .background(UxVolt.copy(alpha = 0.12f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
                if (locked) {
                    UxGlyph(UxGlyphKind.Lock, UxCoral, Modifier.size(22.dp))
                }
            }
        }
    }
}

@Composable
private fun HmAddTile(
    modifier: Modifier,
    onFocus: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    HmTile(modifier = modifier, dashed = true, onFocus = onFocus, onClick = onClick) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("+", color = TvWhite, fontSize = 40.sp, fontWeight = FontWeight.Medium)
            Text("Add computer", color = TvMuted, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Small drawn monitor glyph tinted per computer, with the computer's first letter inside the screen. */
@Composable
private fun HmMonitor(tint: Color, letter: String?, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        Canvas(Modifier.fillMaxSize()) {
            val s = size.width / 66f
            val sw = 3f * s
            drawRoundRect(
                TvInk,
                topLeft = Offset(2f * s, 2f * s),
                size = Size(62f * s, 34f * s),
                cornerRadius = CornerRadius(5f * s),
            )
            drawRoundRect(
                tint,
                topLeft = Offset(2f * s, 2f * s),
                size = Size(62f * s, 34f * s),
                cornerRadius = CornerRadius(5f * s),
                style = Stroke(width = sw),
            )
            drawLine(tint, Offset(22f * s, 43f * s), Offset(44f * s, 43f * s), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(tint, Offset(33f * s, 36f * s), Offset(33f * s, 43f * s), strokeWidth = sw, cap = StrokeCap.Round)
        }
        if (letter != null) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(38f / 46f), contentAlignment = Alignment.Center) {
                Text(letter, color = tint, fontSize = 20.sp, fontWeight = FontWeight.Black, maxLines = 1)
            }
        }
    }
}

/**
 * One-time "Good to know" card shown the first time the user connects to a computer.
 * Drawn as an in-composition overlay (like GearGateDialog). Back cancels.
 */
@Composable
private fun DsStreamingDisclaimerDialog(onConnect: () -> Unit, onCancel: () -> Unit) {
    val connectFocus = remember { FocusRequester() }
    BackHandler(onBack = onCancel)
    LaunchedEffect(Unit) { connectFocus.requestFocusAfterFrame() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .pointerInput(Unit) { detectTapGestures { } }
            .focusGroup(),
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(24.dp)
        Column(
            Modifier
                .fillMaxWidth(0.55f)
                .widthIn(max = 720.dp)
                .padding(vertical = 16.dp)
                .background(TvPanel, shape)
                .border(1.dp, GlassBorderSubtle, shape)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Good to know before you connect",
                color = TvWhite,
                fontSize = 26.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            DsDisclaimerLine(UxGlyphKind.Check, UxMint, "Great for typing, studying, coding and everyday apps.")
            DsDisclaimerLine(UxGlyphKind.Warn, UxCoral, "Not made for video, streaming or games. Expect lag and stutter.")
            DsDisclaimerLine(UxGlyphKind.Tv, UxVolt, "To watch videos, use the TV's own apps.")
            Spacer(Modifier.height(2.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HmGhost(label = "Cancel", onClick = onCancel)
                Spacer(Modifier.width(12.dp))
                TvButton(
                    label = "Connect",
                    onClick = onConnect,
                    modifier = Modifier.focusRequester(connectFocus),
                    primary = true,
                )
            }
        }
    }
}

@Composable
private fun DsDisclaimerLine(kind: UxGlyphKind, tint: Color, text: String) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .background(TvElevated, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UxGlyph(kind = kind, color = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Text(text, color = TvWhite, fontSize = 16.sp, lineHeight = 22.sp)
    }
}

/** Quiet ghost button (16sp): white fill with dark text while focused. */
@Composable
private fun HmGhost(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onFocus: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .tvFocusGlow(focused, cornerRadius = 12.dp, popScale = 1.05f, glowSpread = 5.dp)
            .onFocusChanged {
                focused = it.isFocused
                onFocus(it.isFocused)
            }
            .clip(shape)
            .background(if (focused) TvWhite else Color.Transparent, shape)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                TvUiSoundEffects.playSelectPop(context)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (focused) TvInk else TvMuted,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** One big volt button for the empty state. */
@Composable
private fun HmBigButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .tvFocusGlow(focused, cornerRadius = 18.dp, popScale = 1.06f, glowSpread = 8.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(if (focused) Color(0xFFE8FF7A) else UxVolt, shape)
            .border(if (focused) 2.5.dp else 1.5.dp, if (focused) TvWhite else UxVolt, shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                TvUiSoundEffects.playSelectPop(context)
                onClick()
            }
            .padding(horizontal = 40.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = TvInk, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

/**
 * Small confirm overlay (not a platform Dialog, so composition state underneath stays alive).
 * Cancel has initial focus; Back also cancels.
 */
@Composable
internal fun HmConfirmRemove(
    name: String,
    onCancel: () -> Unit,
    onRemove: () -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }
    BackHandler(onBack = onCancel)
    LaunchedEffect(Unit) {
        for (attempt in 0 until 6) {
            if (cancelFocus.requestFocusAfterFrame()) break
            delay(80)
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .pointerInput(Unit) { detectTapGestures { } }
            .focusGroup(),
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(24.dp)
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(if (FormFactor.isTv) 0.5f else 0.92f)
                .background(TvPanel, shape)
                .border(1.dp, GlassBorderSubtle, shape)
                .padding(horizontal = 28.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Remove $name?",
                color = TvWhite,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "It will be taken off this list. You can add it again any time.",
                color = TvMuted,
                fontSize = 16.sp,
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            ) {
                TvButton("Cancel", onCancel, modifier = Modifier.focusRequester(cancelFocus))
                TvButton("Remove", onRemove, primary = true)
            }
        }
    }
}

@Composable
private fun AboutScreen(
    onBack: () -> Unit,
    onReplayWelcome: () -> Unit,
) {
    val spec = rememberTvUiSpec()
    BackHandler(onBack = onBack)
    val backFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { backFocus.requestFocusAfterFrame() }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = spec.screenH, vertical = spec.screenV),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier.size(38.dp).background(TvBlue, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("T", color = TvInk, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    }
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("TVComp", color = TvWhite, fontSize = spec.headingSp(26f), fontWeight = FontWeight.Bold)
                            StatusPill("v${BuildConfig.VERSION_NAME} · ${if (FormFactor.isTv) "Android TV" else "Android"}", TvPanel, TvMuted)
                        }
                        Text(
                            if (FormFactor.isTv) "Direct remote desktop access on your television" else "Your computer, on your ${FormFactor.word}",
                            color = TvMuted,
                            fontSize = 14.sp,
                        )
                    }
                }
                if (FormFactor.isTv) {
                    TvButton("Replay Guide", onReplayWelcome, compact = spec.compact)
                    Spacer(Modifier.width(10.dp))
                }
                TvButton("Back", onBack, modifier = Modifier.focusRequester(backFocus), primary = true, compact = spec.compact)
            }

            Spacer(Modifier.height(if (spec.compactHeight) 14.dp else 20.dp))

            val aboutFrame = Modifier
                .background(GlassSurface, RoundedCornerShape(18.dp))
                .border(1.dp, GlassBorderSubtle, RoundedCornerShape(18.dp))
            val aboutPadding = Modifier.padding(if (spec.compact) 16.dp else 22.dp)
            TwoPane(
                modifier = Modifier.weight(1f),
                gap = if (spec.compactWidth) 14.dp else 20.dp,
                firstWeight = 1f,
                secondWeight = 1f,
                spacing = 10.dp,
                firstFrame = aboutFrame,
                secondFrame = aboutFrame,
                firstPadding = aboutPadding,
                secondPadding = aboutPadding,
                first = {
                    Text("MISSION", color = TvBlue, fontSize = 11.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold)
                    Text("Helping students access a computer", color = TvWhite, fontSize = spec.headingSp(20f), fontWeight = FontWeight.SemiBold)
                    Text(
                        "TVComp is built to help students in India and elsewhere use a real computer for learning, coding, experimentation, and projects—especially when buying a dedicated desktop or laptop is difficult.",
                        color = TvMuted,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                    Text(
                        if (FormFactor.isTv) {
                            "Connect a USB or Bluetooth keyboard and mouse to your Android TV, and work comfortably on a large screen."
                        } else {
                            "Use touch anywhere, or a keyboard, mouse and monitor in your device's desktop mode."
                        },
                        color = TvMuted,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                },
                second = {
                    Text("HOW IT WORKS & PRIVACY", color = TvBlue, fontSize = 11.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold)
                    Text("Local, direct, and honest", color = TvWhite, fontSize = spec.headingSp(20f), fontWeight = FontWeight.SemiBold)
                    Text(
                        "• Connects directly to a computer you already have access to over your network. TVComp does not provide a hosted server or cloud desktop.",
                        color = TvMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    Text(
                        "• Saved sign-in passwords are encrypted on this ${FormFactor.word} with Android Keystore AES-GCM. They are only used to sign in to the computer you chose.",
                        color = TvMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    Text(
                        "• Optional Accessibility key capture only runs while a session is on screen and never logs what you type.",
                        color = TvMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                },
            )
        }

        // Product footer
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (FormFactor.isTv) "TVComp for Android TV" else "TVComp Mobile",
                color = TvMuted.copy(alpha = 0.7f),
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun SessionView(
    initialProfile: Profile,
    hasPhysicalKeyboard: Boolean,
    allowTempTvKeyboard: Boolean,
    onToggleTempTvKeyboard: () -> Unit,
    onProfileUpdated: (Profile) -> Unit,
) {
    var profile by remember(initialProfile.id) { mutableStateOf(initialProfile) }
    var attemptKey by remember(initialProfile.id) { mutableIntStateOf(0) }
    var failedAuthAttempts by remember(initialProfile.id) { mutableIntStateOf(0) }
    var pendingOneTimePassword by remember(initialProfile.id) { mutableStateOf<CharArray?>(null) }
    var showAuthPrompt by remember(initialProfile.id) { mutableStateOf(false) }
    var authErrorHint by remember(initialProfile.id) { mutableStateOf<String?>(null) }
    var nonAuthError by remember(initialProfile.id) { mutableStateOf<String?>(null) }
    var status by remember(initialProfile.id) { mutableStateOf("Connecting…") }

    var certPrompt by remember { mutableStateOf<Pair<CertificatePromptData, (Int) -> Unit>?>(null) }
    var shortcutMenuOpen by remember { mutableStateOf(false) }

    var bannerVisible by remember { mutableStateOf(false) }
    var bannerTitle by remember { mutableStateOf("") }
    var bannerSubtitle by remember { mutableStateOf("") }
    var bannerKey by remember { mutableIntStateOf(0) }

    val context = LocalContext.current
    val diag by InputDiagnostics.global.state.collectAsState()
    val overlayShowing = showAuthPrompt || nonAuthError != null || certPrompt != null || shortcutMenuOpen

    BackHandler {
        when {
            shortcutMenuOpen -> shortcutMenuOpen = false
            certPrompt != null -> {
                certPrompt?.second?.invoke(0)
                certPrompt = null
            }
            !FormFactor.isTv && !overlayShowing && status.isBlank() -> shortcutMenuOpen = true
            else -> SessionState.disconnectToHome("Disconnected. Your computer session remains active.")
        }
    }

    LaunchedEffect(overlayShowing) {
        SessionInputRouter.global.setSessionUiActive(!overlayShowing)
    }

    DisposableEffect(initialProfile.id) {
        onDispose {
            pendingOneTimePassword?.fill('\u0000')
            pendingOneTimePassword = null
            certPrompt?.second?.invoke(0)
            certPrompt = null
            SessionInputRouter.global.setSessionUiActive(false)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        key(profile.id, attemptKey) {
            val view = remember(profile.id, attemptKey) {
                val pwd = pendingOneTimePassword
                pendingOneTimePassword = null
                RdpSessionView(
                    context = context,
                    profile = profile,
                    overridePassword = pwd,
                    onCredentialsNeeded = { hint ->
                        status = ""
                        authErrorHint = hint
                        nonAuthError = null
                        showAuthPrompt = true
                    },
                    onConnectionFailed = { isAuthError, detail ->
                        status = ""
                        certPrompt = null
                        shortcutMenuOpen = false
                        if (isAuthError) {
                            val nextFailures = failedAuthAttempts + 1
                            if (nextFailures >= 3) {
                                SessionState.disconnectToHome(
                                    "Sign-in did not succeed after 3 attempts (${detail.ifBlank { "check username or password" }}). Returned to Home.",
                                    clearLastSession = true,
                                )
                            } else {
                                failedAuthAttempts = nextFailures
                                authErrorHint = detail.ifBlank { "The username or password was not accepted." }
                                bannerTitle = "Sign-in failed (Attempt $nextFailures of 3)"
                                bannerSubtitle = "Update your username or password below and try again."
                                bannerKey++
                                bannerVisible = true
                                nonAuthError = null
                                showAuthPrompt = true
                            }
                        } else {
                            bannerTitle = "Could not reach ${profile.name}"
                            bannerSubtitle = detail.ifBlank { "Check that the computer is awake and on the same network." }
                            bannerKey++
                            bannerVisible = true
                            showAuthPrompt = false
                            nonAuthError = detail.ifBlank { "Connection failed." }
                        }
                    },
                    onSessionEndedCleanly = { reason ->
                        certPrompt = null
                        shortcutMenuOpen = false
                        showAuthPrompt = false
                        nonAuthError = null
                        SessionState.disconnectToHome(reason, clearLastSession = true)
                    },
                    onCertificatePrompt = { data, resolve ->
                        certPrompt = data to { choice ->
                            certPrompt = null
                            resolve(choice)
                        }
                    },
                    onShortcutMenuRequested = {
                        shortcutMenuOpen = true
                    },
                    report = { status = it },
                ).also {
                    pwd?.fill('\u0000')
                }
            }
            DisposableEffect(view) {
                onDispose {
                    view.close()
                }
            }
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
        }

        if (status.isNotBlank() && !overlayShowing) {
            Text(
                status,
                color = TvWhite,
                fontSize = 16.sp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(GlassSurfaceElevated, RoundedCornerShape(14.dp))
                    .border(1.dp, GlassBorderSubtle, RoundedCornerShape(14.dp))
                    .padding(horizontal = 26.dp, vertical = 18.dp),
            )
        }

        if (!FormFactor.isTv && !overlayShowing) {
            HandheldSessionControls(onMenu = { RdpSessionView.active?.openShortcutMenu() })
        }

        val activeCert = certPrompt
        if (activeCert != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xC2050B14)),
                contentAlignment = Alignment.Center,
            ) {
                CertificatePromptCard(
                    data = activeCert.first,
                    onCancel = { activeCert.second(0) },
                    onTrustOnce = { activeCert.second(1) },
                    onAlwaysTrust = { activeCert.second(2) },
                )
            }
        } else if (showAuthPrompt) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xC2050B14)),
                contentAlignment = Alignment.Center,
            ) {
                ConnectionAuthPromptCard(
                    profileName = profile.name,
                    hostDisplay = "${profile.host}:${profile.port}",
                    initialUsername = profile.username,
                    initialSaveEnabled = profile.saved,
                    failedAttempts = failedAuthAttempts,
                    maxAttempts = 3,
                    hasPhysicalKeyboard = hasPhysicalKeyboard,
                    allowTempTvKeyboard = allowTempTvKeyboard,
                    onToggleTempTvKeyboard = onToggleTempTvKeyboard,
                    errorHint = authErrorHint,
                    onRetryConnect = { newUser, newPass, saveEncrypted ->
                        // A broken TV keystore must not crash or block sign-in: use the password once.
                        val stored = saveEncrypted && CredentialVault.tryPut(id = profile.id, secret = newPass)
                        val updated = profile.copy(username = newUser, saved = stored)
                        pendingOneTimePassword?.fill('\u0000')
                        if (stored) {
                            pendingOneTimePassword = null
                        } else {
                            CredentialVault.remove(updated.id)
                            pendingOneTimePassword = newPass.toCharArray()
                            if (saveEncrypted) {
                                Toast.makeText(context, "This ${FormFactor.word} could not save the password. It is used once.", Toast.LENGTH_LONG).show()
                            }
                        }
                        profile = updated
                        onProfileUpdated(updated)
                        showAuthPrompt = false
                        nonAuthError = null
                        status = "Reconnecting to ${updated.name}…"
                        attemptKey++
                    },
                    onBackHome = {
                        SessionState.disconnectToHome("Sign-in cancelled.", clearLastSession = true)
                    },
                )
            }
        } else if (nonAuthError != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xC2050B14)),
                contentAlignment = Alignment.Center,
            ) {
                val errSpec = rememberTvUiSpec()
                Column(
                    Modifier
                        .fillMaxWidth(0.92f)
                        .widthIn(max = 580.dp)
                        .heightIn(max = (errSpec.screenHeightDp - 24).dp)
                        .verticalScroll(rememberScrollState())
                        .background(GlassSurfaceElevated, RoundedCornerShape(20.dp))
                        .border(1.5.dp, GlassBorderSubtle, RoundedCornerShape(20.dp))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text("Connection interrupted", color = TvWhite, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(
                        nonAuthError.orEmpty() + "\nCheck that your computer is awake, Remote Desktop is turned on, and it is on the same network.",
                        color = TvMuted,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TvButton("Back to Home", {
                            SessionState.disconnectToHome("Disconnected from ${profile.name}.")
                        })
                        Spacer(Modifier.width(12.dp))
                        TvButton("Retry Connection", {
                            nonAuthError = null
                            status = "Connecting to ${profile.name}…"
                            attemptKey++
                        }, primary = true)
                    }
                }
            }
        } else if (shortcutMenuOpen) {
            SessionShortcutMenuOverlay(
                hudEnabled = diag.hudEnabled,
                onClose = { shortcutMenuOpen = false },
                onAction = { action ->
                    val activeView = RdpSessionView.active
                    shortcutMenuOpen = false
                    when (action) {
                        SessionShortcutAction.START_MENU -> activeView?.sendStartMenuShortcut()
                        SessionShortcutAction.WIN_RUN -> activeView?.sendWinRunShortcut()
                        SessionShortcutAction.ALT_TAB -> activeView?.sendAltTabShortcut()
                        SessionShortcutAction.TASK_MANAGER -> activeView?.sendTaskManagerShortcut()
                        SessionShortcutAction.CTRL_ALT_DEL -> activeView?.sendCtrlAltDeleteShortcut()
                        SessionShortcutAction.TEST_TYPING -> activeView?.sendTestTypingShortcut()
                        SessionShortcutAction.TOGGLE_HUD -> InputDiagnostics.global.setHudEnabled(!diag.hudEnabled)
                        SessionShortcutAction.FORGET_CERTS -> {
                            activeView?.forgetTrustedCertificates()
                            Toast.makeText(context, "Saved certificates cleared", Toast.LENGTH_SHORT).show()
                        }
                        SessionShortcutAction.DISCONNECT_HOME -> {
                            SessionState.disconnectToHome("Disconnected. Your computer session remains active.")
                        }
                    }
                },
            )
        }

        FloatingTopNotificationBanner(
            visible = bannerVisible,
            title = bannerTitle,
            subtitle = bannerSubtitle,
            isError = true,
            bannerKey = bannerKey,
            onDismiss = { bannerVisible = false },
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp),
        )

        if (diag.hudEnabled) {
            InputHudOverlay(diag, Modifier.align(Alignment.TopEnd).padding(16.dp))
        }
    }
}

private enum class SessionShortcutAction {
    START_MENU,
    WIN_RUN,
    ALT_TAB,
    TASK_MANAGER,
    CTRL_ALT_DEL,
    TEST_TYPING,
    TOGGLE_HUD,
    FORGET_CERTS,
    DISCONNECT_HOME,
}

@Composable
private fun SessionShortcutMenuOverlay(
    hudEnabled: Boolean,
    onClose: () -> Unit,
    onAction: (SessionShortcutAction) -> Unit,
) {
    val spec = rememberTvUiSpec()
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstFocus.requestFocusAfterFrame() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xB8050B14)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 520.dp)
                .heightIn(max = (spec.screenHeightDp - 24).dp)
                .background(Color(0xF20D1B2A), RoundedCornerShape(20.dp))
                .border(1.5.dp, GlassBorderSubtle, RoundedCornerShape(20.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                    Text("Session shortcuts", color = TvWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("Press Back or Resume to return to your computer", color = TvMuted, fontSize = 12.sp)
                }
                TvButton("Resume", onClose, modifier = Modifier.focusRequester(firstFocus), primary = true, compact = true)
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ShortcutRowButton("Open Start / Launcher", "Meta key", onClick = { onAction(SessionShortcutAction.START_MENU) })
                ShortcutRowButton("Switch apps", "Alt + Tab", onClick = { onAction(SessionShortcutAction.ALT_TAB) })
                ShortcutRowButton("Run command", "Meta + R", onClick = { onAction(SessionShortcutAction.WIN_RUN) })
                ShortcutRowButton("Task Manager", "Ctrl + Shift + Esc", onClick = { onAction(SessionShortcutAction.TASK_MANAGER) })
                ShortcutRowButton("Ctrl + Alt + Delete", "Security screen", onClick = { onAction(SessionShortcutAction.CTRL_ALT_DEL) })
                ShortcutRowButton("Test typing", "Sends A + Enter", onClick = { onAction(SessionShortcutAction.TEST_TYPING) })
                ShortcutRowButton(
                    "Key checker box",
                    if (hudEnabled) "Currently ON" else "Currently OFF",
                    onClick = { onAction(SessionShortcutAction.TOGGLE_HUD) },
                )
                ShortcutRowButton("Forget saved certificates", "Require trust check again", onClick = { onAction(SessionShortcutAction.FORGET_CERTS) })
                ShortcutRowButton("Disconnect to Home", "Leave computer running", onClick = { onAction(SessionShortcutAction.DISCONNECT_HOME) })
            }
        }
    }
}

@Composable
private fun ShortcutRowButton(
    title: String,
    hint: String,
    onClick: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TvButton(
            label = "$title  ·  $hint",
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            compact = true,
        )
    }
}

@Composable
private fun InputHudOverlay(diag: InputDiagnostics.Snapshot, modifier: Modifier = Modifier) {
    val capSummary = when {
        diag.circuitBroken -> "CIRCUIT_OPEN (fallback)"
        !diag.serviceEnabledPref -> "OFF (App direct)"
        !diag.serviceBound -> "ENABLED_NOT_BOUND"
        else -> "${diag.captureMode.name} · ${if (diag.eligible) "READY" else "GATED"}"
    }
    Column(
        modifier
            .background(TvInk.copy(alpha = 0.86f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            "KEY CHECKER · gen=${diag.activeGeneration} · $capSummary",
            color = TvBlue,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
        )
        Text(
            "a11y rx=${diag.a11yRx} cons=${diag.a11yConsumed} obs=${diag.a11yObserved} rpt=${diag.a11yRepeats} | act=${diag.actRx}",
            color = TvWhite,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
        )
        Text(
            "fwd=${diag.routerFwd} jni=${diag.jniOk} drop=${diag.jniDrop} | ${diag.lastSource} ${diag.lastAction} ${diag.lastRole} ${diag.lastCategory} ${diag.lastVkHex} (${diag.lastDecision})",
            color = TvMuted,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}
