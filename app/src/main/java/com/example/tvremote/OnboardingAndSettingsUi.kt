package com.example.tvremote

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.graphicsLayer
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

@Composable
internal fun TvButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    accentGreen: Boolean = false,
    selected: Boolean = false,
    enabled: Boolean = true,
    compact: Boolean = false,
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }

    val fillColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color(0x88162333)
            pressed && accentGreen -> Color(0xFF4ADE80)
            pressed && primary -> Color(0xFF38BDF8)
            pressed -> TvElevated
            focused && accentGreen -> Color(0xFF86EFAC)
            focused -> TvSkyFocus
            accentGreen -> TvGreen
            primary -> TvBlue
            selected -> TvElevated
            else -> TvPanel
        },
        animationSpec = tween(150),
        label = "btnFill",
    )
    val textColor = when {
        !enabled -> TvMuted.copy(alpha = 0.55f)
        primary || accentGreen || focused -> Color(0xFF07131D)
        selected -> TvBlue
        else -> TvWhite
    }
    val borderStroke = when {
        !enabled -> BorderStroke(1.dp, Color(0x287DD3FC))
        focused -> BorderStroke(1.5.dp, TvWhite)
        selected -> BorderStroke(1.5.dp, TvSkyFocus)
        else -> BorderStroke(1.dp, GlassBorderSubtle)
    }

    Surface(
        onClick = {
            TvUiSoundEffects.playSelectPop(context)
            onClick()
        },
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier
            .tvFocusGlow(
                focused = focused,
                cornerRadius = if (compact) 10.dp else 12.dp,
                popScale = if (compact) 1.03f else 1.035f,
                glowSpread = if (compact) 5.dp else 7.dp,
                selected = selected,
                disabled = !enabled,
            )
            .onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(if (compact) 10.dp else 12.dp),
        color = fillColor,
        border = borderStroke,
    ) {
        Text(
            label,
            color = textColor,
            fontSize = if (compact) 13.sp else 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (FormFactor.isTv) null else androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(
                horizontal = if (compact) 14.dp else 18.dp,
                vertical = if (compact) 8.dp else 11.dp,
            ),
        )
    }
}

@Composable
internal fun StatusPill(
    text: String,
    bgColor: Color,
    textColor: Color,
) {
    Text(
        text = text,
        color = textColor,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .background(bgColor, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
internal fun OnOffPill(checked: Boolean) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) TvGreenBg else TvOffTrack,
        animationSpec = tween(200),
        label = "pillTrack",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) TvGreen else Color(0xFF4B6478),
        animationSpec = tween(200),
        label = "pillBorder",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) TvGreen else Color(0xFFCBD5E1),
        animationSpec = tween(200),
        label = "pillThumb",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 58.dp else 4.dp,
        animationSpec = tween(200, easing = EaseInOutCubic),
        label = "pillOffset",
    )

    Box(
        modifier = Modifier
            .width(92.dp)
            .height(38.dp)
            .clip(RoundedCornerShape(50))
            .background(trackColor)
            .border(1.5.dp, borderColor, RoundedCornerShape(50)),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "ON",
                color = if (checked) TvGreen else Color.Transparent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "OFF",
                color = if (!checked) Color(0xFFE2E8F0) else Color.Transparent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Box(
            Modifier
                .offset { IntOffset(thumbOffset.roundToPx(), 0) }
                .size(28.dp)
                .background(thumbColor, CircleShape),
        )
    }
}

@Composable
internal fun TvOnOffToggleCard(
    title: String,
    description: String,
    checked: Boolean,
    statusText: String? = null,
    statusBg: Color = TvElevated,
    statusColor: Color = TvBlue,
    enabled: Boolean = true,
    compact: Boolean = false,
    focusRequester: FocusRequester? = null,
    onToggle: () -> Unit,
    helperContent: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }

    val borderColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color(0x227DD3FC)
            focused -> Color.Transparent
            else -> GlassBorderSubtle
        },
        animationSpec = tween(150),
        label = "cardBorder",
    )
    val surfaceColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color(0x990B1522)
            pressed -> Color(0xFF1F3E5B)
            focused -> TvElevated
            else -> Color.Transparent
        },
        animationSpec = tween(150),
        label = "cardFill",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusGlow(
                focused = focused,
                cornerRadius = 16.dp,
                popScale = 1.02f,
                glowSpread = 7.dp,
                disabled = !enabled,
            )
            .background(TvPanel, RoundedCornerShape(16.dp))
            .border(
                width = 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(16.dp),
            ),
    ) {
        Surface(
            onClick = {
                TvUiSoundEffects.playSelectPop(context)
                onToggle()
            },
            enabled = enabled,
            interactionSource = interactionSource,
            modifier = Modifier
                .fillMaxWidth()
                .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
                .onFocusChanged { focused = it.isFocused }
                .semantics { role = Role.Switch },
            shape = RoundedCornerShape(16.dp),
            color = surfaceColor,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (compact) 14.dp else 18.dp, vertical = if (compact) 7.dp else 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            title,
                            color = if (enabled) TvWhite else TvMuted,
                            fontSize = if (compact) 15.5.sp else 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (statusText != null) {
                            StatusPill(statusText, statusBg, statusColor)
                        }
                    }
                    Spacer(Modifier.height(if (compact) 2.dp else 5.dp))
                    Text(
                        description,
                        color = TvMuted,
                        fontSize = if (compact) 12.sp else 13.sp,
                        lineHeight = if (compact) 16.sp else 18.sp,
                    )
                }
                OnOffPill(checked = checked)
            }
        }
        if (helperContent != null) {
            Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp)) {
                helperContent()
            }
        }
    }
}

internal enum class TvCompGoal(
    val title: String,
    val subtitle: String,
    val tailoredTip: String,
) {
    STUDY_CODING(
        title = "Coding, Study & Projects",
        subtitle = "Write code, run IDEs, and review notes comfortably on the TV.",
        tailoredTip = "Tip: Connect a USB or Bluetooth keyboard and enable Special Computer Keys for shortcuts.",
    ),
    WORK_BROWSER(
        title = "Everyday Work & Browsing",
        subtitle = "Use desktop browsers, docs, and tools from the living room.",
        tailoredTip = "Tip: A wireless mouse makes scrolling and clicking effortless on a big screen.",
    ),
    LAB_ACCESS(
        title = "Home, Hostel or Lab Computer",
        subtitle = "Reach an existing Windows or Linux machine over your local network.",
        tailoredTip = "Tip: Enable Remote Desktop on your computer and stay on the same Wi-Fi or LAN.",
    ),
}

internal object WelcomeOnboardingLogic {
    fun botProgressFraction(page: Int, introBeat: Int): Float = when (page) {
        0 -> if (introBeat == 0) 0.12f else 0.25f
        1 -> 0.50f
        2 -> 0.78f
        else -> 1.0f
    }

    fun visibleCharCount(totalChars: Int, progress: Float): Int {
        if (totalChars <= 0) return 0
        return (totalChars * progress.coerceIn(0f, 1f)).toInt().coerceIn(0, totalChars)
    }

