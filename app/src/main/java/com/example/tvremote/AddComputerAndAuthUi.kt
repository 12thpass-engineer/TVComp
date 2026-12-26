package com.example.tvremote

import android.app.Activity
import android.content.Context
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

internal fun hideSoftKeyboardNow(context: Context, view: View) {
    (context as? Activity)?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or FormFactor.adjustMode)
    val imm = context.getSystemService(InputMethodManager::class.java)
    imm?.hideSoftInputFromWindow(view.windowToken, 0)
}

internal fun showSoftKeyboardNow(context: Context, view: View) {
    (context as? Activity)?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED or FormFactor.adjustMode)
    val imm = context.getSystemService(InputMethodManager::class.java)
    imm?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
}

/**
 * Intercepts both [LocalSoftwareKeyboardController] and Compose's [InterceptPlatformTextInput]
 * so that when a physical keyboard is connected (unless the user explicitly opts into the TV
 * on-screen keyboard), text fields never pop up the Android TV IME on focus, click, dialog open,
 * or password-visibility toggle—while still keeping hardware keyboard InputConnection fully active.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SuppressSoftImeScope(
    suppressIme: Boolean,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val defaultController = LocalSoftwareKeyboardController.current

    val effectiveController = remember(suppressIme, defaultController, context, view) {
        if (!suppressIme) {
            defaultController
        } else {
            object : SoftwareKeyboardController {
                override fun show() {
                    defaultController?.hide()
                    hideSoftKeyboardNow(context, view)
                }

                override fun hide() {
                    defaultController?.hide()
                    hideSoftKeyboardNow(context, view)
                }
            }
        }
    }

    val platformInterceptor = remember(suppressIme, context, view) {
        PlatformTextInputInterceptor { request, nextHandler ->
            if (suppressIme) {
                hideSoftKeyboardNow(context, view)
                view.post { hideSoftKeyboardNow(context, view) }
                view.postDelayed({ hideSoftKeyboardNow(context, view) }, 90L)
            }
            nextHandler.startInputMethod(request)
        }
    }

    LaunchedEffect(suppressIme) {
        if (suppressIme) {
            defaultController?.hide()
            hideSoftKeyboardNow(context, view)
            view.post { hideSoftKeyboardNow(context, view) }
        }
    }

    CompositionLocalProvider(LocalSoftwareKeyboardController provides effectiveController) {
        InterceptPlatformTextInput(interceptor = platformInterceptor) {
            content()
        }
    }
}

@Composable
internal fun InputModeCompactBar(
    hasPhysicalKeyboard: Boolean,
    allowTempTvKeyboard: Boolean,
    onToggleTempTvKeyboard: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    // The temporary TV-keyboard bypass is gone: allowTempTvKeyboard / onToggleTempTvKeyboard are ignored.
    val dotColor = if (hasPhysicalKeyboard) TvGreen else TvAmber
    val statusText = if (hasPhysicalKeyboard) {
        "Physical keyboard connected · TV keyboard hidden"
    } else {
        "Connect a keyboard to type"
    }

    Row(
        modifier
            .fillMaxWidth()
            .background(TvPanel, RoundedCornerShape(12.dp))
            .border(1.dp, GlassBorderSubtle, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = if (compact) 6.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(8.dp)
                .background(dotColor, CircleShape),
        )
        Text(
            text = statusText,
            color = TvMuted,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun TvGlowingField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    secret: Boolean = false,
    revealSecret: Boolean = false,
    enabled: Boolean = true,
    isError: Boolean = false,
    errorMessage: String? = null,
    keyboardType: KeyboardType = if (secret) KeyboardType.Password else KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: (() -> Unit)? = null,
    suppressIme: Boolean = false,
    compact: Boolean = false,
    supportingHint: String? = null,
    prefix: String? = null,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }

    LaunchedEffect(suppressIme, revealSecret, focused) {
        if (focused && suppressIme) {
            hideSoftKeyboardNow(context, view)
            view.post { hideSoftKeyboardNow(context, view) }
            view.postDelayed({ hideSoftKeyboardNow(context, view) }, 120L)
            // A freshly created input session can ask the IME to show well after the first hides
            // (TV IMEs bind slowly), so keep hiding for a couple of seconds after gaining focus.
            repeat(20) {
                delay(100)
                awHideImeOnly(context, view)
            }
        }
    }

    val prefixContent: (@Composable () -> Unit)? = if (prefix != null) {
        {
            Text(
                prefix,
                color = TvBlue,
                fontSize = if (compact) 16.5.sp else 18.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    } else {
        null
    }

    val containerColor = when {
        !enabled -> Color(0x990A131E)
        pressed -> TvElevated
        focused -> GlassSurfaceElevated
        else -> GlassSurface
    }

    val boxModifier = Modifier
        .fillMaxWidth()
        .tvFocusGlow(
            focused = focused,
            cornerRadius = 14.dp,
            popScale = 1.018f,
            glowSpread = 7.dp,
            isError = isError,
            disabled = !enabled,
        )
        .background(containerColor, RoundedCornerShape(14.dp))
        .border(
            width = 1.dp,
            color = when {
                isError -> TvRed.copy(alpha = 0.8f)
                focused -> Color.Transparent
                else -> GlassBorderSubtle
            },
            shape = RoundedCornerShape(14.dp),
        )
        .padding(horizontal = 14.dp, vertical = if (compact) 6.dp else 8.dp)

    Column(modifier) {
        Column(boxModifier) {
            Text(
                text = label.uppercase(),
                color = when {
                    !enabled -> TvMuted.copy(alpha = 0.6f)
                    isError -> TvRed
                    focused -> TvBlue
                    else -> TvMuted
                },
                fontSize = 11.sp,
                letterSpacing = 1.2.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(if (compact) 2.dp else 4.dp))
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                interactionSource = interactionSource,
                modifier = Modifier
                    .fillMaxWidth()
                    .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
                    .onPreviewKeyEvent { keyEvent ->
                        if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                            val code = keyEvent.nativeKeyEvent.keyCode
                            when (code) {
                                KeyEvent.KEYCODE_DPAD_DOWN -> {
                                    focusManager.moveFocus(FocusDirection.Down)
                                    return@onPreviewKeyEvent true
                                }
                                KeyEvent.KEYCODE_DPAD_UP -> {
                                    focusManager.moveFocus(FocusDirection.Up)
                                    return@onPreviewKeyEvent true
                                }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    if (value.isEmpty()) {
                                        focusManager.moveFocus(FocusDirection.Right)
                                        return@onPreviewKeyEvent true
                                    }
                                }
                                KeyEvent.KEYCODE_DPAD_CENTER,
                                KeyEvent.KEYCODE_ENTER,
                                KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                    if (!suppressIme && enabled) {
                                        showSoftKeyboardNow(context, view)
                                        keyboardController?.show()
                                    } else if (suppressIme) {
                                        hideSoftKeyboardNow(context, view)
                                    }
                                }
                                else -> {
                                    if (suppressIme) {
                                        hideSoftKeyboardNow(context, view)
                                    }
                                }
                            }
                        }
                        false
                    }
                    .onFocusChanged { state ->
                        focused = state.hasFocus
                        if (state.hasFocus) {
                            if (suppressIme) {
                                hideSoftKeyboardNow(context, view)
                                view.post { hideSoftKeyboardNow(context, view) }
                                view.postDelayed({ hideSoftKeyboardNow(context, view) }, 120L)
                            } else if (enabled) {
                                (context as? Activity)?.window?.setSoftInputMode(
                                    WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED or FormFactor.adjustMode,
                                )
                            }
                        }
                    },
                singleLine = true,
                isError = isError,
                prefix = prefixContent,
                placeholder = { Text(placeholder, color = Color(0xFF7B8FA3), fontSize = if (compact) 14.sp else 15.sp) },
                textStyle = TextStyle(
                    color = if (enabled) TvWhite else TvMuted,
                    fontSize = if (compact) 16.5.sp else 18.sp,
                    fontWeight = FontWeight.Medium,
                ),
                shape = RoundedCornerShape(10.dp),
                keyboardOptions = KeyboardOptions(
                    keyboardType = keyboardType,
                    imeAction = imeAction,
                ),
                keyboardActions = KeyboardActions(
                    onNext = { onImeAction?.invoke() },
                    onDone = { onImeAction?.invoke() },
                ),
                visualTransformation = if (secret && !revealSecret) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = if (isError) TvRed else TvSkyFocus.copy(alpha = 0.7f),
                    unfocusedBorderColor = if (isError) TvRed.copy(alpha = 0.7f) else Color(0x3D7DD3FC),
                    errorBorderColor = TvRed,
                    cursorColor = TvSkyFocus,
                    focusedContainerColor = Color(0xCC09131F),
                    unfocusedContainerColor = Color(0xAA08101A),
                    errorContainerColor = Color(0xCC180D12),
                ),
            )
            val err = errorMessage?.takeIf { it.isNotBlank() }
            val hint = err ?: supportingHint ?: when {
                focused && suppressIme -> "Type directly on your physical keyboard"
                focused && FormFactor.isTv -> "Press OK to open the TV keyboard · Back closes it"
                else -> ""
            }
            if (hint.isNotEmpty()) {
                Spacer(Modifier.height(if (compact) 3.dp else 5.dp))
                Text(
                    text = hint,
                    color = when {
                        err != null -> TvRed
                        focused -> TvBlue
                        else -> TvMuted
                    },
                    fontSize = if (compact) 11.5.sp else 12.sp,
                )
            }
        }
    }
}

@Composable
internal fun FloatingTopNotificationBanner(
    visible: Boolean,
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    isError: Boolean = true,
    durationMs: Long = 4500L,
    bannerKey: Int = 0,
) {
    var progressTarget by remember(bannerKey, visible) { mutableFloatStateOf(1f) }
    val progress by animateFloatAsState(
        targetValue = progressTarget,
        animationSpec = tween(durationMs.toInt(), easing = LinearEasing),
        label = "bannerCountdown",
    )

    LaunchedEffect(visible, bannerKey) {
        if (visible) {
            progressTarget = 1f
            delay(16)
            progressTarget = 0f
            delay(durationMs)
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(tween(240)) { -it } + fadeIn(tween(180)),
        exit = slideOutVertically(tween(200)) { -it } + fadeOut(tween(160)),
        modifier = modifier,
    ) {
        val accent = if (isError) TvRed else TvAmber
        val bg = if (isError) TvRedBg else TvAmberBg
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 640.dp)
                .background(bg, RoundedCornerShape(14.dp))
                .border(1.5.dp, accent.copy(alpha = 0.85f), RoundedCornerShape(14.dp))
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(26.dp)
                        .background(accent.copy(alpha = 0.2f), CircleShape)
                        .border(1.dp, accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("!", color = accent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Column(Modifier.weight(1f)) {
                    Text(title, color = TvWhite, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (subtitle.isNotBlank()) {
                        Text(subtitle, color = TvMuted, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                }
                StatusPill("Auto-hides", accent.copy(alpha = 0.16f), accent)
            }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(2.dp)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(accent, RoundedCornerShape(2.dp)),
                )
            }
        }
    }
}

@Composable
internal fun ConnectionAuthPromptCard(
    profileName: String,
    hostDisplay: String,
    initialUsername: String,
    initialSaveEnabled: Boolean,
    failedAttempts: Int,
    maxAttempts: Int,
    hasPhysicalKeyboard: Boolean,
    allowTempTvKeyboard: Boolean,
    onToggleTempTvKeyboard: () -> Unit,
    errorHint: String?,
    onRetryConnect: (username: String, password: String, saveEncrypted: Boolean) -> Unit,
    onBackHome: () -> Unit,
) {
    // Temp TV-keyboard bypass removed: IME stays suppressed whenever a physical keyboard is present.
    val suppressIme = hasPhysicalKeyboard
    var username by remember(initialUsername) { mutableStateOf(initialUsername) }
    var password by remember(failedAttempts) { mutableStateOf("") }
    var revealPassword by remember { mutableStateOf(false) }
    var saveEncrypted by remember { mutableStateOf(initialSaveEnabled) }
    var usernameError by remember { mutableStateOf<String?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }

    val userFocus = remember { FocusRequester() }
    val passFocus = remember { FocusRequester() }
    LaunchedEffect(failedAttempts) {
        if (username.isBlank()) userFocus.requestFocusAfterFrame() else passFocus.requestFocusAfterFrame()
    }

    val attemptNumber = (failedAttempts + 1).coerceAtMost(maxAttempts)
    val isFinalAttempt = attemptNumber >= maxAttempts && failedAttempts > 0

    fun submitCredentials() {
        when {
            username.isBlank() -> {
                usernameError = "Enter your computer username."
                passwordError = null
                userFocus.requestFocusSafely()
            }
            password.isEmpty() -> {
                passwordError = "Enter your sign-in password to try again."
                usernameError = null
                passFocus.requestFocusSafely()
            }
            else -> onRetryConnect(username.trim(), password, saveEncrypted)
        }
    }

    val spec = rememberTvUiSpec()

    Column(
        Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 740.dp)
            .heightIn(max = (spec.screenHeightDp - 16).dp)
            .padding(vertical = 8.dp)
            .verticalScroll(rememberScrollState())
            .background(Color(0xF00D1B2A), RoundedCornerShape(20.dp))
            .border(1.5.dp, GlassBorderSubtle, RoundedCornerShape(20.dp))
            .padding(horizontal = if (spec.compactWidth) 18.dp else 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Sign in to $profileName",
                color = TvWhite,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            // Calm 3-attempt dots + label
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(maxAttempts) { idx ->
                    val dotColor = when {
                        idx < failedAttempts -> TvAmber
                        idx == failedAttempts -> TvBlue
                        else -> TvOffTrack
                    }
                    Box(Modifier.size(8.dp).background(dotColor, CircleShape))
                }
            }
            StatusPill(
                text = when {
                    failedAttempts == 0 -> "SIGN IN"
                    isFinalAttempt -> "FINAL ATTEMPT ($attemptNumber/$maxAttempts)"
                    else -> "ATTEMPT $attemptNumber OF $maxAttempts"
                },
                bgColor = if (isFinalAttempt) TvAmberBg else TvElevated,
                textColor = if (isFinalAttempt) TvAmber else TvBlue,
            )
        }

        Text(
            text = when {
                isFinalAttempt ->
                    "Host: $hostDisplay · ${errorHint ?: "Previous sign-in did not succeed."} " +
                        "If this final attempt fails, TVComp returns safely to Home."
                failedAttempts > 0 ->
                    "Host: $hostDisplay · ${errorHint ?: "The username or password was not accepted."} " +
                        "Check your details and try again."
                else ->
                    "Host: $hostDisplay · Enter the username and password for this computer."
            },
            color = TvMuted,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )

        if (FormFactor.isTv) {
            InputModeCompactBar(
                hasPhysicalKeyboard = hasPhysicalKeyboard,
                allowTempTvKeyboard = allowTempTvKeyboard,
                onToggleTempTvKeyboard = onToggleTempTvKeyboard,
                compact = spec.compactHeight,
            )
        }

        TvGlowingField(
            label = "Computer Username",
            value = username,
            onValueChange = {
                username = it
                usernameError = null
            },
            placeholder = "e.g. student or DOMAIN\\username",
            focusRequester = userFocus,
            isError = usernameError != null,
            errorMessage = usernameError,
            imeAction = ImeAction.Next,
            onImeAction = { passFocus.requestFocusSafely() },
            suppressIme = suppressIme,
            compact = spec.compactHeight,
        )

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvGlowingField(
                label = "Password",
                value = password,
                onValueChange = {
                    password = it
                    passwordError = null
                },
                placeholder = "Enter sign-in password",
                modifier = Modifier.weight(1f),
                focusRequester = passFocus,
                secret = true,
                revealSecret = revealPassword,
                isError = passwordError != null,
                errorMessage = passwordError,
                imeAction = ImeAction.Done,
                onImeAction = { submitCredentials() },
                suppressIme = suppressIme,
                compact = spec.compactHeight,
            )
            TvButton(
                label = if (revealPassword) "Hide" else "Show",
                onClick = { revealPassword = !revealPassword },
                compact = spec.compactHeight,
            )
        }

        TvOnOffToggleCard(
            title = "Save password on this ${FormFactor.word} (encrypted)",
            description = if (saveEncrypted) {
                "Encrypted on this ${FormFactor.word} with Android Keystore AES-GCM."
            } else {
                "Session only — password will not be stored on this ${FormFactor.word}."
            },
            checked = saveEncrypted,
            statusText = if (saveEncrypted) "Saved locally" else "Session only",
            statusBg = if (saveEncrypted) TvGreenBg else TvOffTrack,
            statusColor = if (saveEncrypted) TvGreen else TvMuted,
            compact = spec.compactHeight,
            onToggle = { saveEncrypted = !saveEncrypted },
        )

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TvButton("Back to Home", onBackHome)
            Spacer(Modifier.width(12.dp))
            TvButton(
                label = "Connect →",
                onClick = { submitCredentials() },
                primary = true,
            )
        }
    }
}

data class CertificatePromptData(
    val host: String,
    val port: Long,
    val subject: String,
    val issuer: String,
    val fingerprint: String,
    val changed: Boolean,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CertificatePromptCard(
    data: CertificatePromptData,
    onCancel: () -> Unit,
    onTrustOnce: () -> Unit,
    onAlwaysTrust: () -> Unit,
) {
    val accent = if (data.changed) TvRed else TvAmber
    val badgeBg = if (data.changed) TvRedBg else TvAmberBg
    val initialFocus = remember { FocusRequester() }
    LaunchedEffect(data) { initialFocus.requestFocusAfterFrame() }

    val spec = rememberTvUiSpec()

    Column(
        Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 700.dp)
            .heightIn(max = (spec.screenHeightDp - 16).dp)
            .padding(vertical = 8.dp)
            .verticalScroll(rememberScrollState())
            .background(Color(0xF20D1B2A), RoundedCornerShape(20.dp))
            .border(1.5.dp, accent.copy(alpha = 0.75f), RoundedCornerShape(20.dp))
            .padding(if (spec.compactWidth) 18.dp else 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier
                    .size(32.dp)
                    .background(badgeBg, CircleShape)
                    .border(1.dp, accent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (data.changed) "!" else "?", color = accent, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (data.changed) "Computer identity changed" else "Verify computer identity",
                    color = TvWhite,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "${data.host}:${data.port}",
                    color = TvBlue,
                    fontSize = 13.sp,
                )
            }
            StatusPill(
                text = if (data.changed) "CHANGED CERTIFICATE" else "SECURITY CHECK",
                bgColor = badgeBg,
                textColor = accent,
            )
        }

        Text(
            text = if (data.changed) {
                "This computer's certificate does not match what was previously trusted on this ${FormFactor.word}. " +
                    "Only continue if you reinstalled or updated the remote computer."
            } else {
                "First time connecting to this computer. Confirm the certificate details below before trusting it."
            },
            color = TvMuted,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )

        Column(
            Modifier
                .fillMaxWidth()
                .background(Color(0xAA08111C), RoundedCornerShape(12.dp))
                .border(1.dp, GlassBorderSubtle, RoundedCornerShape(12.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (data.subject.isNotBlank()) {
                Text("Subject: ${data.subject}", color = TvWhite, fontSize = 12.sp)
            }
            if (data.issuer.isNotBlank()) {
                Text("Issuer: ${data.issuer}", color = TvMuted, fontSize = 12.sp)
            }
            Text("Fingerprint:", color = TvBlue, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(
                data.fingerprint.ifBlank { "Unavailable" },
                color = TvWhite,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                lineHeight = 16.sp,
            )
        }

        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TvButton("Cancel", onCancel, modifier = Modifier.focusRequester(initialFocus))
            TvButton("Trust once", onTrustOnce)
            TvButton("Always trust", onAlwaysTrust, primary = !data.changed)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Add / Edit computer wizard: 4 plain-language steps (Name, Address, Username, Password).
// The TV on-screen keyboard never appears here: a physical keyboard and mouse are required
// before this screen can be opened (see GearGateDialog) and fields always suppress the IME.
// ---------------------------------------------------------------------------------------------

/** Hides the IME without touching the window soft-input mode; a no-op when it is not shown. */
private fun awHideImeOnly(context: Context, view: View) {
    context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(view.windowToken, 0)
}

