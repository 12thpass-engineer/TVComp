package com.example.tvremote

import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.text.InputType
import android.util.AttributeSet
import android.util.Base64
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.Toast
import com.freerdp.freerdpcore.services.LibFreeRDP
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

internal enum class RdpDisconnectOutcome {
    CLEAN_LOGOFF,
    AUTH_FAILURE,
    CONNECTION_ERROR,
}

internal object RdpDisconnectClassifier {
    private val LOGOFF_TOKENS = listOf(
        "LOGOFF",
        "LOGOFF_BY_USER",
        "0X0001000C",
        "RPC_INITIATED_LOGOFF",
        "0X00010002",
        "RPC_INITIATED_DISCONNECT_BY_USER",
        "0X0001000B",
        "RPC_INITIATED_DISCONNECT",
        "0X00010001",
    )

    private val NON_AUTH_NETWORK_TOKENS = listOf(
        "DNS_",
        "CONNECT_FAILED",
        "TLS_CONNECT_FAILED",
        "CONNECT_CANCELLED",
        "UNABLE_TO_CONNECT",
        "TIMEOUT",
        "RESET_BY_PEER",
        "DISCONNECTED_BY_OTHER_CONNECTION",
        "0X00010005",
    )

    private val AUTH_TOKENS = listOf(
        "AUTH",
        "LOGON",
        "PASSWORD",
        "CREDENTIAL",
        "CREDSSP",
        "ACCESS_DENIED",
        "0X00000009",
        "0X00000014",
        "0X00000015",
    )

    fun classifyStateEvent(
        state: String,
        errorString: String,
        didAuthenticate: Boolean,
        everConnected: Boolean,
    ): RdpDisconnectOutcome {
        if (state == "Disconnected") {
            return RdpDisconnectOutcome.CLEAN_LOGOFF
        }
        val upper = errorString.uppercase(Locale.ROOT)
        if (LOGOFF_TOKENS.any { upper.contains(it) }) {
            return RdpDisconnectOutcome.CLEAN_LOGOFF
        }
        if (everConnected) {
            if (upper.isBlank() ||
                upper.contains("ERRINFO_NONE") ||
                upper.contains("ERRINFO_SUCCESS") ||
                upper.contains("ERRCONNECT_CONNECT_CANCELLED") ||
                upper.contains("NO_ERROR")
            ) {
                return RdpDisconnectOutcome.CLEAN_LOGOFF
            }
            return RdpDisconnectOutcome.CONNECTION_ERROR
        }
        if (NON_AUTH_NETWORK_TOKENS.any { upper.contains(it) }) {
            return RdpDisconnectOutcome.CONNECTION_ERROR
        }
        val isAuth = didAuthenticate || AUTH_TOKENS.any { upper.contains(it) }
        return if (isAuth) RdpDisconnectOutcome.AUTH_FAILURE else RdpDisconnectOutcome.CONNECTION_ERROR
    }
}

internal object RdpConnectionArgs {
    fun build(
        host: String,
        port: Int,
        username: String,
        width: Int,
        height: Int,
        redirectAudioToTv: Boolean = true,
        microphone: Boolean = false,
        scalePercent: Int = 100,
        liveResize: Boolean = false,
    ): Array<String> {
        val hostArg = if (host.contains(':')) "[$host]" else host
        val args = mutableListOf(
            "tvremote",
            "/v:$hostArg:$port",
            "/u:${username.filterNot { it.isISOControl() }}",
            "/size:${width}x${height}",
            "/bpp:32",
            "/gfx",
            "/network:auto",
            // Legacy RDP security has no server identity check. Leaving it on lets someone on the
            // network force it and skip the certificate prompt. NLA and TLS stay available.
            "/sec:rdp:off",
            // Clipboard sharing is not a TVComp feature, so do not parse clipboard data from the server.
            "-clipboard",
        )
        if (redirectAudioToTv) {
            // Redirect remote desktop audio to Android's default output (AAudio primary, OpenSL ES fallback).
            args += "/audio-mode:0"
            args += "/sound"
        }
        if (microphone) args += "/microphone"
        if (scalePercent != 100) args += "/scale-desktop:$scalePercent"
        if (liveResize) args += "/dynamic-resolution"
        args += "/log-level:ERROR"
        return args.toTypedArray()
    }
}

/** Adds a next step to engine messages that are true but not useful on their own. */
internal object RdpErrorText {
    fun explain(detail: String): String =
        if (detail.contains("negotiating security", ignoreCase = true)) {
            "$detail\nThis computer may only offer old, unprotected Remote Desktop security. " +
                "Turn on Network Level Authentication in its Remote Desktop settings."
        } else {
            detail
        }
}

/** Decisions about a computer's saved certificate fingerprint. */
internal object ServerTrust {
    fun isTrusted(saved: String?, presented: String): Boolean =
        presented.isNotBlank() && saved == presented

    /**
     * TVComp keeps its own trust list and never writes FreeRDP's, so FreeRDP alone cannot notice a
     * changed certificate. A saved fingerprint that differs from the presented one is a change.
     */
    fun isChanged(saved: String?, presented: String, engineSaysChanged: Boolean): Boolean =
        engineSaysChanged || (saved != null && saved != presented)
}

/** Part of the screen the computer asked to redraw, limited to what the bitmap really holds. */
internal data class ScreenRegion(val x: Int, val y: Int, val width: Int, val height: Int) {
    companion object {
        /** Null when nothing is left. The native copy does not check bounds, so this must. */
        fun clip(x: Int, y: Int, width: Int, height: Int, maxWidth: Int, maxHeight: Int): ScreenRegion? {
            if (width <= 0 || height <= 0) return null
            val left = x.coerceAtLeast(0)
            val top = y.coerceAtLeast(0)
            val right = minOf(x.toLong() + width, maxWidth.toLong()).toInt()
            val bottom = minOf(y.toLong() + height, maxHeight.toLong()).toInt()
            if (right <= left || bottom <= top) return null
            return ScreenRegion(left, top, right - left, bottom - top)
        }
    }
}