    fun buildHighlightedPhrase(
        prefix: String,
        highlight: String,
        suffix: String,
        visibleChars: Int,
        highlightColor: Color,
    ): AnnotatedString {
        val full = prefix + highlight + suffix
        val shown = full.take(visibleChars.coerceIn(0, full.length))
        val hStart = prefix.length
        val hEnd = prefix.length + highlight.length
        return buildAnnotatedString {
            shown.forEachIndexed { index, ch ->
                if (index in hStart until hEnd) {
                    withStyle(SpanStyle(color = highlightColor, fontWeight = FontWeight.Bold)) {
                        append(ch)
                    }
                } else {
                    append(ch)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WelcomeOnboardingScreen(
    context: Context,
    refreshTick: Int,
    incompleteA11yAttempt: Boolean,
    onClearIncompleteAttempt: () -> Unit,
    onFinish: () -> Unit,
    onAddComputer: (() -> Unit)? = null,
) {
    var page by remember { mutableIntStateOf(0) }
    val primaryFocus = remember { FocusRequester() }
    val lastPage = 5
    // Live device check: re-evaluated whenever the caller bumps refreshTick (same mechanism as before).
    val gear = DeviceClassifier.hasReadyKeyboardAndMouse(context)
    val bothReady = gear.first && gear.second
    // Special keys status: recomputed on refreshTick and on every ON_RESUME (system switch changes while paused).
    var specialTick by remember { mutableIntStateOf(0) }
    val specialOn = remember(specialTick, refreshTick) { KeyboardCaptureService.isSpecialKeysActive(context) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) specialTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var showSpecialKeysDisclosure by remember { mutableStateOf(false) }
    val openSettingsFocus = remember { FocusRequester() }
    val inf = rememberInfiniteTransition(label = "wgLoop")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wgPhase",
    )
    BackHandler(enabled = page > 0) { page-- }
    // On a very first launch the window may not have focus yet when this runs, so a single
    // attempt can silently fail and leave nothing focused (the first OK press then lands on
    // 'Skip guide'). Retry for a short while and again whenever the window gains focus.
    val wgWindowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(page, wgWindowFocused) {
        repeat(6) {
            primaryFocus.requestFocusAfterFrame()
            delay(100)
        }
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen },
    ) {
        UxBackground(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = 30.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(UxVolt),
                    contentAlignment = Alignment.Center,
                ) {
                    UxGlyph(UxGlyphKind.Tv, TvInk, Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text("TVComp", color = TvWhite, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.width(28.dp))
                StepBar(current = page + 1, total = 6, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(28.dp))
                Text("Step ${page + 1} of 6", color = TvMuted, fontSize = 14.sp)
            }
            Spacer(Modifier.height(24.dp))
            AnimatedContent(
                targetState = page,
                modifier = Modifier.fillMaxWidth().weight(1f),
                transitionSpec = {
                    (fadeIn(animationSpec = tween(250)) + slideInHorizontally(animationSpec = tween(250)) { it / 10 }) togetherWith
                        fadeOut(animationSpec = tween(200))
                },
                label = "wgPage",
            ) { p ->
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(0.55f).verticalScroll(rememberScrollState()).padding(end = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        WgPageText(page = p, bothReady = bothReady, gear = gear, specialOn = specialOn)
                    }
                    Box(Modifier.weight(0.45f), contentAlignment = Alignment.Center) {
                        WgStage(page = p, phase = phase, bothReady = bothReady, specialOn = specialOn, gear = gear)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (page < lastPage) {
                    TvButton(label = "Skip guide", onClick = onFinish)
                }
                Spacer(Modifier.weight(1f))
                if (page > 0) {
                    TvButton(label = "Back", onClick = { page-- })
                    Spacer(Modifier.width(18.dp))
                }
                val primaryLabel = when {
                    page == lastPage -> "Add my computer"
                    page == 2 -> "I understand"
                    page == 3 && !specialOn -> "Enable special keys"
                    else -> "Continue"
                }
                TvButton(
                    label = primaryLabel,
                    onClick = {
                        if (page == 3 && !specialOn) {
                            // Same enable flow as the Keyboard & Keys toggle.
                            onClearIncompleteAttempt()
                            if (KeyboardCaptureService.isServiceEnabledInSystem(context)) {
                                KeyboardCaptureService.setEnabled(context, true)
                                specialTick++
                            } else {
                                showSpecialKeysDisclosure = true
                            }
                        } else if (page < lastPage) {
                            page++
                        } else if (onAddComputer != null) {
                            onAddComputer()
                        } else {
                            onFinish()
                        }
                    },
                    modifier = Modifier.focusRequester(primaryFocus),
                    primary = true,
                )
            }
        }
        if (showSpecialKeysDisclosure) {
            LaunchedEffect(Unit) { openSettingsFocus.requestFocusAfterFrame() }
            Dialog(
                onDismissRequest = { showSpecialKeysDisclosure = false },
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth(0.92f)
                        .widthIn(max = 640.dp)
                        .verticalScroll(rememberScrollState())
                        .background(Color(0xF20D1B2A), RoundedCornerShape(18.dp))
                        .border(1.5.dp, TvSkyFocus, RoundedCornerShape(18.dp))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "Allow Special Computer Keys in ${FormFactor.word} Settings?",
                        color = TvWhite,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "When you open ${FormFactor.word} Settings, find \"TVComp keyboard capture\" and turn it ON, then press Back to return here.",
                        color = TvWhite,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                    )
                    Text(
                        "Privacy promise: TVComp uses ${FormFactor.word} Accessibility only to pass hardware keyboard keys to your computer while a session is on screen. It never reads your screen or saves typing/passwords.",
                        color = TvBlue,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TvButton("Cancel", { showSpecialKeysDisclosure = false })
                        Spacer(Modifier.width(12.dp))
                        TvButton(
                            "Open ${FormFactor.word} Settings →",
                            {
                                showSpecialKeysDisclosure = false
                                KeyboardCaptureService.setAwaitingSystemEnable(context, true)
                                KeyboardCaptureService.openAccessibilitySettings(context)
                            },
                            modifier = Modifier.focusRequester(openSettingsFocus),
                            primary = true,
                        )
                    }
                }
            }
        }
    }
}

private fun wgHighlighted(text: String, highlight: String): AnnotatedString = buildAnnotatedString {
    val start = text.indexOf(highlight)
    if (start < 0 || highlight.isEmpty()) {
        append(text)
    } else {
        append(text.substring(0, start))
        withStyle(SpanStyle(color = UxVolt)) { append(highlight) }
        append(text.substring(start + highlight.length))
    }
}

@Composable
private fun WgTitle(text: AnnotatedString) {
    Text(
        text,
        color = TvWhite,
        fontSize = 38.sp,
        lineHeight = 44.sp,
        fontWeight = FontWeight.ExtraBold,
    )
}

@Composable
private fun DsMutedNote(text: String) {
    Text(text, color = TvMuted, fontSize = 14.sp, lineHeight = 20.sp)
}

@Composable
private fun WgBody(text: String) {
    Text(text, color = TvMuted, fontSize = 18.sp, lineHeight = 26.sp)
}

@Composable
private fun WgPageText(page: Int, bothReady: Boolean, gear: Pair<Boolean, Boolean>, specialOn: Boolean) {
    when (page) {
        0 -> {
            WgTitle(wgHighlighted("Your PC, on your TV.", "your TV."))
            WgBody("Use a computer you already own, from the sofa, on the big screen.")
        }
        1 -> {
            WgTitle(AnnotatedString("How it works"))
            WgBody("TVComp shows your computer's screen on the TV. What you type and click goes straight to your computer.")
            DsMutedNote("Best for typing and everyday apps, not for video or games.")
        }
        2 -> {
            if (bothReady) {
                WgTitle(wgHighlighted("Keyboard and mouse found.", "found."))
                WgBody("You are ready to use a computer from this ${FormFactor.word}.")
            } else {
                WgTitle(wgHighlighted("You need a keyboard and a mouse.", "and"))
                WgBody("USB or Bluetooth both work. The TV remote cannot replace them.")
                RequiredNotice("Required. TVComp will not connect to a computer until both are attached.")
            }
            WgGearRows(gear)
            DsMutedNote(
                "Using a wireless keyboard? TVComp can only see its USB receiver. " +
                    "If keys do nothing, switch the keyboard on or change its battery.",
            )
        }
        3 -> {
            WgTitle(wgHighlighted("Make every key work.", "work"))
            WgBody("The TV normally grabs keys like Windows, Alt+Tab and Esc. Special keys makes them go to your computer instead.")
            WgStatusChip(label = "Special keys", on = specialOn)
            if (!specialOn) {
                RequiredNotice("Required. TVComp needs Special keys so every key reaches your computer.")
            }
            Text(
                "Used only while a computer session is open.",
                color = TvMuted,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        }
        4 -> {
            WgTitle(wgHighlighted("Keep these three things ready.", "three things"))
            WgBody("Ask whoever looks after the computer if you are not sure.")
            WgNumberedRow("1", "Its address, like 192.168.1.20")
            WgNumberedRow("2", "A name you will remember, like Study PC")
            WgNumberedRow("3", "Its username and password")
        }
        else -> {
            WgTitle(wgHighlighted("You are ready.", "ready."))
            WgBody("Add your computer next. Keep the keyboard and mouse connected, and press Back on the TV remote to leave a session.")
            WgGearRows(gear, specialActive = specialOn)
        }
    }
}

@Composable
private fun WgStatusChip(label: String, on: Boolean) {
    val accent = if (on) UxMint else UxCoral
    Row(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(TvElevated)
            .border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = TvWhite, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(16.dp))
        Box(Modifier.size(10.dp).clip(CircleShape).background(accent))
        Spacer(Modifier.width(8.dp))
        Text(if (on) "On" else "Off", color = accent, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun WgGhostButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, if (focused) TvWhite else Color.Transparent, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(label, color = if (focused) TvWhite else TvMuted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun WgKeyPill(label: String, lit: Boolean, on: Boolean) {
    val bg = when {
        on -> UxMint
        lit -> UxVolt
        else -> TvElevated
    }
    val fg = if (on || lit) TvInk else TvWhite
    Row(
        Modifier
            .clip(RoundedCornerShape(50.dp))
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = fg, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        if (on) {
            Spacer(Modifier.width(6.dp))
            UxGlyph(UxGlyphKind.Check, TvInk, Modifier.size(14.dp))
        }
    }
}

@Composable
private fun WgGearRows(gear: Pair<Boolean, Boolean>, specialActive: Boolean? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GearChip(kind = GearKind.Keyboard, connected = gear.first, modifier = Modifier.fillMaxWidth())
        GearChip(kind = GearKind.Mouse, connected = gear.second, modifier = Modifier.fillMaxWidth())
        if (specialActive != null) {
            WgSpecialKeysRow(active = specialActive)
        }
    }
}

@Composable
private fun WgSpecialKeysRow(active: Boolean) {
    val shape = RoundedCornerShape(14.dp)
    val statusColor = if (active) UxMint else UxCoral
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(TvElevated, shape)
            .border(1.dp, if (active) UxMint else GlassBorderSubtle, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UxGlyph(UxGlyphKind.Keyboard, TvWhite, Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Text("Special keys", color = TvWhite, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(16.dp))
        Box(Modifier.size(10.dp).background(statusColor, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(if (active) "On" else "Waiting", color = statusColor, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun WgSpecialKeysStatusCard(
    active: Boolean,
    onEnable: () -> Unit,
    enableFocus: FocusRequester,
) {
    val shape = RoundedCornerShape(16.dp)
    val statusColor = if (active) TvGreen else UxCoral
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(TvPanel, shape)
            .border(1.5.dp, statusColor.copy(alpha = 0.7f), shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Special keys",
                color = TvWhite,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Box(Modifier.size(10.dp).background(statusColor, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(
                if (active) "On" else "Off, required",
                color = statusColor,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
        if (active) {
            Text(
                "Windows key, Alt+Tab, Esc and F-keys go to your computer.",
                color = TvMuted,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        } else {
            Text(
                "TVComp needs Special keys so every key reaches your computer.",
                color = TvMuted,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            TvButton(
                label = "Enable special keys",
                onClick = onEnable,
                modifier = Modifier.focusRequester(enableFocus),
                primary = true,
            )
        }
    }
}

@Composable
private fun WgNumberedRow(number: String, text: String) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(TvElevated)
            .border(1.dp, GlassBorderSubtle, RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(UxVolt), contentAlignment = Alignment.Center) {
            Text(number, color = TvInk, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.width(14.dp))
        Text(text, color = TvWhite, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun WgTickRow(label: String, amount: Float) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(TvElevated)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = TvWhite, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        UxGlyph(UxGlyphKind.Check, UxVolt, Modifier.size(20.dp).alpha(amount))
    }
}

private fun wgTickAmount(phase: Float, index: Int): Float =
    ((phase - 0.1f - index * 0.22f) / 0.08f).coerceIn(0f, 1f)

@Composable
private fun WgStage(page: Int, phase: Float, bothReady: Boolean, specialOn: Boolean, gear: Pair<Boolean, Boolean>) {
    val wave = sin(phase * 2.0 * PI).toFloat()
    val wave2 = cos(phase * 2.0 * PI).toFloat()
    BoxWithConstraints(
        Modifier
            .widthIn(max = 260.dp)
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(20.dp))
            .background(TvPanel)
            .border(1.dp, GlassBorderSubtle, RoundedCornerShape(20.dp)),
    ) {
        val side = maxWidth
        Canvas(Modifier.fillMaxSize()) {
            when (page) {
                0 -> WgDrawTv(phase)
                1 -> WgDrawFlow(phase)
                2 -> WgDrawRing(phase, bothReady)
                3 -> WgDrawSpecialLine(phase, specialOn)
                5 -> WgDrawPulse(phase)
                else -> Unit
            }
        }
        when (page) {
            1 -> {
                UxGlyph(UxGlyphKind.Tv, UxCyan, Modifier.offset(x = side * 0.12f, y = side * 0.4f).size(side * 0.2f))
                UxGlyph(UxGlyphKind.Keyboard, UxVolt, Modifier.offset(x = side * 0.26f, y = side * (0.16f + 0.02f * wave)).size(side * 0.2f))
                UxGlyph(UxGlyphKind.Mouse, UxVolt, Modifier.offset(x = side * 0.5f, y = side * (0.16f - 0.02f * wave2)).size(side * 0.2f))
            }
            2 -> {
                UxGlyph(UxGlyphKind.Keyboard, TvWhite, Modifier.offset(x = side * 0.14f, y = side * 0.28f).size(side * 0.24f))
                UxGlyph(UxGlyphKind.Mouse, TvWhite, Modifier.offset(x = side * 0.56f, y = side * 0.26f).size(side * 0.22f))
                if (bothReady) {
                    Box(
                        Modifier.offset(x = side * 0.7f, y = side * 0.08f).size(side * 0.2f).clip(CircleShape).background(UxMint),
                        contentAlignment = Alignment.Center,
                    ) {
                        UxGlyph(UxGlyphKind.Check, TvInk, Modifier.size(side * 0.11f))
                    }
                } else {
                    Text(
                        "Looking for devices...",
                        color = UxCoral,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
                    )
                }
            }
            3 -> {
                UxGlyph(UxGlyphKind.Keyboard, TvWhite, Modifier.offset(x = side * 0.06f, y = side * 0.12f).size(side * 0.36f))
                val litIndex = (phase * 3f).toInt().coerceIn(0, 2)
                Column(
                    Modifier.offset(x = side * 0.06f, y = side * 0.54f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WgKeyPill(label = "Win", lit = litIndex == 0, on = specialOn)
                    WgKeyPill(label = "Alt+Tab", lit = litIndex == 1, on = specialOn)
                    WgKeyPill(label = "Esc", lit = litIndex == 2, on = specialOn)
                }
            }
            4 -> {
                Column(
                    Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = side * 0.12f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    WgTickRow("Address", wgTickAmount(phase, 0))
                    WgTickRow("Name", wgTickAmount(phase, 1))
                    WgTickRow("Sign-in", wgTickAmount(phase, 2))
                }
            }
            5 -> {
                UxGlyph(UxGlyphKind.Check, TvInk, Modifier.align(Alignment.Center).size(side * 0.2f))
            }
            else -> Unit
        }
    }
}

private fun DrawScope.WgDrawTv(phase: Float) {
    val w = size.width
    val h = size.height
    val left = w * 0.16f
    val top = h * 0.24f
    val tvW = w * 0.68f
    val tvH = h * 0.46f
    drawRoundRect(
        color = UxCyan,
        topLeft = Offset(left, top),
        size = Size(tvW, tvH),
        cornerRadius = CornerRadius(w * 0.04f),
        style = Stroke(width = w * 0.012f),
    )
    drawLine(
        color = UxCyan,
        start = Offset(w * 0.42f, h * 0.76f),
        end = Offset(w * 0.58f, h * 0.76f),
        strokeWidth = w * 0.012f,
        cap = StrokeCap.Round,
    )
    for (i in 0 until 4) {
        val len = if (i == 3) 0.34f else 0.56f
        val p = (phase * 1.4f - i * 0.12f).coerceIn(0f, 1f)
        val y = top + tvH * (0.22f + i * 0.18f)
        val x0 = left + tvW * 0.12f
        drawLine(
            color = UxVolt,
            start = Offset(x0, y),
            end = Offset(x0 + tvW * len * p, y),
            strokeWidth = w * 0.02f,
            cap = StrokeCap.Round,
        )
    }
    val k = 0.5f - 0.5f * cos(phase * 2.0 * PI).toFloat()
    val cx = left + tvW * (0.55f + 0.25f * k)
    val cy = top + tvH * (0.5f + 0.2f * k)
    val arrow = Path().apply {
        moveTo(cx, cy)
        lineTo(cx, cy + w * 0.07f)
        lineTo(cx + w * 0.02f, cy + w * 0.055f)
        lineTo(cx + w * 0.04f, cy + w * 0.085f)
        lineTo(cx + w * 0.05f, cy + w * 0.078f)
        lineTo(cx + w * 0.03f, cy + w * 0.05f)
        lineTo(cx + w * 0.055f, cy + w * 0.05f)
        close()
    }
    drawPath(arrow, color = TvWhite)
}

private fun DrawScope.WgDrawFlow(phase: Float) {
    val w = size.width
    val h = size.height
    val lineY = h * 0.5f
    drawLine(
        color = UxVolt.copy(alpha = 0.7f),
        start = Offset(w * 0.34f, lineY),
        end = Offset(w * 0.66f, lineY),
        strokeWidth = w * 0.012f,
        cap = StrokeCap.Round,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 0.03f, w * 0.05f), phase * w * 0.08f),
    )
    for (i in 0 until 3) {
        val t = (phase + i / 3f) % 1f
        drawCircle(color = UxVolt, radius = w * 0.018f, center = Offset(w * (0.34f + 0.32f * t), lineY))
    }
    drawRoundRect(
        color = TvWhite,
        topLeft = Offset(w * 0.68f, h * 0.4f),
        size = Size(w * 0.2f, h * 0.2f),
        cornerRadius = CornerRadius(w * 0.02f),
        style = Stroke(width = w * 0.012f),
    )
    drawLine(TvWhite, Offset(w * 0.78f, h * 0.6f), Offset(w * 0.78f, h * 0.66f), strokeWidth = w * 0.012f)
    drawLine(TvWhite, Offset(w * 0.72f, h * 0.66f), Offset(w * 0.84f, h * 0.66f), strokeWidth = w * 0.012f, cap = StrokeCap.Round)
}

private fun DrawScope.WgDrawSpecialLine(phase: Float, on: Boolean) {
    val w = size.width
    val h = size.height
    val lineY = h * 0.37f
    val col = if (on) UxMint else UxVolt
    drawLine(
        color = col.copy(alpha = 0.7f),
        start = Offset(w * 0.46f, lineY),
        end = Offset(w * 0.66f, lineY),
        strokeWidth = w * 0.012f,
        cap = StrokeCap.Round,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 0.03f, w * 0.05f), phase * w * 0.08f),
    )
    val t = (phase * 2f) % 1f
    drawCircle(color = col, radius = w * 0.018f, center = Offset(w * (0.46f + 0.2f * t), lineY))
    drawRoundRect(
        color = TvWhite,
        topLeft = Offset(w * 0.68f, h * 0.26f),
        size = Size(w * 0.26f, h * 0.22f),
        cornerRadius = CornerRadius(w * 0.02f),
        style = Stroke(width = w * 0.012f),
    )
    drawLine(TvWhite, Offset(w * 0.81f, h * 0.48f), Offset(w * 0.81f, h * 0.56f), strokeWidth = w * 0.012f)
    drawLine(TvWhite, Offset(w * 0.74f, h * 0.56f), Offset(w * 0.88f, h * 0.56f), strokeWidth = w * 0.012f, cap = StrokeCap.Round)
}

private fun DrawScope.WgDrawRing(phase: Float, bothReady: Boolean) {
    val w = size.width
    val h = size.height
    drawCircle(
        color = if (bothReady) UxMint else UxCoral,
        radius = w * (0.2f + 0.24f * phase),
        center = Offset(w * 0.5f, h * 0.4f),
        alpha = (1f - phase) * 0.9f,
        style = Stroke(width = w * 0.012f),
    )
}

private fun DrawScope.WgDrawPulse(phase: Float) {
    val w = size.width
    val h = size.height
    val pulse = 0.5f + 0.5f * sin(phase * 2.0 * PI).toFloat()
    drawCircle(
        color = UxVolt,
        radius = w * (0.32f + 0.04f * pulse),
        center = Offset(w * 0.5f, h * 0.5f),
        alpha = 0.18f,
    )
    drawCircle(color = UxVolt, radius = w * 0.2f, center = Offset(w * 0.5f, h * 0.5f))
}

@Composable
private fun WelcomeBotIntroStage(
    beat: Int,
    onAdvanceBeat: () -> Unit,
    primaryFocus: FocusRequester,
) {
    val spec = rememberTvUiSpec()
    val context = LocalContext.current

    // Typewriter reveal for active beat
    var lineProgress by remember(beat) { mutableStateOf(0f) }
    LaunchedEffect(beat) {
        lineProgress = 0f
        val steps = 28
        for (i in 1..steps) {
            delay(22L)
            lineProgress = i.toFloat() / steps.toFloat()
        }
        lineProgress = 1f
    }

    val line1Full = "Welcome to TVComp"
    val line2Full = "A computer workspace on your Android TV"
    val beat0Alpha by animateFloatAsState(
        targetValue = if (beat == 0) 1f else 0.24f,
        animationSpec = tween(320, easing = EaseInOutCubic),
        label = "beat0Alpha",
    )
    val beat0SizeSp = if (beat == 0) {
        spec.headingSp(30f)
    } else {
        spec.headingSp(19f)
    }

    val ringStrength by animateFloatAsState(
        targetValue = if (beat == 0) 0f else 1f,
        animationSpec = tween(550, easing = EaseInOutCubic),
        label = "ringFormation",
    )

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // Conversational stacked bot lines (previous line dims and recedes smoothly)
        Column(
            Modifier
                .fillMaxWidth(0.84f)
                .padding(horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val beat0VisibleChars = if (beat == 0) {
                WelcomeOnboardingLogic.visibleCharCount(line1Full.length, lineProgress)
            } else {
                line1Full.length
            }
            Text(
                text = WelcomeOnboardingLogic.buildHighlightedPhrase(
                    prefix = "Welcome to ",
                    highlight = "TVComp",
                    suffix = "",
                    visibleChars = beat0VisibleChars,
                    highlightColor = TvBlue,
                ),
                color = TvWhite,
                fontSize = beat0SizeSp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.alpha(beat0Alpha),
            )

            if (beat >= 1) {
                val beat1VisibleChars = WelcomeOnboardingLogic.visibleCharCount(line2Full.length, lineProgress)
                Text(
                    text = WelcomeOnboardingLogic.buildHighlightedPhrase(
                        prefix = "A ",
                        highlight = "computer workspace",
                        suffix = " on your Android TV",
                        visibleChars = beat1VisibleChars,
                        highlightColor = TvBlue,
                    ),
                    color = TvWhite,
                    fontSize = spec.headingSp(26f),
                    lineHeight = spec.headingSp(32f),
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "For students to learn, code, practise and build skills using a remote computer.",
                    color = TvMuted,
                    fontSize = if (spec.compactHeight) 12.sp else 13.5.sp,
                    textAlign = TextAlign.Center,
                )
            } else {
                Text(
                    text = "Your computer workspace on your TV",
                    color = TvMuted,
                    fontSize = if (spec.compactHeight) 12.5.sp else 14.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }

        Spacer(Modifier.height(if (spec.compactHeight) 12.dp else 18.dp))

        // Concentric glowing particle-dot rings framing the friendly TVComp Bot mascot
        val orbSize = if (spec.compactHeight) 170.dp else 224.dp
        Box(
            Modifier
                .size(orbSize)
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    TvUiSoundEffects.playSelectPop(context)
                    onAdvanceBeat()
                },
            contentAlignment = Alignment.Center,
        ) {
            CompanionParticleOrb(
                ringFormation = ringStrength,
                showMascot = beat >= 1 || lineProgress > 0.35f,
                waving = beat >= 1,
                accentColor = TvBlue,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Spacer(Modifier.height(if (spec.compactHeight) 8.dp else 14.dp))

        if (beat == 0) {
            Text(
                text = "Connect a keyboard and mouse for the best experience. TVComp currently runs on Android TV.",
                color = TvMuted,
                fontSize = 12.5.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = "Best for learning, coding and work. Streaming may feel slow or uneven.",
                color = TvAmber,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
        } else {
            // Subtle bottom pill cues matching the main CTA below
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill("Direct Local Link", TvElevated, TvBlue)
                StatusPill("Keyboard + Mouse", TvElevated, TvBlue)
                StatusPill("Zero Cloud Accounts", TvGreenBg, TvGreen)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Designed for learning, coding and work. Streaming may feel slow or uneven.",
                color = TvMuted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun CompanionParticleOrb(
    ringFormation: Float,
    showMascot: Boolean,
    waving: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "companionOrb")
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "orbSpin",
    )
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = EaseInOutCubic), RepeatMode.Reverse),
        label = "orbPulse",
    )
    val mascotScale by animateFloatAsState(
        targetValue = if (showMascot) 1f else 0.72f,
        animationSpec = tween(420, easing = EaseInOutCubic),
        label = "mascotPop",
    )

    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val maxR = size.minDimension * 0.48f

        // Soft backdrop halo
        drawCircle(
            color = accentColor.copy(alpha = 0.08f + pulse * 0.05f),
            radius = maxR * 0.96f,
            center = Offset(cx, cy),
        )

        // Four concentric dotted particle rings (inspired by BrainPal's particle halo)
        val ringCount = 4
        for (ring in 0 until ringCount) {
            val baseFrac = 0.62f + ring * 0.11f
            val dotCount = 26 + ring * 8
            val dir = if (ring % 2 == 0) 1f else -1f
            val phaseShift = spin * dir * (0.45f + ring * 0.12f)
            for (i in 0 until dotCount) {
                val angle = (2f * PI.toFloat() * i / dotCount) + phaseShift
                val scatter = (1f - ringFormation) * (0.10f * sin(i * 1.7f + ring * 2.1f))
                val r = maxR * (baseFrac + scatter)
                val wave = 0.45f + 0.55f * ((sin(angle * 3f + spin * 2f) + 1f) * 0.5f)
                val dotAlpha = (0.20f + 0.62f * wave) * (1f - ring * 0.13f)
                val dotColor = if ((i + ring) % 5 == 0) TvWhite else accentColor
                val dotRadius = (2.1f + (ringCount - ring) * 0.32f + pulse * 0.45f).dp.toPx() * 0.48f
                drawCircle(
                    color = dotColor.copy(alpha = dotAlpha),
                    radius = dotRadius,
                    center = Offset(cx + cos(angle) * r, cy + sin(angle) * r),
                )
            }
        }

        // Crisp circular core & friendly TVComp Bot mascot
        val botR = maxR * 0.44f * mascotScale
        drawCircle(
            color = Color(0xFF0E1F32),
            radius = botR * 1.08f,
            center = Offset(cx, cy),
        )
        drawCircle(
            color = accentColor.copy(alpha = 0.55f),
            radius = botR * 1.08f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.6.dp.toPx()),
        )

        drawTvCompBotFace(
            center = Offset(cx, cy),
            radius = botR,
            accentColor = accentColor,
            pulse = pulse,
            waving = waving,
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTvCompBotFace(
    center: Offset,
    radius: Float,
    accentColor: Color,
    pulse: Float,
    waving: Boolean,
) {
    val cx = center.x
    val cy = center.y

    // Little antenna & pulsing beacon
    drawLine(
        color = accentColor,
        start = Offset(cx, cy - radius * 0.68f),
        end = Offset(cx, cy - radius * 0.96f),
        strokeWidth = 2.dp.toPx(),
        cap = StrokeCap.Round,
    )
    drawCircle(
        color = TvWhite.copy(alpha = 0.65f + 0.35f * pulse),
        radius = radius * 0.12f,
        center = Offset(cx, cy - radius * 1.02f),
    )

    // Friendly rounded TV-screen bot head
    val headW = radius * 1.38f
    val headH = radius * 1.02f
    val headTopLeft = Offset(cx - headW / 2f, cy - headH * 0.56f)
    drawRoundRect(
        color = Color(0xFF17334E),
        topLeft = headTopLeft,
        size = Size(headW, headH),
        cornerRadius = CornerRadius(radius * 0.36f),
    )
    drawRoundRect(
        color = accentColor,
        topLeft = headTopLeft,
        size = Size(headW, headH),
        cornerRadius = CornerRadius(radius * 0.36f),
        style = Stroke(width = 2.dp.toPx()),
    )

    // Expressive eyes
    val eyeY = cy - headH * 0.16f
    val eyeDx = headW * 0.21f
    val eyeR = radius * 0.16f
    drawCircle(TvWhite, eyeR, Offset(cx - eyeDx, eyeY))
    drawCircle(TvWhite, eyeR, Offset(cx + eyeDx, eyeY))
    val pupilR = eyeR * 0.52f
    drawCircle(TvInk, pupilR, Offset(cx - eyeDx + pupilR * 0.18f, eyeY))
    drawCircle(TvInk, pupilR, Offset(cx + eyeDx + pupilR * 0.18f, eyeY))

    // Warm smile arc
    val smilePath = Path().apply {
        moveTo(cx - headW * 0.17f, cy + headH * 0.14f)
        quadraticTo(cx, cy + headH * 0.34f, cx + headW * 0.17f, cy + headH * 0.14f)
    }
    drawPath(
        path = smilePath,
        color = accentColor,
        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
    )

    // Cute waving hand when greeting on beat 1
    if (waving) {
        val waveLift = sin(pulse * PI.toFloat()) * radius * 0.14f
        drawLine(
            color = accentColor,
            start = Offset(cx - headW * 0.52f, cy + headH * 0.12f),
            end = Offset(cx - headW * 0.72f, cy - headH * 0.10f - waveLift),
            strokeWidth = 2.4.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = TvWhite,
            radius = radius * 0.11f,
            center = Offset(cx - headW * 0.74f, cy - headH * 0.13f - waveLift),
        )
    }
}

@Composable
private fun BotSpeechBubbleHeader(
    prefix: String,
    highlight: String,
    suffix: String,
    subtext: String? = null,
    accentColor: Color = TvBlue,
) {
    val spec = rememberTvUiSpec()
    val transition = rememberInfiniteTransition(label = "miniBotPulse")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = EaseInOutCubic), RepeatMode.Reverse),
        label = "miniPulse",
    )
    val avatarSize = if (spec.compactHeight) 48.dp else 58.dp

    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(avatarSize)
                .background(Color(0xFF0E1E2F), CircleShape)
                .border(1.5.dp, accentColor.copy(alpha = 0.65f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize().padding(5.dp)) {
                drawTvCompBotFace(
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = size.minDimension * 0.44f,
                    accentColor = accentColor,
                    pulse = pulse,
                    waving = false,
                )
            }
        }

        // Left-pointing speech tail connecting the mascot to the bubble
        Canvas(Modifier.width(10.dp).height(18.dp)) {
            val tail = Path().apply {
                moveTo(size.width, 0f)
                lineTo(0f, size.height / 2f)
                lineTo(size.width, size.height)
                close()
            }
            drawPath(tail, color = TvElevated)
        }

        Column(
            Modifier
                .weight(1f)
                .background(TvElevated, RoundedCornerShape(16.dp))
                .border(1.dp, GlassBorderSubtle, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = if (spec.compactHeight) 9.dp else 12.dp),
        ) {
            Text(
                text = buildAnnotatedString {
                    append(prefix)
                    withStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.Bold)) {
                        append(highlight)
                    }
                    append(suffix)
                },
                color = TvWhite,
                fontSize = spec.headingSp(if (spec.compactHeight) 17.5f else 20f),
                fontWeight = FontWeight.SemiBold,
            )
            if (!subtext.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtext,
                    color = TvMuted,
                    fontSize = if (spec.compactHeight) 11.5.sp else 12.5.sp,
                )
            }
        }
    }
}

@Composable
private fun BotOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }

    val fillColor by animateColorAsState(
        targetValue = when {
            pressed -> Color(0xFF1F3E5B)
            focused -> TvElevated
            selected -> Color(0xE0142C44)
            else -> TvPanel
        },
        animationSpec = tween(150),
        label = "botOptFill",
    )

    Surface(
        onClick = {
            TvUiSoundEffects.playSelectPop(context)
            onClick()
        },
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusGlow(
                focused = focused,
                cornerRadius = 14.dp,
                popScale = 1.022f,
                glowSpread = 6.dp,
                selected = selected,
            )
            .onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(14.dp),
        color = fillColor,
        border = BorderStroke(
            width = if (selected || focused) 1.5.dp else 1.dp,
            color = when {
                focused -> Color.Transparent
                selected -> TvSkyFocus
                else -> GlassBorderSubtle
            },
        ),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = if (compact) 8.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = title,
                    color = if (selected || focused) TvWhite else Color(0xFFE2E8F0),
                    fontSize = if (compact) 14.5.sp else 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = TvMuted,
                    fontSize = if (compact) 11.5.sp else 12.5.sp,
                    lineHeight = if (compact) 15.sp else 17.sp,
                )
            }
            Box(
                Modifier
                    .size(22.dp)
                    .background(if (selected) TvBlue else Color.Transparent, CircleShape)
                    .border(2.dp, if (selected) TvBlue else TvMuted.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Text("✓", color = TvInk, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun WelcomeStepGoalAndNeeds(
    selectedGoal: TvCompGoal,
    onSelectGoal: (TvCompGoal) -> Unit,
) {
    val spec = rememberTvUiSpec()

    Column(Modifier.fillMaxSize()) {
        BotSpeechBubbleHeader(
            prefix = "What will you use ",
            highlight = "TVComp",
            suffix = " for?",
            subtext = "Pick your main goal — here is the simple setup you need on your network.",
        )

        Spacer(Modifier.height(if (spec.compactHeight) 10.dp else 14.dp))

        Row(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (spec.compactWidth) 14.dp else 22.dp),
        ) {
            Column(
                Modifier
                    .weight(1.05f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(if (spec.compactHeight) 7.dp else 10.dp),
            ) {
                Text(
                    "CHOOSE YOUR FOCUS (INTERACTIVE)",
                    color = TvBlue,
                    fontSize = 11.sp,
                    letterSpacing = 1.6.sp,
                    fontWeight = FontWeight.Bold,
                )
                TvCompGoal.entries.forEach { goal ->
                    BotOptionCard(
                        title = goal.title,
                        subtitle = goal.subtitle,
                        selected = selectedGoal == goal,
                        compact = spec.compactHeight,
                        onClick = { onSelectGoal(goal) },
                    )
                }
            }

            Column(
                Modifier
                    .weight(0.95f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .background(TvPanel, RoundedCornerShape(16.dp))
                    .border(1.dp, GlassBorderSubtle, RoundedCornerShape(16.dp))
                    .padding(if (spec.compactHeight) 12.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(if (spec.compactHeight) 7.dp else 9.dp),
            ) {
                Text(
                    "WHAT YOU NEED TO CONNECT",
                    color = TvBlue,
                    fontSize = 11.sp,
                    letterSpacing = 1.6.sp,
                    fontWeight = FontWeight.Bold,
                )
                ChecklistNeedRow(
                    stepNumber = "1",
                    title = "A computer you can access",
                    subtitle = "Desktop or laptop on home, hostel, or lab Wi-Fi / LAN with Remote Desktop turned on (no cloud PC included).",
                    highlighted = selectedGoal == TvCompGoal.LAB_ACCESS,
                )
                ChecklistNeedRow(
                    stepNumber = "2",
                    title = "Keyboard & mouse recommended",
                    subtitle = "Plug in USB or pair Bluetooth for coding and typing. TV remote arrows also work as a backup pointer.",
                    highlighted = selectedGoal != TvCompGoal.LAB_ACCESS,
                )
                ChecklistNeedRow(
                    stepNumber = "3",
                    title = "Private & encrypted on this ${FormFactor.word}",
                    subtitle = "Direct local connection only. Saved logins stay encrypted with Android Keystore AES-GCM.",
                    highlighted = false,
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(TvElevated, RoundedCornerShape(10.dp))
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = selectedGoal.tailoredTip,
                        color = TvBlue,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChecklistNeedRow(
    stepNumber: String,
    title: String,
    subtitle: String,
    highlighted: Boolean,
) {
    val bg by animateColorAsState(
        targetValue = if (highlighted) Color(0xFF163047) else Color(0xB80B1624),
        animationSpec = tween(220),
        label = "needBg$stepNumber",
    )
    val border by animateColorAsState(
        targetValue = if (highlighted) TvSkyFocus else Color(0x337DD3FC),
        animationSpec = tween(220),
        label = "needBorder$stepNumber",
    )

    Row(
        Modifier
            .fillMaxWidth()
            .background(bg, RoundedCornerShape(12.dp))
            .border(if (highlighted) 1.5.dp else 1.dp, border, RoundedCornerShape(12.dp))
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(22.dp)
                .background(if (highlighted) TvBlue else TvElevated, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stepNumber,
                color = if (highlighted) TvInk else TvBlue,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, color = if (highlighted) TvBlue else TvWhite, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TvMuted, fontSize = 11.5.sp, lineHeight = 15.sp)
        }
    }
}

@Composable
private fun WelcomeStepPermissions(
    sysA11yOn: Boolean,
    appCaptureOn: Boolean,
    incompleteA11yAttempt: Boolean,
    onEnableSpecialKeysNow: () -> Unit,
) {
    val spec = rememberTvUiSpec()
    val fullyOn = sysA11yOn && appCaptureOn

    Column(Modifier.fillMaxSize()) {
        BotSpeechBubbleHeader(
            prefix = "Want your ",
            highlight = "Start & shortcut keys",
            suffix = " to reach your computer?",
            subtext = "Network access is ready. Special keys are optional and active only during sessions.",
            accentColor = if (fullyOn) TvGreen else TvBlue,
        )

        Spacer(Modifier.height(if (spec.compactHeight) 10.dp else 14.dp))

        Row(
            Modifier.weight(1f).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (spec.compactWidth) 14.dp else 22.dp),
        ) {
            Column(
                Modifier
                    .weight(1.08f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(TvPanel, RoundedCornerShape(14.dp))
                        .border(1.dp, TvGreen.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .padding(if (spec.compactHeight) 11.dp else 14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("1. Network Access", color = TvWhite, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        StatusPill("✓ Granted", TvGreenBg, TvGreen)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Connects only to the computer address you enter. No Camera, Mic, Location, or File permissions are requested.",
                        color = TvMuted,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                    )
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(TvPanel, RoundedCornerShape(14.dp))
                        .border(
                            1.dp,
                            if (fullyOn) TvGreen.copy(alpha = 0.6f) else GlassBorderSubtle,
                            RoundedCornerShape(14.dp),
                        )
                        .padding(if (spec.compactHeight) 11.dp else 14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("2. Optional Special Keys", color = TvWhite, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        StatusPill(
                            text = if (fullyOn) "✓ ON" else "Optional",
                            bgColor = if (fullyOn) TvGreenBg else TvElevated,
                            textColor = if (fullyOn) TvGreen else TvBlue,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Lets your Start/Meta key and desktop shortcuts go to your computer instead of the TV menu. Ordinary typing works fine even if you skip.",
                        color = TvMuted,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        "Privacy promise: Active only inside an open computer session. Never logs typing or reads screen content.",
                        color = TvBlue,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    )
                }
            }

            Column(
                Modifier
                    .weight(0.92f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .background(TvPanel, RoundedCornerShape(18.dp))
                    .border(1.dp, GlassBorderSubtle, RoundedCornerShape(18.dp))
                    .padding(if (spec.compactHeight) 13.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Special Computer Keys", color = TvWhite, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    OnOffPill(checked = fullyOn)
                }
                if (fullyOn) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(TvGreenBg, RoundedCornerShape(12.dp))
                            .padding(14.dp),
                    ) {
                        Text("✓ Ready to go", color = TvGreen, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Special keys and desktop shortcuts are ON for sessions. Press Next below to check your gear.",
                            color = TvWhite,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        )
                    }
                } else if (sysA11yOn) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(TvElevated, RoundedCornerShape(12.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "${FormFactor.word} Accessibility is already allowed. Enable it for TVComp below, or skip to use basic typing.",
                            color = TvWhite,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        )
                        TvButton("Turn On Now", onEnableSpecialKeysNow, primary = true)
                    }
                } else {
                    if (incompleteA11yAttempt) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .background(TvAmberBg, RoundedCornerShape(12.dp))
                                .padding(10.dp),
                        ) {
                            Text(
                                "Still OFF in ${FormFactor.word} Settings. You can try 'Allow in ${FormFactor.word} Settings' again or choose 'Skip for now' — basic typing still works.",
                                color = TvAmber,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                    AnimatedTvSettingsPreviewCard(
                        modifier = Modifier.fillMaxWidth().height(if (spec.compactHeight) 78.dp else 92.dp),
                    )
                    Text("If you choose to allow it in ${FormFactor.word} Settings:", color = TvWhite, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("1. Find \"TVComp keyboard capture\"", color = TvMuted, fontSize = 12.sp)
                    Text("2. Turn the switch ON, then press Back", color = TvMuted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun AnimatedTvSettingsPreviewCard(modifier: Modifier = Modifier) {
    val anim = rememberInfiniteTransition(label = "a11yPreview")
    val progress by anim.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "a11yToggleDemo",
    )

    val switchOn = progress > 0.45f
    val cursorApproach = (progress / 0.35f).coerceIn(0f, 1f)

    Canvas(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0E1B28))
            .border(1.dp, Color(0xFF2B4861), RoundedCornerShape(12.dp)),
    ) {
        val w = size.width
        val h = size.height

        drawRoundRect(
            color = Color(0xFF8AB4F8).copy(alpha = 0.22f),
            topLeft = Offset(w * 0.05f, h * 0.14f),
            size = Size(w * 0.90f, h * 0.72f),
            cornerRadius = CornerRadius(10.dp.toPx()),
        )
        drawRoundRect(
            color = TvWhite.copy(alpha = 0.9f),
            topLeft = Offset(w * 0.10f, h * 0.34f),
            size = Size(w * 0.44f, h * 0.14f),
            cornerRadius = CornerRadius(4.dp.toPx()),
        )
        drawRoundRect(
            color = TvMuted.copy(alpha = 0.6f),
            topLeft = Offset(w * 0.10f, h * 0.54f),
            size = Size(w * 0.30f, h * 0.10f),
            cornerRadius = CornerRadius(3.dp.toPx()),
        )

        val pillLeft = w * 0.72f
        val pillTop = h * 0.33f
        val pillW = w * 0.18f
        val pillH = h * 0.34f
        drawRoundRect(
            color = if (switchOn) TvGreenBg else TvOffTrack,
            topLeft = Offset(pillLeft, pillTop),
            size = Size(pillW, pillH),
            cornerRadius = CornerRadius(pillH / 2f),
        )
        drawRoundRect(
            color = if (switchOn) TvGreen else Color(0xFF64748B),
            topLeft = Offset(pillLeft, pillTop),
            size = Size(pillW, pillH),
            cornerRadius = CornerRadius(pillH / 2f),
            style = Stroke(1.5.dp.toPx()),
        )
        val thumbTravel = if (switchOn) {
            ((progress - 0.45f) / 0.15f).coerceIn(0f, 1f)
        } else {
            0f
        }
        val thumbR = pillH * 0.36f
        val cxStart = pillLeft + thumbR + 4.dp.toPx()
        val cxEnd = pillLeft + pillW - thumbR - 4.dp.toPx()
        drawCircle(
            color = if (switchOn) TvGreen else Color(0xFFCBD5E1),
            radius = thumbR,
            center = Offset(cxStart + (cxEnd - cxStart) * thumbTravel, pillTop + pillH / 2f),
        )

        val ptrX = w * (0.58f + 0.22f * cursorApproach)
        val ptrY = h * (0.72f - 0.20f * cursorApproach)
        if (progress in 0.35f..0.72f) {
            val rp = ((progress - 0.35f) / 0.37f).coerceIn(0f, 1f)
            drawCircle(
                color = TvGreen.copy(alpha = (1f - rp) * 0.8f),
                radius = (6f + rp * 16f).dp.toPx(),
                center = Offset(pillLeft + pillW * 0.5f, pillTop + pillH * 0.5f),
                style = Stroke(2.dp.toPx()),
            )
        }
        drawPointerArrow(Offset(ptrX, ptrY), scale = 0.85f * density)
    }
}

@Composable
private fun WelcomeStepGearCheck(
    keyboards: List<ClassifiedDevice>,
    mice: List<ClassifiedDevice>,
    specialKeysReady: Boolean,
    selectedGoal: TvCompGoal,
) {
    val spec = rememberTvUiSpec()
    val gearReady = keyboards.isNotEmpty() && mice.isNotEmpty()

    Column(Modifier.fillMaxSize()) {
        BotSpeechBubbleHeader(
            prefix = if (gearReady) "Awesome! Your " else "Let's check your ",
            highlight = if (gearReady) "gear is ready" else "keyboard & mouse",
            suffix = if (gearReady) " for ${selectedGoal.title}." else " before heading to Home.",
            subtext = if (gearReady) {
                "You can add your computer next and start working right away."
            } else {
                "Plug in USB or wake your Bluetooth devices — you can also adjust roles anytime in Keyboard & Keys."
            },
            accentColor = if (gearReady) TvGreen else TvBlue,
        )

        Spacer(Modifier.height(if (spec.compactHeight) 10.dp else 14.dp))

        Row(
            Modifier.weight(1f).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (spec.compactWidth) 14.dp else 22.dp),
        ) {
            Column(
                Modifier
                    .weight(1.1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GearStatusCard(
                    title = "Keyboard",
                    connected = keyboards.isNotEmpty(),
                    detail = if (keyboards.isNotEmpty()) {
                        "Connected: ${keyboards.joinToString { it.descriptor.name.ifBlank { "USB/BT Keyboard" } }}"
                    } else {
                        "Not detected yet — plug in USB or tap a key on your Bluetooth keyboard. (You can still continue now.)"
                    },
                )
                GearStatusCard(
                    title = "Mouse",
                    connected = mice.isNotEmpty(),
                    detail = if (mice.isNotEmpty()) {
                        "Connected: ${mice.joinToString { it.descriptor.name.ifBlank { "Mouse" } }}"
                    } else {
                        "Not detected yet — move or click your mouse to wake it, or use TV remote arrows anytime."
                    },
                )
                GearStatusCard(
                    title = "Special Computer Keys (Optional)",
                    connected = specialKeysReady,
                    detail = if (specialKeysReady) {
                        "ON — Start / Meta key & shortcuts go straight to your computer."
                    } else {
                        "Basic typing mode — standard typing works. You can enable shortcuts anytime in Keyboard & Keys."
                    },
                )
            }
            Column(
                Modifier
                    .weight(0.9f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .background(TvPanel, RoundedCornerShape(18.dp))
                    .border(1.dp, if (gearReady) TvGreen.copy(alpha = 0.55f) else GlassBorderSubtle, RoundedCornerShape(18.dp))
                    .padding(if (spec.compactHeight) 13.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Next steps on Home", color = TvWhite, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    StatusPill(
                        text = if (gearReady) "All Gear Ready" else "Waiting for Gear",
                        bgColor = if (gearReady) TvGreenBg else TvElevated,
                        textColor = if (gearReady) TvGreen else TvBlue,
                    )
                }
                val steps = listOf(
                    "1. Add a computer" to "Enter a friendly name, your computer IP/domain, and login.",
                    "2. Check connection" to "Make sure your computer is awake on the same network.",
                    "3. Connect" to "Start ${selectedGoal.title.lowercase()} on your big screen.",
                )
                steps.forEach { (head, desc) ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF0E1B28), RoundedCornerShape(10.dp))
                            .border(1.dp, Color(0x287DD3FC), RoundedCornerShape(10.dp))
                            .padding(horizontal = 11.dp, vertical = 7.dp),
                    ) {
                        Text(head, color = if (gearReady) TvGreen else TvBlue, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(desc, color = TvMuted, fontSize = 11.5.sp, lineHeight = 15.sp)
                    }
                }
                Text(
                    selectedGoal.tailoredTip,
                    color = TvBlue,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                )
            }
        }
    }
}

@Composable
private fun GearStatusCard(title: String, connected: Boolean, detail: String) {
    val borderColor by animateColorAsState(
        targetValue = if (connected) TvGreen.copy(alpha = 0.7f) else GlassBorderSubtle,
        animationSpec = tween(220),
        label = "gearBorder",
    )

    Column(
        Modifier
            .fillMaxWidth()
            .background(TvPanel, RoundedCornerShape(14.dp))
            .border(if (connected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .padding(13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier
                    .size(9.dp)
                    .background(
                        color = if (connected) TvGreen else TvBlue.copy(alpha = 0.65f),
                        shape = CircleShape,
                    ),
            )
            Text(title, color = TvWhite, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            StatusPill(
                text = if (connected) "✓ Ready" else "Waiting",
                bgColor = if (connected) TvGreenBg else TvElevated,
                textColor = if (connected) TvGreen else TvBlue,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(detail, color = TvMuted, fontSize = 12.sp, lineHeight = 17.sp)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPointerArrow(
    origin: Offset,
    scale: Float,
) {
    val path = Path().apply {
        moveTo(origin.x, origin.y)
        lineTo(origin.x, origin.y + 18f * scale)
        lineTo(origin.x + 4.5f * scale, origin.y + 13.5f * scale)
        lineTo(origin.x + 9.5f * scale, origin.y + 21f * scale)
        lineTo(origin.x + 12.8f * scale, origin.y + 18.8f * scale)
        lineTo(origin.x + 8f * scale, origin.y + 11f * scale)
        lineTo(origin.x + 14.5f * scale, origin.y + 11f * scale)
        close()
    }
    drawPath(path, Color.White)
    drawPath(path, TvInk, style = Stroke(width = 1.6f * scale))
}

@Composable
internal fun KeyboardSettingsScreen(
    context: Context,
    refreshTick: Int,
    incompleteA11yAttempt: Boolean,
    onClearIncompleteAttempt: () -> Unit,
    onReplayWelcome: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    var localTick by remember { mutableIntStateOf(0) }
    val syncKey = refreshTick + localTick

    val diag by InputDiagnostics.global.state.collectAsState()
    val sysA11yOn = remember(syncKey) { KeyboardCaptureService.isServiceEnabledInSystem(context) }
    val appCaptureOn = remember(syncKey) { KeyboardCaptureService.enabled(context) }
    val homeAsWin = remember(syncKey) { KeyboardCaptureService.allowHomeAsWin(context) }
    val captureMode = remember(syncKey) { KeyboardCaptureService.captureMode(context) }
    val devices = remember(syncKey) {
        DeviceClassifier.connectedDevices(context).sortedWith(
            compareByDescending<ClassifiedDevice> { it.descriptor.isExternal }
                .thenByDescending { it.role == DeviceRole.KEYBOARD }
                .thenByDescending { it.isMouse || it.role == DeviceRole.MOUSE },
        )
    }

    var showEnableDisclosureCard by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }
    val specialKeysOn = remember(syncKey) { KeyboardCaptureService.isSpecialKeysActive(context) }
    val firstSwitchFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstSwitchFocus.requestFocusAfterFrame() }

    val spec = rememberTvUiSpec()

    Box(Modifier.fillMaxSize().background(Color.Transparent)) {
        Column(Modifier.fillMaxSize().padding(horizontal = spec.screenH, vertical = spec.screenV)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Keyboard & Keys", color = TvWhite, fontSize = spec.headingSp(27f), fontWeight = FontWeight.SemiBold)
                    Text(
                        "How your keyboard works with your computer.",
                        color = TvMuted,
                        fontSize = 13.5.sp,
                    )
                }
                if (FormFactor.isTv) {
                    TvButton("Replay Guide", onReplayWelcome, compact = spec.compact)
                    Spacer(Modifier.width(10.dp))
                }
                TvButton("Done", onBack, primary = true, compact = spec.compact)
            }

            Spacer(Modifier.height(10.dp))

            TwoPane(
                modifier = Modifier.weight(1f),
                gap = 24.dp,
                firstWeight = 1.2f,
                secondWeight = 0.88f,
                spacing = 10.dp,
                firstPadding = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                secondPadding = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                first = {
                    Text(
                        "KEYS",
                        color = TvBlue,
                        fontSize = 11.sp,
                        letterSpacing = 1.8.sp,
                        fontWeight = FontWeight.Bold,
                    )

                    WgSpecialKeysStatusCard(
                        active = specialKeysOn,
                        onEnable = {
                            onClearIncompleteAttempt()
                            if (sysA11yOn) {
                                KeyboardCaptureService.setEnabled(context, true)
                                localTick++
                            } else {
                                showEnableDisclosureCard = true
                            }
                        },
                        enableFocus = firstSwitchFocus,
                    )

                    TvOnOffToggleCard(
                        focusRequester = if (specialKeysOn) firstSwitchFocus else null,
                        title = "Keyboard 'Home' Key Opens Start / Meta",
                        description = "Helpful if your compact keyboard has a Home key instead of a Meta/Start key. Your TV remote Home button still goes to TV Home.",
                        checked = homeAsWin,
                        onToggle = {
                            KeyboardCaptureService.setAllowHomeAsWin(context, !homeAsWin)
                            localTick++
                        },
                    )
                },
                second = {
                    Text(
                        "CONNECTED GEAR (TAP IF WRONG TYPE)",
                        color = TvBlue,
                        fontSize = 11.sp,
                        letterSpacing = 1.5.sp,
                        fontWeight = FontWeight.Bold,
                    )

                    if (devices.isEmpty()) {
                        Text(
                            "No physical keyboard, mouse, or remote detected right now.",
                            color = TvMuted,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(TvPanel, RoundedCornerShape(14.dp))
                                .padding(16.dp),
                        )
                    } else {
                        devices.forEach { dev ->
                            DeviceRoleRowCard(
                                device = dev,
                                onCycleRole = {
                                    val next = dev.override.next()
                                    DeviceRoleStore.setOverride(context, dev.descriptor.stableKey, next)
                                    localTick++
                                },
                            )
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    TvButton(
                        if (showAdvanced) "Advanced ▲" else "Advanced ▾",
                        { showAdvanced = !showAdvanced },
                    )

                    if (showAdvanced) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .background(TvPanel, RoundedCornerShape(14.dp))
                                .border(1.dp, GlassBorderSubtle, RoundedCornerShape(14.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            TvOnOffToggleCard(
                                title = "On-Screen Key Checker Box",
                                description = "Shows a small counter box in the top corner during a computer session so you can confirm keys are reaching your computer.",
                                checked = diag.hudEnabled,
                                onToggle = {
                                    InputDiagnostics.global.setHudEnabled(!diag.hudEnabled)
                                    localTick++
                                },
                            )
                            Text("Which keys go to your computer", color = TvWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            CaptureModeOptionRow(
                                label = "All keyboard keys in session (Recommended)",
                                selected = captureMode == CaptureMode.FULL_SESSION,
                                onSelect = {
                                    KeyboardCaptureService.setCaptureMode(context, CaptureMode.FULL_SESSION)
                                    localTick++
                                },
                            )
                            CaptureModeOptionRow(
                                label = "Only Start/Meta & system shortcut keys",
                                selected = captureMode == CaptureMode.NARROW_META_ONLY,
                                onSelect = {
                                    KeyboardCaptureService.setCaptureMode(context, CaptureMode.NARROW_META_ONLY)
                                    localTick++
                                },
                            )
                            CaptureModeOptionRow(
                                label = "Test only: count keys, do not send them",
                                selected = captureMode == CaptureMode.OBSERVATION_ONLY,
                                onSelect = {
                                    KeyboardCaptureService.setCaptureMode(context, CaptureMode.OBSERVATION_ONLY)
                                    localTick++
                                },
                            )

                            TvOnOffToggleCard(
                                title = "Developer key log",
                                description = "Logs key categories (never letters or passwords) for developer debugging.",
                                checked = diag.verboseFixedTestEnabled,
                                onToggle = {
                                    InputDiagnostics.global.setVerboseFixedTestEnabled(!diag.verboseFixedTestEnabled)
                                    localTick++
                                },
                            )

                            TvButton(
                                "Reset Key Checker Counters",
                                {
                                    InputDiagnostics.global.resetCounters()
                                    Toast.makeText(context, "Key checker counters reset", Toast.LENGTH_SHORT).show()
                                },
                            )
                        }
                    }
                },
            )
        }

        if (showEnableDisclosureCard) {
            val openSettingsFocus = remember { FocusRequester() }
            Dialog(
                onDismissRequest = { showEnableDisclosureCard = false },
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                LaunchedEffect(Unit) { openSettingsFocus.requestFocusAfterFrame() }
                Column(
                    Modifier
                        .fillMaxWidth(0.92f)
                        .widthIn(max = 640.dp)
                        .heightIn(max = (spec.screenHeightDp - 24).dp)
                        .verticalScroll(rememberScrollState())
                        .background(Color(0xF20D1B2A), RoundedCornerShape(18.dp))
                        .border(1.5.dp, TvSkyFocus, RoundedCornerShape(18.dp))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "Allow Special Computer Keys in ${FormFactor.word} Settings?",
                        color = TvWhite,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "When you open ${FormFactor.word} Settings, find \"TVComp keyboard capture\" and turn it ON, then press Back to return here.",
                        color = TvWhite,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                    )
                    Text(
                        "Privacy promise: TVComp uses ${FormFactor.word} Accessibility only to pass hardware keyboard keys to your computer while a session is on screen. It never reads your screen or saves typing/passwords.",
                        color = TvBlue,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TvButton("Cancel", { showEnableDisclosureCard = false })
                        Spacer(Modifier.width(12.dp))
                        TvButton(
                            "Open ${FormFactor.word} Settings →",
                            {
                                showEnableDisclosureCard = false
                                KeyboardCaptureService.setAwaitingSystemEnable(context, true)
                                KeyboardCaptureService.openAccessibilitySettings(context)
                            },
                            modifier = Modifier.focusRequester(openSettingsFocus),
                            primary = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceRoleRowCard(
    device: ClassifiedDevice,
    onCycleRole: () -> Unit,
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }

    val friendlyRole = device.effectiveRoleLabel()
    val modeBadge = if (device.override == DeviceRoleOverride.AUTO) "Auto" else "Manual: ${device.override.label}"
    val rolePillActive = device.role == DeviceRole.KEYBOARD || device.role == DeviceRole.MOUSE || device.isMouse
    Surface(
        onClick = {
            TvUiSoundEffects.playSelectPop(context)
            onCycleRole()
        },
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusGlow(focused = focused, cornerRadius = 12.dp, popScale = 1.022f, glowSpread = 6.dp)
            .onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(12.dp),
        color = when {
            pressed -> Color(0xFF1F3E5B)
            focused -> TvElevated
            else -> TvPanel
        },
        border = BorderStroke(1.dp, if (focused) Color.Transparent else GlassBorderSubtle),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    device.descriptor.name.ifBlank { "Device ${device.descriptor.id}" },
                    color = TvWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "${if (device.descriptor.isExternal) "External" else "Built-in"} · $modeBadge",
                    color = TvMuted,
                    fontSize = 11.sp,
                )
            }
            StatusPill(
                text = friendlyRole,
                bgColor = if (rolePillActive) TvGreenBg else TvElevated,
                textColor = if (rolePillActive) TvGreen else TvBlue,
            )
        }
    }
}

@Composable
private fun CaptureModeOptionRow(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }

    Surface(
        onClick = {
            TvUiSoundEffects.playSelectPop(context)
            onSelect()
        },
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusGlow(
                focused = focused,
                cornerRadius = 10.dp,
                popScale = 1.02f,
                glowSpread = 5.dp,
                selected = selected,
            )
            .onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(10.dp),
        color = when {
            pressed -> Color(0xFF1F3E5B)
            focused -> TvElevated
            selected -> Color(0xD6142A40)
            else -> Color(0xCC0D1824)
        },
        border = BorderStroke(
            1.dp,
            when {
                focused -> Color.Transparent
                selected -> TvSkyFocus
                else -> GlassBorderSubtle
            },
        ),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, color = TvWhite, fontSize = 12.sp, modifier = Modifier.weight(1f))
            if (selected) {
                StatusPill("Selected", TvGreenBg, TvGreen)
            }
        }
    }
}

@Composable
internal fun ComputerArtwork(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawCircle(TvBlue.copy(alpha = .04f), w * .48f, Offset(w * .5f, h * .46f))
        drawCircle(TvBlue.copy(alpha = .08f), w * .36f, Offset(w * .5f, h * .46f), style = Stroke(1.dp.toPx()))
        val left = w * .12f
        val top = h * .16f
        val mw = w * .76f
        val mh = h * .51f
        drawRoundRect(Color(0xFF314C60), Offset(left, top), Size(mw, mh), CornerRadius(14.dp.toPx()))
        drawRoundRect(
            Color(0xFF0B1724),
            Offset(left + 3.dp.toPx(), top + 3.dp.toPx()),
            Size(mw - 6.dp.toPx(), mh - 6.dp.toPx()),
            CornerRadius(12.dp.toPx()),
        )
        drawRoundRect(Color(0xFF1D3A50), Offset(w * .18f, h * .25f), Size(w * .28f, h * .29f), CornerRadius(6.dp.toPx()))
        for (i in 0..3) {
            drawRoundRect(
                if (i == 0) TvBlue else Color(0xFF3D6078),
                Offset(w * .52f, h * (.28f + i * .065f)),
                Size(w * (if (i % 2 == 0) .25f else .18f), h * .018f),
                CornerRadius(2.dp.toPx()),
            )
        }
        drawLine(Color(0xFF314C60), Offset(w * .5f, h * .67f), Offset(w * .5f, h * .76f), 10.dp.toPx())
        drawRoundRect(Color(0xFF314C60), Offset(w * .35f, h * .75f), Size(w * .3f, h * .025f), CornerRadius(3.dp.toPx()))
        drawRoundRect(Color(0xFF20394D), Offset(w * .21f, h * .84f), Size(w * .5f, h * .09f), CornerRadius(6.dp.toPx()))
        for (row in 0..2) {
            for (col in 0..9) {
                drawRoundRect(
                    Color(0xFF4A6D86),
                    Offset(w * (.235f + col * .045f), h * (.855f + row * .022f)),
                    Size(w * .028f, h * .012f),
                    CornerRadius(1.dp.toPx()),
                )
            }
        }
        drawRoundRect(Color(0xFF3B5E76), Offset(w * .76f, h * .83f), Size(w * .08f, h * .11f), CornerRadius(12.dp.toPx()))
    }
}

@Composable
private fun OnboardingClip(resource: Int, modifier: Modifier) {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val player = remember { arrayOfNulls<android.media.MediaPlayer>(1) }
    val surface = remember { arrayOfNulls<android.view.Surface>(1) }
    androidx.compose.runtime.DisposableEffect(owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            val current = player[0]
            if (current != null) {
                runCatching {
                    when (event) {
                        androidx.lifecycle.Lifecycle.Event.ON_RESUME -> current.start()
                        androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> current.pause()
                        else -> Unit
                    }
                }
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            player[0]?.release()
            player[0] = null
            surface[0]?.release()
            surface[0] = null
        }
    }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            android.view.TextureView(context).apply {
                isFocusable = false
                isOpaque = true
                surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(texture: android.graphics.SurfaceTexture, width: Int, height: Int) {
                        val output = android.view.Surface(texture)
                        surface[0] = output
                        val media = android.media.MediaPlayer()
                        player[0] = media
                        try {
                            media.setDataSource(context, android.net.Uri.parse("android.resource://${context.packageName}/$resource"))
                            media.setSurface(output)
                            media.isLooping = true
                            media.setVolume(0f, 0f)
                            media.setOnPreparedListener { it.start() }
                            media.setOnErrorListener { _, _, _ -> true }
                            media.prepareAsync()
                        } catch (_: Exception) {
                            media.release()
                            player[0] = null
                        }
                    }
                    override fun onSurfaceTextureSizeChanged(texture: android.graphics.SurfaceTexture, width: Int, height: Int) = Unit
                    override fun onSurfaceTextureUpdated(texture: android.graphics.SurfaceTexture) {
                        rootView.postInvalidateOnAnimation()
                    }
                    override fun onSurfaceTextureDestroyed(texture: android.graphics.SurfaceTexture): Boolean {
                        player[0]?.release()
                        player[0] = null
                        surface[0]?.release()
                        surface[0] = null
                        return true
                    }
                }
            }
        },
    )
}