private class AwAddress(val host: String, val port: Int)

/** Parses "host", "host:port" or "[v6]:port". Returns null when it is not a usable address. */
private fun awParseAddress(raw: String): AwAddress? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    // Letters, digits and the few signs a host name or IP address can contain; nothing else reaches the engine.
    if (text.any { !it.isLetterOrDigit() && it !in ".-_:[]%" }) return null
    var host = text
    var port = 3389
    if (text.startsWith("[")) {
        val close = text.indexOf(']')
        if (close < 0) return null
        host = text.substring(0, close + 1)
        val rest = text.substring(close + 1)
        if (rest.isNotEmpty()) {
            if (!rest.startsWith(":")) return null
            port = rest.substring(1).toIntOrNull() ?: return null
        }
    } else if (text.count { it == ':' } == 1) {
        val idx = text.indexOf(':')
        host = text.substring(0, idx)
        port = text.substring(idx + 1).toIntOrNull() ?: return null
    }
    if (host.isEmpty() || host == "[]" || port !in 1..65535) return null
    return AwAddress(host, port)
}

private fun awAddressText(host: String, port: Int): String {
    val shown = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
    return if (port == 3389) host else "$shown:$port"
}

private fun awHasDomainOrEmail(typed: String): Boolean = typed.contains('\\') || typed.contains('@')