/** One native connection per view. Native callbacks may run on the RDP thread. */
class RdpSessionView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs), LibFreeRDP.Listener, SessionInputSink {

    private var profile: Profile? = null
    private var report: (String) -> Unit = {}
    private var overridePassword: CharArray? = null
    private var onCredentialsNeeded: ((String) -> Unit)? = null
    private var onConnectionFailed: ((isAuthError: Boolean, detail: String) -> Unit)? = null
    private var onSessionEndedCleanly: ((String) -> Unit)? = null
    private var onCertificatePrompt: ((CertificatePromptData, (Int) -> Unit) -> Unit)? = null
    private var onShortcutMenuRequested: (() -> Unit)? = null

    override val generation: Long = nextGeneration.incrementAndGet()

    @Volatile private var instance = 0L
    @Volatile private var activeInstanceId = 0L
    @Volatile private var closed = false
    @Volatile private var ready = false
    @Volatile private var everConnected = false
    @Volatile private var terminalNotified = false
    @Volatile private var authenticateCalled = false
    @Volatile private var missingCredentialsPrompt = false
    private var started = false

    private var bitmap: Bitmap? = null
    private val bitmapLock = Any()
    private val nativeInputLock = Any()
    private val worker = Executors.newSingleThreadExecutor()

    private var remoteWidth = 1920
    private var remoteHeight = 1080
    private var pointerX = 960
    private var pointerY = 540
    private var remotePointer = false
    private val held = mutableSetOf<Int>()
    private var authAttempts = 0

    private val trust = context.getSharedPreferences("server_trust_v1", Context.MODE_PRIVATE)
    private fun trustKey(host: String, port: Long) = Base64.encodeToString(
        (host.lowercase(Locale.ROOT) + ":" + port).toByteArray(Charsets.UTF_8),
        Base64.NO_WRAP,
    )

    companion object {
        private val nextGeneration = AtomicLong(0L)
        var active: RdpSessionView? = null
    }