/** ".\name" for accounts created on the computer itself, unless the text already names a domain or email. */
private fun awStoredUsername(typed: String, local: Boolean): String {
    val t = typed.trim()
    return if (local && t.isNotEmpty() && !awHasDomainOrEmail(t)) ".\\$t" else t
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddEditComputerWizard(
    initial: Profile?,
    hasPhysicalKeyboard: Boolean,
    allowTempTvKeyboard: Boolean,
    onToggleTempTvKeyboard: () -> Unit,
    onCancel: () -> Unit,
    onSave: (Profile) -> Unit,
    inputBlocked: Boolean = false,
) {
    // Product rule: the TV on-screen keyboard never shows in this flow. The legacy
    // hasPhysicalKeyboard / allowTempTvKeyboard / onToggleTempTvKeyboard parameters are ignored.
    val suppressIme = FormFactor.isTv || hasPhysicalKeyboard

    val initialUser = initial?.username.orEmpty()
    val initialLocal = initial == null || initialUser.startsWith(".\\")

    var step by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var address by remember { mutableStateOf(initial?.let { awAddressText(it.host, it.port) } ?: "") }
    var localAccount by remember { mutableStateOf(initialLocal) }
    var userText by remember {
        mutableStateOf(if (initialUser.startsWith(".\\")) initialUser.substring(2) else initialUser)
    }
    var password by remember { mutableStateOf("") }
    var revealPassword by remember { mutableStateOf(false) }
    var savePassword by remember { mutableStateOf(initial?.saved ?: true) }
    var error by remember { mutableStateOf<String?>(null) }

    val nameFocus = remember { FocusRequester() }
    val addressFocus = remember { FocusRequester() }
    val userFocus = remember { FocusRequester() }
    val passFocus = remember { FocusRequester() }

    BackHandler(enabled = !inputBlocked) {
        if (step > 0) {
            error = null
            step--
        } else {
            onCancel()
        }
    }

    // Wizard-wide guard: whichever field is focused (including a brand-new field after a step
    // change), the TV on-screen keyboard is pushed back down. Cheap: a no-op while hidden.
    val guardContext = LocalContext.current
    val guardView = LocalView.current
    LaunchedEffect(suppressIme) {
        if (!suppressIme) return@LaunchedEffect
        hideSoftKeyboardNow(guardContext, guardView)
        while (true) {
            awHideImeOnly(guardContext, guardView)
            delay(150)
        }
    }
    LaunchedEffect(step) {
        if (!suppressIme) return@LaunchedEffect
        repeat(12) {
            hideSoftKeyboardNow(guardContext, guardView)
            delay(80)
        }
    }

    LaunchedEffect(step, inputBlocked) {
        if (!inputBlocked) {
            when (step) {
                0 -> nameFocus.requestFocusAfterFrame()
                1 -> addressFocus.requestFocusAfterFrame()
                2 -> userFocus.requestFocusAfterFrame()
                else -> passFocus.requestFocusAfterFrame()
            }
        }
    }

    // A saved password belongs to one computer and account. Editing either must not carry it over,
    // or anyone at the TV could point it at their own machine and receive it.
    fun keepsSavedPassword(): Boolean {
        val parsed = awParseAddress(address) ?: return false
        return SavedPassword.stillApplies(initial, parsed.host, parsed.port, awStoredUsername(userText, localAccount))
    }

    fun validateStep(n: Int): String? = when (n) {
        0 -> if (name.isBlank()) "Give it a name first. Try Study PC." else null
        1 -> when {
            address.isBlank() -> "Type the computer\u2019s address."
            awParseAddress(address) == null -> "That does not look like an address. Try 192.168.1.20"
            else -> null
        }
        2 -> if (userText.isBlank()) "Type the username you use on that computer." else null
        else -> if (password.isEmpty() && !(savePassword && keepsSavedPassword())) {
            if (initial?.saved == true && savePassword) {
                "The address or username changed. Type the password again."
            } else {
                "Type the password for that computer."
            }
        } else {
            null
        }
    }

    fun saveProfile() {
        val parsed = awParseAddress(address) ?: return
        val profileId = initial?.id ?: java.util.UUID.randomUUID().toString()
        val vaultFailed = savePassword && password.isNotEmpty() &&
            !CredentialVault.tryPut(id = profileId, secret = password)
        if (vaultFailed) {
            android.widget.Toast.makeText(
                guardContext,
                "This ${FormFactor.word} could not save the password. You will be asked for it when you connect.",
                android.widget.Toast.LENGTH_LONG,
            ).show()
        }
        val profile = Profile(
            id = profileId,
            name = name.trim().ifBlank { parsed.host },
            host = parsed.host,
            port = parsed.port,
            username = awStoredUsername(userText, localAccount),
            saved = savePassword && !vaultFailed,
        )
        if (!profile.saved) {
            CredentialVault.remove(profile.id)
        }
        password = ""
        onSave(profile)
    }

    fun goNext() {
        val problem = validateStep(step)
        if (problem != null) {
            error = problem
            return
        }
        error = null
        if (step < 3) step++ else saveProfile()
    }

    fun goBack() {
        error = null
        if (step > 0) step-- else onCancel()
    }

    val spec = rememberTvUiSpec()
    val showLocalPrefix = localAccount && !awHasDomainOrEmail(userText)
    val shownUser = (if (showLocalPrefix) ".\\" else "") + userText.trim()

    Box(Modifier.fillMaxSize()) {
        UxBackground()
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = spec.screenH, vertical = spec.screenV),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (initial == null) "Add a computer" else "Edit computer",
                    color = TvMuted,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Step ${step + 1} of 4",
                    color = UxVolt,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            StepBar(current = step + 1, total = 4)
            AwSummaryChips(
                buildList {
                    if (step > 0 && name.isNotBlank()) add(name.trim())
                    if (step > 1 && address.isNotBlank()) add(address.trim())
                    if (step > 2) add(shownUser)
                },
            )

            TwoPane(
                modifier = Modifier.weight(1f),
                gap = if (spec.compactWidth) 18.dp else 28.dp,
                firstWeight = 1.15f,
                secondWeight = 1f,
                spacing = 12.dp,
                secondFrame = Modifier
                    .background(Color(0x99000000), RoundedCornerShape(20.dp))
                    .border(1.dp, GlassBorderSubtle, RoundedCornerShape(20.dp)),
                secondPadding = Modifier.padding(20.dp),
                first = {
                    when (step) {
                        0 -> {
                            AwTitle("What should we ", "call", " this computer?")
                            AwSubtitle("Pick a name you will recognise.")
                            TvGlowingField(
                                label = "Computer name",
                                value = name,
                                onValueChange = {
                                    name = it
                                    error = null
                                },
                                placeholder = "Study PC",
                                focusRequester = nameFocus,
                                isError = error != null,
                                errorMessage = error,
                                imeAction = ImeAction.Next,
                                onImeAction = { goNext() },
                                suppressIme = suppressIme,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf("Study PC", "Home PC", "Dad\u2019s laptop").forEach { preset ->
                                    TvButton(
                                        label = preset,
                                        onClick = {
                                            name = preset
                                            error = null
                                        },
                                        selected = name == preset,
                                        compact = true,
                                    )
                                }
                            }
                        }

                        1 -> {
                            AwTitle("What is its ", "address?", "")
                            AwSubtitle(
                                "A number like 192.168.1.20, or a name like study-pc. " +
                                    "It must be on the same Wi-Fi or network as this ${FormFactor.word}.",
                            )
                            TvGlowingField(
                                label = "Address",
                                value = address,
                                onValueChange = {
                                    address = it
                                    error = null
                                },
                                placeholder = "192.168.1.20",
                                focusRequester = addressFocus,
                                isError = error != null,
                                errorMessage = error,
                                imeAction = ImeAction.Next,
                                onImeAction = { goNext() },
                                suppressIme = suppressIme,
                            )
                        }

                        2 -> {
                            AwTitle("Which ", "username", " do you sign in with?")
                            AwSubtitle("Type it exactly as you do on that computer.")
                            TvGlowingField(
                                label = "Username",
                                value = userText,
                                onValueChange = {
                                    userText = it
                                    error = null
                                },
                                placeholder = "username",
                                focusRequester = userFocus,
                                isError = error != null,
                                errorMessage = error,
                                imeAction = ImeAction.Next,
                                onImeAction = { goNext() },
                                suppressIme = suppressIme,
                                prefix = if (showLocalPrefix) ".\\" else null,
                            )
                            TvOnOffToggleCard(
                                title = "Account made on that computer",
                                description = "Adds .\\ for you. Turn off if you sign in with a Microsoft email.",
                                checked = localAccount,
                                statusText = if (localAccount) "On" else "Off",
                                statusBg = if (localAccount) TvGreenBg else TvOffTrack,
                                statusColor = if (localAccount) TvGreen else TvMuted,
                                compact = true,
                                onToggle = { localAccount = !localAccount },
                            )
                        }

                        else -> {
                            AwTitle("Now the ", "password.", "")
                            AwSubtitle("The one you type when you start that computer.")
                            TvGlowingField(
                                label = "Password",
                                value = password,
                                onValueChange = {
                                    password = it
                                    error = null
                                },
                                placeholder = if (initial?.saved == true) {
                                    "Leave blank to keep the saved password"
                                } else {
                                    "password"
                                },
                                focusRequester = passFocus,
                                secret = true,
                                revealSecret = revealPassword,
                                isError = error != null,
                                errorMessage = error,
                                imeAction = ImeAction.Done,
                                onImeAction = { goNext() },
                                suppressIme = suppressIme,
                            )
                            Row {
                                TvButton(
                                    label = if (revealPassword) "Hide password" else "Show password",
                                    onClick = { revealPassword = !revealPassword },
                                    compact = true,
                                )
                            }
                            TvOnOffToggleCard(
                                title = "Save password on this ${FormFactor.word}",
                                description = "Stored encrypted, on this ${FormFactor.word} only. Turn off on a shared ${FormFactor.word}.",
                                checked = savePassword,
                                statusText = if (savePassword) "Saved" else "Ask each time",
                                statusBg = if (savePassword) TvGreenBg else TvOffTrack,
                                statusColor = if (savePassword) TvGreen else TvMuted,
                                compact = true,
                                onToggle = { savePassword = !savePassword },
                            )
                        }
                    }
                },
                // Right-hand helper panel
                second = {
                    when (step) {
                        0 -> AwPreview("It will appear on Home as", name.trim().ifBlank { "Study PC" })
                        1 -> {
                            AwCommandPromptMock()
                            AwNote("1", "Press Windows + R")
                            AwNote("2", "Type cmd and press Enter")
                            AwNote("3", "Type ipconfig and press Enter")
                            AwNote("4", "Copy the IPv4 Address")
                        }
                        2 -> {
                            AwPreview("It will sign in as", shownUser.ifBlank { "username" })
                            AwNote(".\\", "means \u201can account on that computer itself\u201d")
                            AwNote("@", "a Microsoft account uses your email instead")
                        }
                        else -> {
                            Column(
                                Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                UxGlyph(UxGlyphKind.Lock, UxVolt, Modifier.size(72.dp))
                                Text(
                                    "Your password never leaves the ${FormFactor.word} except to sign in to the computer you chose.",
                                    color = TvWhite,
                                    fontSize = 18.sp,
                                    lineHeight = 24.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                Text(
                                    "That is how Remote Desktop works. We never send it anywhere else.",
                                    color = TvMuted,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                )
                            }
                        }
                    }
                },
            )

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (suppressIme) "Press Enter on your keyboard to continue" else "",
                    color = TvMuted,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                )
                TvButton(
                    label = if (step == 0) "Cancel" else "Back",
                    onClick = { goBack() },
                    compact = spec.compactHeight,
                )
                Spacer(Modifier.width(10.dp))
                TvButton(
                    label = if (step == 3) "Connect" else "Next",
                    onClick = { goNext() },
                    primary = true,
                    compact = spec.compactHeight,
                )
            }
        }
    }
}