    private var pendingDialog: AlertDialog? = null
    private var pendingCertCancel: (() -> Unit)? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { }
    private val destination = RectF()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pointerPath = Path()
    private val pointerFillPaint = Paint().apply {
        color = Color.WHITE
        isAntiAlias = true
    }
    private val pointerStrokePaint = Paint().apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 1f * context.resources.displayMetrics.density
        isAntiAlias = true
    }

    constructor(
        context: Context,
        profile: Profile,
        overridePassword: CharArray? = null,
        onCredentialsNeeded: ((String) -> Unit)? = null,
        onConnectionFailed: ((isAuthError: Boolean, detail: String) -> Unit)? = null,
        onSessionEndedCleanly: ((String) -> Unit)? = null,
        onCertificatePrompt: ((CertificatePromptData, (Int) -> Unit) -> Unit)? = null,
        onShortcutMenuRequested: (() -> Unit)? = null,
        report: (String) -> Unit,
    ) : this(context, null) {
        this.overridePassword = overridePassword?.copyOf()
        this.onCredentialsNeeded = onCredentialsNeeded
        this.onConnectionFailed = onConnectionFailed
        this.onSessionEndedCleanly = onSessionEndedCleanly
        this.onCertificatePrompt = onCertificatePrompt
        this.onShortcutMenuRequested = onShortcutMenuRequested
        attachAndStart(profile, report)
    }

    init {
        if (!isInEditMode) {
            active = this
            isFocusable = true
            isFocusableInTouchMode = true
            keepScreenOn = !FormFactor.isTv
            addOnAttachStateChangeListener(object : OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    if (!closed) {
                        SessionInputRouter.global.onSessionAttached(this@RdpSessionView)
                        // Android only reports window-focus CHANGES, so a view attached to an
                        // already-focused window never hears "focus gained". Seed the router
                        // with the real current state, otherwise keys are blocked until
                        // something else toggles window focus.
                        SessionInputRouter.global.setViewWindowFocus(generation, v.hasWindowFocus())
                        post {
                            if (!closed) {
                                SessionInputRouter.global.setViewWindowFocus(generation, hasWindowFocus())
                                requestFocus()
                            }
                        }
                    }
                }

                override fun onViewDetachedFromWindow(v: View) {
                    SessionInputRouter.global.onSessionDetached(generation)
                }
            })
        }
    }

    private fun attachAndStart(targetProfile: Profile, reporter: (String) -> Unit) {
        if (started || isInEditMode) return
        started = true
        profile = targetProfile
        report = reporter
        start(targetProfile)
    }

    fun canCaptureKeyboard(): Boolean =
        ready && !closed && instance != 0L && isAttachedToWindow && hasWindowFocus()

    private fun start(targetProfile: Profile) {
        worker.execute {
            try {
                LibFreeRDP.load()
                LibFreeRDP.listener = this
                val newId = LibFreeRDP.freerdp_new(context.applicationContext)
                check(newId != 0L) { "Could not create an RDP connection" }
                synchronized(nativeInputLock) {
                    if (closed) {
                        LibFreeRDP.freerdp_free(newId)
                        return@execute
                    }
                    activeInstanceId = newId
                    instance = newId
                }
                val metrics = resources.displayMetrics
                val scale = minOf(1.0, 1920.0 / metrics.widthPixels, 1080.0 / metrics.heightPixels)
                val w = (metrics.widthPixels * scale).toInt().coerceAtLeast(200)
                val h = (metrics.heightPixels * scale).toInt().coerceAtLeast(200)
                val args = if (FormFactor.isTv) {
                    RdpConnectionArgs.build(
                        host = targetProfile.host,
                        port = targetProfile.port,
                        username = targetProfile.username,
                        width = w,
                        height = h,
                    )
                } else {
                    val prefs = HandheldPrefs(context)
                    val (hw, hh) = handheldRemoteSize()
                    val mic = prefs.microphoneActive
                    post { HandheldSession.microphoneOn = mic }
                    RdpConnectionArgs.build(
                        host = targetProfile.host,
                        port = targetProfile.port,
                        username = targetProfile.username,
                        width = hw,
                        height = hh,
                        redirectAudioToTv = prefs.sound,
                        microphone = mic,
                        scalePercent = if (smallTouchScreen() && prefs.largeText) 150 else 100,
                        liveResize = true,
                    )
                }
                check(LibFreeRDP.freerdp_parse_arguments(newId, args)) { "RDP settings were rejected" }
                check(!closed)
                check(LibFreeRDP.freerdp_connect(newId)) { "Could not start connection" }
                post { report("Connecting to ${targetProfile.name}…") }
            } catch (e: Throwable) {
                post {
                    report(
                        if (e is UnsatisfiedLinkError) {
                            "Native RDP engine is unavailable for this device."
                        } else {
                            e.message ?: "Connection failed"
                        },
                    )
                }
            }
        }
    }

    override fun authenticate(
        id: Long,
        username: StringBuilder,
        domain: StringBuilder,
        password: StringBuilder,
    ): Boolean {
        if (closed || id != activeInstanceId) return false
        val targetProfile = profile ?: return false
        if (++authAttempts > 1) return false

        val oneTime = overridePassword
        overridePassword = null
        val secret = if (oneTime != null && oneTime.isNotEmpty()) {
            oneTime
        } else {
            oneTime?.fill('\u0000')
            CredentialVault.getForConnection(targetProfile.id)
        }

        if (secret == null) {
            if (onCredentialsNeeded != null) {
                missingCredentialsPrompt = true
                post {
                    if (!closed) {
                        onCredentialsNeeded?.invoke("Enter your computer username and password to connect.")
                    }
                }
                return false
            }
            val latch = CountDownLatch(1)
            var entered: CharArray? = null
            post {
                if (closed) {
                    latch.countDown()
                    return@post
                }
                val field = EditText(context).apply {
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                    hint = "Password"
                    if (DeviceClassifier.hasReadyKeyboardAndMouse(context).first) {
                        showSoftInputOnFocus = false
                    }
                }
                val builder = AlertDialog.Builder(context)
                    .setTitle("Sign in to ${targetProfile.name}")
                    .setView(field)
                    .setPositiveButton("Connect") { _, _ ->
                        entered = field.text.toString().toCharArray()
                        field.text.clear()
                        latch.countDown()
                    }
                    .setNegativeButton("Cancel") { _, _ -> latch.countDown() }
                    .setOnCancelListener { latch.countDown() }
                pendingDialog = showTrackedDialog(builder) {
                    latch.countDown()
                }
            }
            latch.await(90, TimeUnit.SECONDS)
            val fallbackSecret = entered ?: return false
            try {
                authenticateCalled = true
                if (username.isEmpty() && targetProfile.username.isNotBlank()) {
                    username.append(targetProfile.username)
                }
                password.setLength(0)
                password.append(fallbackSecret)
                return true
            } finally {
                fallbackSecret.fill('\u0000')
            }
        }

        try {
            authenticateCalled = true
            if (username.isEmpty() && targetProfile.username.isNotBlank()) {
                username.append(targetProfile.username)
            }
            password.setLength(0)
            password.append(secret)
            return true
        } finally {
            secret.fill('\u0000')
        }
    }

    override fun state(id: Long, state: String) {
        if (id != activeInstanceId || closed) return
        post {
            if (closed || id != activeInstanceId || terminalNotified) return@post
            val nowReady = state == "ConnectionSuccess"
            ready = nowReady
            if (nowReady) {
                everConnected = true
            }
            SessionInputRouter.global.setSessionReady(generation, nowReady)
            if (nowReady) {
                requestSessionAudioFocus()
                // Re-sync in case window focus changed while connecting (see attach listener).
                SessionInputRouter.global.setViewWindowFocus(generation, hasWindowFocus())
                requestFocus()
                requestWindowMatch()
                Toast.makeText(
                    context,
                    if (FormFactor.isTv || HandheldSession.desktop) {
                        "Ctrl + Alt + Space opens session shortcuts"
                    } else {
                        "Tap Keyboard at the top to type"
                    },
                    Toast.LENGTH_LONG,
                ).show()
            }
            if (state == "ConnectionFailure" || state == "Disconnected") {
                val errDetail = if (state == "ConnectionFailure") {
                    LibFreeRDP.freerdp_get_last_error_string(id).orEmpty()
                } else {
                    ""
                }
                if (state == "ConnectionFailure" && missingCredentialsPrompt) {
                    report("")
                    return@post
                }
                val outcome = RdpDisconnectClassifier.classifyStateEvent(
                    state = state,
                    errorString = errDetail,
                    didAuthenticate = authenticateCalled,
                    everConnected = everConnected,
                )
                when (outcome) {
                    RdpDisconnectOutcome.CLEAN_LOGOFF -> {
                        terminalNotified = true
                        report("")
                        val cleanHandler = onSessionEndedCleanly
                        if (cleanHandler != null) {
                            cleanHandler.invoke("Signed out of ${profile?.name ?: "computer"}.")
                        } else {
                            report("Disconnected. Press Back to return home.")
                        }
                    }
                    RdpDisconnectOutcome.AUTH_FAILURE,
                    RdpDisconnectOutcome.CONNECTION_ERROR,
                    -> {
                        val isAuth = outcome == RdpDisconnectOutcome.AUTH_FAILURE
                        if (onConnectionFailed != null) {
                            terminalNotified = true
                            report("")
                            onConnectionFailed?.invoke(isAuth, RdpErrorText.explain(errDetail))
                        } else {
                            report("Connection failed: $errDetail")
                        }
                    }
                }
                return@post
            }
            report(
                when (state) {
                    "ConnectionSuccess" -> ""
                    else -> state
                },
            )
        }
    }

    override fun resize(id: Long, width: Int, height: Int) {
        if (id != activeInstanceId || closed || width !in 200..8192 || height !in 200..8192) return
        synchronized(bitmapLock) {
            // The computer picks this size. If the TV has no memory for it, keep the old picture.
            val next = try {
                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            } catch (_: OutOfMemoryError) {
                post { report("This ${FormFactor.word} does not have enough memory for that screen size.") }
                return
            }
            remoteWidth = width
            remoteHeight = height
            bitmap = next
        }
        postInvalidate()
    }

    override fun update(id: Long, x: Int, y: Int, width: Int, height: Int) {
        if (id != activeInstanceId || closed) return
        synchronized(bitmapLock) {
            bitmap?.let { b ->
                ScreenRegion.clip(x, y, width, height, b.width, b.height)?.let { r ->
                    LibFreeRDP.freerdp_update_graphics(id, b, r.x, r.y, r.width, r.height)
                }
            }
        }
        postInvalidateOnAnimation()
    }

    override fun certificate(
        id: Long,
        host: String,
        port: Long,
        subject: String,
        issuer: String,
        fingerprint: String,
        engineSaysChanged: Boolean,
    ): Int {
        if (closed || id != activeInstanceId) return 0
        val key = trustKey(host, port)
        val savedFingerprint = trust.getString(key, null)
        if (ServerTrust.isTrusted(savedFingerprint, fingerprint)) return 2
        val changed = ServerTrust.isChanged(savedFingerprint, fingerprint, engineSaysChanged)
        val latch = CountDownLatch(1)
        var decision = 0
        val promptHandler = onCertificatePrompt
        if (promptHandler != null) {
            val data = CertificatePromptData(
                host = host,
                port = port,
                subject = subject,
                issuer = issuer,
                fingerprint = fingerprint,
                changed = changed,
            )
            post {
                if (closed) {
                    latch.countDown()
                    return@post
                }
                SessionInputRouter.global.onDialogShown(generation)
                val releasedOnce = AtomicBoolean(false)
                val resolveChoice: (Int) -> Unit = { choice ->
                    if (releasedOnce.compareAndSet(false, true)) {
                        pendingCertCancel = null
                        decision = when (choice) {
                            1 -> 2 // Trust once
                            2 -> {
                                if (!closed && fingerprint.isNotBlank() &&
                                    trust.edit().putString(key, fingerprint).commit()
                                ) {
                                    2
                                } else {
                                    0
                                }
                            }
                            else -> 0
                        }
                        SessionInputRouter.global.onDialogDismissed(generation)
                        latch.countDown()
                    }
                }
                pendingCertCancel = { resolveChoice(0) }
                promptHandler.invoke(data, resolveChoice)
            }
            latch.await(90, TimeUnit.SECONDS)
            return if (closed) 0 else decision
        }
        post {
            if (closed) {
                latch.countDown()
                return@post
            }
            val builder = AlertDialog.Builder(context)
                .setTitle(if (changed) "Computer identity changed" else "Verify computer identity")
                .setMessage(
                    "$host:$port\n\nSubject: $subject\nIssuer: $issuer\n\nFingerprint:\n$fingerprint\n\n" +
                        "Verify this identity before continuing.",
                )
                .setNegativeButton("Cancel") { _, _ -> latch.countDown() }
                .setNeutralButton("Trust once") { _, _ ->
                    decision = 2
                    latch.countDown()
                }
                .setPositiveButton("Always trust this certificate") { _, _ ->
                    if (!closed && fingerprint.isNotBlank() && trust.edit().putString(key, fingerprint).commit()) {
                        decision = 2
                    }
                    latch.countDown()
                }
                .setOnCancelListener { latch.countDown() }
            pendingDialog = showTrackedDialog(builder) {
                latch.countDown()
            }
        }
        latch.await(90, TimeUnit.SECONDS)
        return if (closed) 0 else decision
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        synchronized(bitmapLock) {
            bitmap?.let { b ->
                frame.layout(width, height, coveredBottom, b.width, b.height)
                val scale = frame.scale
                destination.set(frame.left, frame.top, frame.left + b.width * scale, frame.top + b.height * scale)
                canvas.drawBitmap(b, null, destination, bitmapPaint)
                if (remotePointer) {
                    val x = destination.left + pointerX * scale
                    val y = destination.top + pointerY * scale
                    val dp = resources.displayMetrics.density
                    pointerPath.reset()
                    pointerPath.moveTo(x, y)
                    pointerPath.lineTo(x, y + 20f * dp)
                    pointerPath.lineTo(x + 5f * dp, y + 15f * dp)
                    pointerPath.lineTo(x + 11f * dp, y + 24f * dp)
                    pointerPath.lineTo(x + 15f * dp, y + 21f * dp)
                    pointerPath.lineTo(x + 9f * dp, y + 12f * dp)
                    pointerPath.lineTo(x + 17f * dp, y + 12f * dp)
                    pointerPath.close()
                    canvas.drawPath(pointerPath, pointerFillPaint)
                    canvas.drawPath(pointerPath, pointerStrokePaint)
                }
            }
        }
    }

    private fun cursor(event: MotionEvent, flags: Int): Boolean {
        remotePointer = false
        if (closed || destination.width() == 0f) return true
        pointerX = ((event.x - destination.left) * remoteWidth / destination.width())
            .toInt()
            .coerceIn(0, remoteWidth - 1)
        pointerY = ((event.y - destination.top) * remoteHeight / destination.height())
            .toInt()
            .coerceIn(0, remoteHeight - 1)
        synchronized(nativeInputLock) {
            val id = instance
            if (id != 0L && !closed) {
                LibFreeRDP.freerdp_send_cursor_event(id, pointerX, pointerY, flags)
            }
        }
        return true
    }

    /**
     * Pointer input is accepted only from a real mouse, system-forwarded mouse input while a real
     * mouse is attached, or a genuine touchscreen. TV remotes (touchpad, air-mouse, D-pad,
     * joystick) must never drive the remote pointer.
     */
    private var mousePresentAtMs = 0L
    private var mousePresentValue = false

    /** True when a real (non-virtual) mouse is attached. Cached ~1.5 s: hover events arrive in floods. */
    private fun realMouseAttached(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - mousePresentAtMs > 1500L) {
            mousePresentValue = DeviceClassifier.hasReadyKeyboardAndMouse(context).second
            mousePresentAtMs = now
        }
        return mousePresentValue
    }

    private fun isPointerSourceAllowed(event: MotionEvent): Boolean {
        val device = event.device
        val fromMouseSource = (event.source and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE
        val allowed = when {
            // Phones and tablets have no TV remote to keep out: every pointer counts, including the
            // system-made mouse of desktop modes that turn the phone into a touchpad.
            !FormFactor.isTv -> event.isFromSource(InputDevice.SOURCE_CLASS_POINTER)
            (event.source and InputDevice.SOURCE_TOUCHSCREEN) == InputDevice.SOURCE_TOUCHSCREEN -> true
            // Many TVs (confirmed on a Hisense) forward a real mouse's input as a system-created
            // 'Virtual' device (id -1). It cannot be identified per device, so accept mouse-source
            // events from it only while a real mouse is attached. Real non-mouse devices (remote
            // touchpads, air-mouse remotes) are still judged individually below.
            device == null || device.isVirtual || device.id < 0 -> fromMouseSource && realMouseAttached()
            else -> DeviceClassifier.isMouseDevice(context, device)
        }
        return allowed
    }

    private val mouseButtons = MouseButtons()
    private val verticalWheel = WheelSteps(0x0200)
    private val horizontalWheel = WheelSteps(0x0400)

    private fun syncButtons(event: MotionEvent, touching: Boolean): Boolean {
        val changes = mouseButtons.update(event.buttonState, touching)
        if (changes.isEmpty()) return cursor(event, 0x0800)
        changes.forEach { cursor(event, it) }
        return true
    }

    /**
     * Side buttons of a mouse arrive as Back/Forward keys. They go to the computer as Alt+Left
     * and Alt+Right, which browsers and File Explorer understand; they must not end the session like Back on a TV remote does.
     */
    fun handleMouseSideButton(event: KeyEvent): Boolean {
        val arrow = when (event.keyCode) {
            KeyEvent.KEYCODE_BACK -> KeyEvent.KEYCODE_DPAD_LEFT
            KeyEvent.KEYCODE_FORWARD -> KeyEvent.KEYCODE_DPAD_RIGHT
            else -> return false
        }
        if ((event.source and InputDevice.SOURCE_MOUSE) != InputDevice.SOURCE_MOUSE) return false
        if (!canCaptureKeyboard()) return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            sendChord(
                "MOUSE_SIDE",
                RdpKeyMapper.virtualKey(KeyEvent.KEYCODE_ALT_LEFT, false, DeviceRole.KEYBOARD),
                RdpKeyMapper.virtualKey(arrow, false, DeviceRole.KEYBOARD),
            )
        }
        return true
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (!isPointerSourceAllowed(event)) return false
        return when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_MOVE,
            MotionEvent.ACTION_MOVE,
            -> cursor(event, 0x0800)
            MotionEvent.ACTION_BUTTON_PRESS,
            MotionEvent.ACTION_BUTTON_RELEASE,
            -> syncButtons(event, touching = false)
            MotionEvent.ACTION_SCROLL -> {
                verticalWheel.add(event.getAxisValue(MotionEvent.AXIS_VSCROLL))?.let { cursor(event, it) }
                horizontalWheel.add(event.getAxisValue(MotionEvent.AXIS_HSCROLL))?.let { cursor(event, it) }
                true
            }
            else -> super.onGenericMotionEvent(event)
        }
    }

    // ---- phone, tablet and desktop mode -----------------------------------------------------------

    private val frame = PictureFrame()
    private var coveredBottom = 0
    private var fineX = 960f
    private var fineY = 540f
    private var gestureLastX = 0f
    private var gestureLastY = 0f

    private fun density() = resources.displayMetrics.density

    private fun smallTouchScreen(): Boolean =
        !HandheldSession.desktop && resources.configuration.smallestScreenWidthDp < 600

    private fun handheldRemoteSize(): Pair<Int, Int> {
        val metrics = resources.displayMetrics
        val w = if (width > 0) width else metrics.widthPixels
        val h = if (height > 0) height else metrics.heightPixels
        return RemoteSize.forWindow(w, h, smallTouchScreen())
    }

    /** Height at the bottom of the view hidden by the on-screen keyboard, in pixels. */
    fun setCoveredBottom(pixels: Int) {
        if (coveredBottom == pixels) return
        coveredBottom = pixels
        revealPointer()
    }

    private fun revealPointer() {
        frame.layout(width, height, coveredBottom, remoteWidth, remoteHeight)
        frame.reveal(pointerX.toFloat(), pointerY.toFloat(), width, height - coveredBottom, 40f * density())
        frame.layout(width, height, coveredBottom, remoteWidth, remoteHeight)
        postInvalidateOnAnimation()
    }

    private fun sendPointer(flags: Int) {
        synchronized(nativeInputLock) {
            val id = instance
            if (id != 0L && !closed && ready) LibFreeRDP.freerdp_send_cursor_event(id, pointerX, pointerY, flags)
        }
    }

    private fun onHeld() = gestures.held()
    private val holdRunnable = Runnable { onHeld() }
    private val gestures: TouchGestures = TouchGestures(
        android.view.ViewConfiguration.get(context).scaledTouchSlop.toFloat(),
        object : TouchActions {
            override fun moveBy(dx: Float, dy: Float) {
                val speed = 1.4f / frame.scale.coerceAtLeast(0.05f)
                setPointer(fineX + dx * speed, fineY + dy * speed, show = true)
                revealPointer()
            }

            override fun moveTo(x: Float, y: Float) = setPointer(
                (x - frame.left) / frame.scale.coerceAtLeast(0.05f),
                (y - frame.top) / frame.scale.coerceAtLeast(0.05f),
                show = false,
            )

            override fun button(right: Boolean, down: Boolean) =
                sendPointer((if (right) 0x2000 else 0x1000) or (if (down) 0x8000 else 0))

            override fun scroll(dx: Float, dy: Float) {
                val notch = 48f * density()
                verticalWheel.add(dy / notch)?.let(::sendPointer)
                horizontalWheel.add(-dx / notch)?.let(::sendPointer)
            }

            override fun zoom(factor: Float, x: Float, y: Float) {
                frame.zoomBy(factor, x, y)
                frame.layout(width, height, coveredBottom, remoteWidth, remoteHeight)
                postInvalidateOnAnimation()
            }

            override fun pan(dx: Float, dy: Float) = frame.panBy(dx, dy)
            override fun startHoldTimer() {
                postDelayed(holdRunnable, android.view.ViewConfiguration.getLongPressTimeout().toLong())
            }
            override fun cancelHoldTimer() {
                removeCallbacks(holdRunnable)
            }
            override fun holdFeedback() {
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            }
        },
    )

    private fun setPointer(x: Float, y: Float, show: Boolean) {
        fineX = x.coerceIn(0f, (remoteWidth - 1).toFloat())
        fineY = y.coerceIn(0f, (remoteHeight - 1).toFloat())
        pointerX = fineX.toInt()
        pointerY = fineY.toInt()
        remotePointer = show
        sendPointer(0x0800)
        postInvalidateOnAnimation()
    }

    private fun handleFingers(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                requestFocus()
                // Continue from wherever a mouse or stylus left the pointer.
                if (fineX.toInt() != pointerX || fineY.toInt() != pointerY) {
                    fineX = pointerX.toFloat()
                    fineY = pointerY.toFloat()
                }
                frame.layout(width, height, coveredBottom, remoteWidth, remoteHeight)
                gestures.mode = HandheldSession.touchMode
                gestures.down(event.x, event.y, event.eventTime)
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (event.pointerCount == 2) {
                gestures.secondDown(event.getX(0), event.getY(0), event.getX(1), event.getY(1), event.eventTime)
            }
            MotionEvent.ACTION_MOVE -> if (event.pointerCount == 1) {
                gestures.move(event.x, event.y)
            } else {
                gestures.moveTwo(event.getX(0), event.getY(0), event.getX(1), event.getY(1))
            }
            MotionEvent.ACTION_POINTER_UP -> gestures.secondUp(event.eventTime)
            MotionEvent.ACTION_UP -> {
                performClick()
                gestures.up(event.eventTime)
            }
            MotionEvent.ACTION_CANCEL -> gestures.cancel()
        }
        return true
    }

    /** Laptop-style touchpads report a two-finger slide as one moving finger with this label. */
    private fun handleTouchpadSwipe(event: MotionEvent): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 34 ||
            event.classification != MotionEvent.CLASSIFICATION_TWO_FINGER_SWIPE
        ) {
            return false
        }
        if (event.actionMasked == MotionEvent.ACTION_MOVE) {
            val notch = 48f * density()
            verticalWheel.add((event.y - gestureLastY) / notch)?.let(::sendPointer)
            horizontalWheel.add((gestureLastX - event.x) / notch)?.let(::sendPointer)
        }
        gestureLastX = event.x
        gestureLastY = event.y
        return true
    }

    // The computer's desktop follows the window in desktop mode, split screen and after rotation.
    private val resizeRunnable = Runnable {
        val id = instance
        if (closed || !ready || id == 0L) return@Runnable
        val (w, h) = handheldRemoteSize()
        if (w == remoteWidth && h == remoteHeight) return@Runnable
        // Computers without live resize ignore this; the picture is then only scaled to fit.
        synchronized(nativeInputLock) {
            if (instance != 0L && !closed) LibFreeRDP.freerdp_send_monitor_layout(instance, w, h)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        requestWindowMatch()
    }

    fun requestWindowMatch() {
        if (FormFactor.isTv) return
        removeCallbacks(resizeRunnable)
        postDelayed(resizeRunnable, 700L)
    }

    // On-screen keyboard. Text goes out as characters, so any language works; keys and shortcuts go
    // out as key presses.
    // The view is a text field only while the user wants the on-screen keyboard. Otherwise keyboard
    // apps would pop up, or swallow keys, when a real keyboard is used.
    private var wantsScreenKeyboard = false

    override fun onCheckIsTextEditor(): Boolean = !FormFactor.isTv && wantsScreenKeyboard

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        if (FormFactor.isTv) return super.onCreateInputConnection(outAttrs)
        if (!wantsScreenKeyboard) return null
        // "Visible password" keeps keyboards from learning or predicting what is typed.
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_ACTION_NONE
        return ScreenKeyboard()
    }

    private inner class ScreenKeyboard : BaseInputConnection(this, false) {
        private var composing = ""

        private fun apply(next: String) {
            val change = TextEdit.between(composing, next)
            repeat(change.deletes) { tapKey(RdpKeyMapper.VK_BACK) }
            typeText(change.insert)
        }

        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            apply(text?.toString().orEmpty())
            composing = ""
            return true
        }

        override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
            val next = text?.toString().orEmpty()
            apply(next)
            composing = next
            return true
        }

        override fun finishComposingText(): Boolean {
            composing = ""
            return true
        }

        override fun setComposingRegion(start: Int, end: Int): Boolean = false

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            composing = ""
            repeat(beforeLength.coerceIn(0, 200)) { tapKey(RdpKeyMapper.VK_BACK) }
            repeat(afterLength.coerceIn(0, 200)) { tapKey(RdpKeyMapper.VK_DELETE or RdpKeyMapper.KBD_EXT) }
            return true
        }

        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean =
            deleteSurroundingText(beforeLength, afterLength)

        override fun performEditorAction(actionCode: Int): Boolean {
            tapKey(RdpKeyMapper.VK_RETURN)
            return true
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) return super.sendKeyEvent(event)
            if (event.action != KeyEvent.ACTION_DOWN) return true
            val c = event.unicodeChar
            if (c >= 0x20 && c != 0x7F && c and android.view.KeyCharacterMap.COMBINING_ACCENT == 0) {
                typeText(String(Character.toChars(c)))
            } else if (!RdpKeyMapper.isModifierOrLockKey(event.keyCode)) {
                val vk = RdpKeyMapper.virtualKey(event.keyCode, false, DeviceRole.KEYBOARD)
                if (vk != 0) tapKey(vk)
            }
            return true
        }
    }

    /** One key press, together with any Ctrl, Alt, Shift or Windows key tapped before it. */
    fun tapKey(vk: Int, extraShift: Boolean = false) {
        val modifiers = KeyLatch.take().toMutableList()
        if (extraShift && RdpKeyMapper.VK_LSHIFT !in modifiers) modifiers += RdpKeyMapper.VK_LSHIFT
        modifiers.forEach { sendVirtualKey(it, true, generation) }
        sendVirtualKey(vk, true, generation)
        sendVirtualKey(vk, false, generation)
        modifiers.reversed().forEach { sendVirtualKey(it, false, generation) }
    }

    fun typeText(text: String) {
        val unicode = synchronized(nativeInputLock) {
            val id = instance
            id != 0L && !closed && LibFreeRDP.freerdp_is_unicode_input_supported(id)
        }
        for (c in text) {
            val key = AsciiKeys.of(c)
            when {
                c == '\n' -> tapKey(RdpKeyMapper.VK_RETURN)
                c == '\t' -> tapKey(RdpKeyMapper.VK_TAB)
                key != null && (KeyLatch.keys.isNotEmpty() || !unicode) -> tapKey(key.vk, key.shift)
                else -> sendUnicodeChar(c.code, generation)
            }
        }
        if (coveredBottom > 0) revealPointer()
    }

    fun showScreenKeyboard() {
        val imm = context.getSystemService(InputMethodManager::class.java) ?: return
        wantsScreenKeyboard = true
        requestFocus()
        imm.restartInput(this)
        // Some keyboards are not ready in the same moment, so ask once more.
        if (!imm.showSoftInput(this, 0)) postDelayed({ if (wantsScreenKeyboard) imm.showSoftInput(this, 0) }, 150L)
    }

    /** The on-screen keyboard is gone, whoever closed it. */
    fun onScreenKeyboardClosed() {
        if (!wantsScreenKeyboard) return
        wantsScreenKeyboard = false
        context.getSystemService(InputMethodManager::class.java)?.restartInput(this)
    }

    fun hideScreenKeyboard() {
        context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isPointerSourceAllowed(event)) return false
        if (!FormFactor.isTv) {
            if (handleTouchpadSwipe(event)) return true
            if (event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN) &&
                event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
            ) {
                return handleFingers(event)
            }
        }
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            performClick()
        }
        return when (event.actionMasked) {
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                mouseButtons.releaseAll().forEach { cursor(event, it) }
                true
            }
            else -> syncButtons(event, touching = true)
        }
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun sendVirtualKey(vk: Int, down: Boolean, expectedGeneration: Long): Boolean {
        synchronized(nativeInputLock) {
            val id = instance
            if (closed || !ready || id == 0L || expectedGeneration != generation) {
                return false
            }
            val ok = LibFreeRDP.freerdp_send_key_event(id, vk, down)
            if (ok) {
                if (down) held.add(vk) else held.remove(vk)
            }
            return ok
        }
    }

    override fun sendUnicodeChar(codePoint: Int, expectedGeneration: Long): Boolean {
        synchronized(nativeInputLock) {
            val id = instance
            if (closed || !ready || id == 0L || expectedGeneration != generation) {
                return false
            }
            val downOk = LibFreeRDP.freerdp_send_unicodekey_event(id, codePoint, true)
            if (!downOk) return false
            return LibFreeRDP.freerdp_send_unicodekey_event(id, codePoint, false)
        }
    }

    override fun moveRemotePointer(keyCode: Int, actionDown: Boolean) {
        if (closed) return
        remotePointer = true
        postInvalidateOnAnimation()
        if (actionDown) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> pointerY -= 20
                KeyEvent.KEYCODE_DPAD_DOWN -> pointerY += 20
                KeyEvent.KEYCODE_DPAD_LEFT -> pointerX -= 20
                KeyEvent.KEYCODE_DPAD_RIGHT -> pointerX += 20
            }
            pointerX = pointerX.coerceIn(0, remoteWidth - 1)
            pointerY = pointerY.coerceIn(0, remoteHeight - 1)
        }
        val isClick = keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
        val flags = if (isClick) {
            if (actionDown) 0x9000 else 0x1000
        } else {
            0x0800
        }
        synchronized(nativeInputLock) {
            val id = instance
            if (id != 0L && !closed) {
                LibFreeRDP.freerdp_send_cursor_event(id, pointerX, pointerY, flags)
            }
        }
    }

    override fun openShortcutMenu() {
        val customMenu = onShortcutMenuRequested
        if (customMenu != null) {
            post {
                if (!closed && instance != 0L) {
                    releaseHeldKeys()
                    customMenu.invoke()
                }
            }
        } else {
            post { sendKeysMenu() }
        }
    }

    fun sendStartMenuShortcut() = sendChord("META", *RdpKeyMapper.CHORD_START_MENU)
    fun sendWinRunShortcut() = sendChord("CHORD", *RdpKeyMapper.CHORD_WIN_RUN)
    fun sendAltTabShortcut() = sendChord("CHORD", *RdpKeyMapper.CHORD_ALT_TAB)
    fun sendTaskManagerShortcut() = sendChord("CHORD", *RdpKeyMapper.CHORD_TASK_MANAGER)
    fun sendCtrlAltDeleteShortcut() = sendChord("CHORD", *RdpKeyMapper.CHORD_CTRL_ALT_DELETE)
    fun sendTestTypingShortcut() = sendTestPlainKeys()
    fun forgetTrustedCertificates() {
        trust.edit().clear().apply()
    }

    fun sendKeysMenu() {
        if (closed || instance == 0L) return
        releaseHeldKeys()
        val hudStateLabel = if (InputDiagnostics.global.hudEnabled.get()) "On" else "Off"
        val captureEnabled = KeyboardCaptureService.enabled(context)
        val choices = mutableListOf(
            "Open Start menu",
            "Run (Win + R)",
            "Switch apps (Alt + Tab)",
            "Task Manager (Ctrl + Shift + Esc)",
            "Ctrl + Alt + Delete",
            "Test typing (A + Enter)",
            "Key checker box ($hudStateLabel)",
            "Forget saved certificates",
        )
        if (captureEnabled) {
            choices.add("Pause Special Computer Keys")
        }
        choices.add("Back to desktop")
        val builder = AlertDialog.Builder(context)
            .setTitle("Computer shortcuts")
            .setItems(choices.toTypedArray()) { _, which ->
                val label = choices[which]
                when (label) {
                    "Open Start menu" -> sendChord("META", *RdpKeyMapper.CHORD_START_MENU)
                    "Run (Win + R)" -> sendChord("CHORD", *RdpKeyMapper.CHORD_WIN_RUN)
                    "Switch apps (Alt + Tab)" -> sendChord("CHORD", *RdpKeyMapper.CHORD_ALT_TAB)
                    "Task Manager (Ctrl + Shift + Esc)" ->
                        sendChord("CHORD", *RdpKeyMapper.CHORD_TASK_MANAGER)
                    "Ctrl + Alt + Delete" -> sendChord("CHORD", *RdpKeyMapper.CHORD_CTRL_ALT_DELETE)
                    "Test typing (A + Enter)" -> sendTestPlainKeys()
                    "Key checker box ($hudStateLabel)" -> {
                        val next = !InputDiagnostics.global.hudEnabled.get()
                        InputDiagnostics.global.setHudEnabled(next)
                    }
                    "Forget saved certificates" -> showForgetCertificatesDialog()
                    "Pause Special Computer Keys" -> {
                        KeyboardCaptureService.setEnabled(context, false)
                        Toast.makeText(context, "Special computer keys paused (basic typing still works)", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        pendingDialog = showTrackedDialog(builder)
    }

    private fun showForgetCertificatesDialog() {
        val builder = AlertDialog.Builder(context)
            .setTitle("Forget trusted certificates?")
            .setMessage("All computers will require a new trust decision for unverified certificates.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Forget") { _, _ -> trust.edit().clear().apply() }
        pendingDialog = showTrackedDialog(builder)
    }

    private fun sendChord(category: String, vararg keys: Int) {
        synchronized(nativeInputLock) {
            val id = instance
            if (closed || !ready || id == 0L) {
                InputDiagnostics.global.recordMenuAction(category, false, keys.firstOrNull() ?: 0, "MENU_DROP(NOT_READY)")
                return
            }
            var allOk = true
            keys.forEach { vk ->
                if (!LibFreeRDP.freerdp_send_key_event(id, vk, true)) allOk = false
            }
            keys.reversed().forEach { vk ->
                if (!LibFreeRDP.freerdp_send_key_event(id, vk, false)) allOk = false
            }
            InputDiagnostics.global.recordMenuAction(
                category,
                allOk,
                keys.lastOrNull() ?: 0,
                if (allOk) "MENU_CHORD_OK" else "MENU_CHORD_FAIL",
            )
        }
    }

    private fun sendTestPlainKeys() {
        synchronized(nativeInputLock) {
            val id = instance
            if (closed || !ready || id == 0L) {
                InputDiagnostics.global.recordMenuAction("TEST_AE", false, RdpKeyMapper.VK_KEY_A, "TEST_DROP(NOT_READY)")
                return
            }
            var allOk = true
            for (vk in RdpKeyMapper.TEST_PLAIN_KEYS) {
                if (!LibFreeRDP.freerdp_send_key_event(id, vk, true)) allOk = false
                if (!LibFreeRDP.freerdp_send_key_event(id, vk, false)) allOk = false
            }
            InputDiagnostics.global.recordMenuAction(
                "TEST_AE",
                allOk,
                RdpKeyMapper.VK_RETURN,
                if (allOk) "TEST_A_ENTER_OK" else "TEST_A_ENTER_FAIL",
            )
        }
    }

    override fun releaseHeldKeys(): Int {
        synchronized(nativeInputLock) {
            if (held.isEmpty()) return 0
            val snapshot = held.toList()
            held.clear()
            val id = instance
            if (id != 0L) {
                snapshot.forEach { vk ->
                    LibFreeRDP.freerdp_send_key_event(id, vk, false)
                }
            }
            return snapshot.size
        }
    }

    fun releaseKeys() {
        releaseHeldKeys()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        SessionInputRouter.global.setViewWindowFocus(generation, hasWindowFocus)
    }

    private fun showTrackedDialog(
        builder: AlertDialog.Builder,
        onDismissedExtra: (() -> Unit)? = null,
    ): AlertDialog {
        SessionInputRouter.global.onDialogShown(generation)
        val releasedOnce = AtomicBoolean(false)
        val dialog = builder.create()
        dialog.setOnDismissListener {
            if (releasedOnce.compareAndSet(false, true)) {
                SessionInputRouter.global.onDialogDismissed(generation)
                if (pendingDialog === dialog) pendingDialog = null
                onDismissedExtra?.invoke()
            }
        }
        dialog.show()
        return dialog
    }

    private fun requestSessionAudioFocus() {
        runCatching {
            if (audioFocusRequest != null) return
            val am = context.getSystemService(AudioManager::class.java) ?: return
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_UNKNOWN)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
            val granted = am.requestAudioFocus(req)
            audioFocusRequest = req
            val outputTypes = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .map { it.type }
                .distinct()
                .joinToString(",")
            Log.i("TVCompAudio", "RDP audio focus=$granted stream=MEDIA outputs=[$outputTypes]")
        }
    }

    private fun abandonSessionAudioFocus() {
        runCatching {
            val req = audioFocusRequest ?: return
            audioFocusRequest = null
            context.getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(req)
        }
    }

    fun close() {
        abandonSessionAudioFocus()
        overridePassword?.fill('\u0000')
        overridePassword = null
        SessionInputRouter.global.onSessionClosing(generation)
        releaseHeldKeys()
        if (active === this) active = null
        ready = false
        closed = true
        val id: Long
        synchronized(nativeInputLock) {
            id = instance
            instance = 0L
        }
        pendingDialog?.dismiss()
        pendingDialog = null
        pendingCertCancel?.invoke()
        pendingCertCancel = null
        if (id != 0L) {
            LibFreeRDP.freerdp_disconnect(id)
            worker.execute {
                LibFreeRDP.freerdp_free(id)
                activeInstanceId = 0L
                if (LibFreeRDP.listener === this) LibFreeRDP.listener = null
            }
        }
        worker.shutdown()
    }
}