@Composable
private fun AwTitle(before: String, emphasis: String, after: String) {
    val spec = rememberTvUiSpec()
    val titleSize = spec.headingSp(30f)
    Text(
        text = buildAnnotatedString {
            append(before)
            withStyle(SpanStyle(color = UxVolt)) { append(emphasis) }
            append(after)
        },
        color = TvWhite,
        fontSize = titleSize,
        lineHeight = titleSize * 1.15f,
        fontWeight = FontWeight.ExtraBold,
    )
}

@Composable
private fun AwSubtitle(text: String) {
    Text(text, color = TvMuted, fontSize = 16.sp, lineHeight = 22.sp)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AwSummaryChips(items: List<String>) {
    if (items.isEmpty()) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items.forEach { item ->
            Text(
                text = item,
                color = TvWhite,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .background(TvElevated, RoundedCornerShape(50))
                    .border(1.dp, GlassBorderSubtle, RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun AwPreview(caption: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(caption, color = TvMuted, fontSize = 14.sp)
        Text(value, color = UxVolt, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun AwNote(badge: String, text: String) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(34.dp)
                .background(UxVolt.copy(alpha = 0.16f), CircleShape)
                .border(1.dp, UxVolt, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(badge, color = UxVolt, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        }
        Text(text, color = TvWhite, fontSize = 16.sp, lineHeight = 22.sp, modifier = Modifier.weight(1f))
    }
}

/** A drawn Command Prompt window showing where the IPv4 address is on the other computer. */
@Composable
private fun AwCommandPromptMock() {
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .background(Color(0xFF0C0C0C), shape)
            .border(1.dp, GlassBorderSubtle, shape),
    ) {
        Text(
            "On your computer: Command Prompt",
            color = TvMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .fillMaxWidth()
                .background(TvElevated, RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
        Text(
            text = buildAnnotatedString {
                append("C:\\> ipconfig\n\nWireless LAN adapter Wi-Fi:\n  IPv4 Address . . : ")
                withStyle(SpanStyle(color = Color(0xFF07070B), background = UxVolt)) { append("192.168.1.20") }
                append("\n  Subnet Mask  . . : 255.255.255.0")
            },
            color = Color(0xFFCCCCCC),
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WizardStepIndicator(currentStep: Int) {
    val labels = listOf("1. Name", "2. Address", "3. Sign in")
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        labels.forEachIndexed { idx, label ->
            val isActive = idx == currentStep
            val isDone = idx < currentStep
            val bg = when {
                isActive -> TvElevated
                isDone -> TvGreenBg
                else -> TvPanel
            }
            val fg = when {
                isActive -> TvBlue
                isDone -> TvGreen
                else -> TvMuted
            }
            val borderCol = when {
                isActive -> TvSkyFocus
                isDone -> TvGreen.copy(alpha = 0.6f)
                else -> GlassBorderSubtle
            }
            Text(
                text = if (isDone) "✓ $label" else label,
                color = fg,
                fontSize = 12.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier
                    .background(bg, RoundedCornerShape(50))
                    .border(1.dp, borderCol, RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, active: Boolean) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(
                if (active) GlassSurfaceElevated else Color(0x990A1420),
                RoundedCornerShape(12.dp),
            )
            .border(
                1.dp,
                if (active) TvSkyFocus else Color(0x337DD3FC),
                RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(label, color = if (active) TvBlue else TvMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(3.dp))
        Text(value, color = TvWhite, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}
