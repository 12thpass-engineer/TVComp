package com.example.tvremote

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Blocking "connect a keyboard and mouse" dialog. Drawn as a full-screen overlay (not a platform
 * Dialog) so the caller's composition state underneath stays alive. Closes itself via [onReady]
 * as soon as both devices are reported connected.
 */
@Composable
internal fun GearGateDialog(
    keyboardConnected: Boolean,
    mouseConnected: Boolean,
    onDismiss: () -> Unit,
    onReady: () -> Unit,
) {
    GearGateDialog(
        keyboardConnected = keyboardConnected,
        mouseConnected = mouseConnected,
        specialKeysActive = true,
        onEnableSpecialKeys = {},
        onDismiss = onDismiss,
        onReady = onReady,
    )
}

@Composable
internal fun GearGateDialog(
    keyboardConnected: Boolean,
    mouseConnected: Boolean,
    specialKeysActive: Boolean,
    onEnableSpecialKeys: () -> Unit,
    onDismiss: () -> Unit,
    onReady: () -> Unit,
    onRecheck: () -> Unit = {},
) {
    val context = LocalContext.current
    val bluetoothFocus = remember { FocusRequester() }
    val latestOnReady by rememberUpdatedState(onReady)
    val devicesReady = keyboardConnected && mouseConnected
    val allReady = devicesReady && specialKeysActive
    val enableSpecialPrimary = devicesReady && !specialKeysActive

    BackHandler(onBack = onDismiss)

    LaunchedEffect(allReady) {
        if (allReady) latestOnReady()
    }
    LaunchedEffect(Unit) { bluetoothFocus.requestFocusAfterFrame() }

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
                .fillMaxWidth(0.62f)
                .padding(vertical = 16.dp)
                .background(TvPanel, shape)
                .border(1.dp, GlassBorderSubtle, shape)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = buildAnnotatedString {
                    if (devicesReady) {
                        append("Finish setup ")
                    } else {
                        append("Connect a keyboard and mouse ")
                    }
                    withStyle(SpanStyle(color = UxVolt)) { append("to continue") }
                },
                color = TvWhite,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                text = "TVComp needs a keyboard, a mouse and Special keys so every key reaches your computer. " +
                    "This box closes by itself when all three are ready.",
                color = TvMuted,
                fontSize = 16.sp,
                lineHeight = 22.sp,
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GearChip(
                    kind = GearKind.Keyboard,
                    connected = keyboardConnected,
                    modifier = Modifier.fillMaxWidth(),
                )
                GearChip(
                    kind = GearKind.Mouse,
                    connected = mouseConnected,
                    modifier = Modifier.fillMaxWidth(),
                )
                GwSpecialKeysRow(
                    active = specialKeysActive,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (!keyboardConnected) {
                GwNote(
                    text = "Using a wireless keyboard? TVComp can only see its USB receiver. " +
                        "If keys do nothing, switch the keyboard on or change its battery.",
                )
            }
            if (!mouseConnected) {
                GwMouseHelp(onRecheck = onRecheck)
            }
            if (!devicesReady) {
                GwNote(
                    text = "Plug the keyboard or its small receiver into the TV's USB port, " +
                        "or put it in pairing mode and open Bluetooth settings.",
                    color = TvWhite,
                )
            }
            if (!specialKeysActive) {
                GwInfoBox(
                    title = "Special keys",
                    text = "Turn on TVComp in TV Settings so Windows, Alt+Tab and Esc reach your computer.",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvButton(label = "Not now", onClick = onDismiss)
                Spacer(Modifier.width(12.dp))
                TvButton(
                    label = if (enableSpecialPrimary) "Enable special keys" else "Open Bluetooth settings",
                    onClick = {
                        if (enableSpecialPrimary) onEnableSpecialKeys() else gwOpenBluetoothSettings(context)
                    },
                    modifier = Modifier.focusRequester(bluetoothFocus),
                    primary = true,
                )
            }
        }
    }
}

/** Third requirement row, styled like [GearChip] (status 'On' / 'Waiting'). */
@Composable
private fun GwSpecialKeysRow(active: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    val borderColor = if (active) UxMint else GlassBorderSubtle
    val statusColor = if (active) UxMint else UxCoral
    val transition = rememberInfiniteTransition(label = "gwSpecialDot")
    val blink by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1300),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "gwSpecialBlink",
    )
    val dotAlpha = if (active) 1f else blink
    Row(
        modifier
            .clip(shape)
            .background(TvElevated, shape)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UxGlyph(kind = UxGlyphKind.Keyboard, color = TvWhite, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            text = "Special keys",
            color = TvWhite,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.width(16.dp))
        Box(
            Modifier
                .size(10.dp)
                .alpha(dotAlpha)
                .background(statusColor, CircleShape),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (active) "On" else "Waiting",
            color = statusColor,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

/**
 * Privacy disclosure shown before sending the user to TV Accessibility settings.
 * "Continue" records consent, flags the pending system enable and opens TV Settings.
 */
@Composable
internal fun SpecialKeysDisclosureDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val continueFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { continueFocus.requestFocusAfterFrame() }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val shape = RoundedCornerShape(18.dp)
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .background(Color(0xF20D1B2A), shape)
                .border(1.5.dp, TvSkyFocus, shape)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Allow Special Computer Keys in TV Settings?",
                color = TvWhite,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "When you open TV Settings, find \"TVComp keyboard capture\" and turn it ON, then press Back to return here.",
                color = TvWhite,
                fontSize = 15.sp,
                lineHeight = 22.sp,
            )
            Text(
                "Privacy promise: TVComp uses TV Accessibility only to pass hardware keyboard keys to your computer while a session is on screen. It never reads your screen or saves typing/passwords.",
                color = TvBlue,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TvButton("Not now", onDismiss)
                Spacer(Modifier.width(12.dp))
                TvButton(
                    "Continue",
                    {
                        onDismiss()
                        KeyboardCaptureService.setAwaitingSystemEnable(context, true)
                        KeyboardCaptureService.recordDisclosureConsent(context)
                        KeyboardCaptureService.openAccessibilitySettings(context)
                    },
                    modifier = Modifier.focusRequester(continueFocus),
                    primary = true,
                )
            }
        }
    }
}

/** Says why no mouse is ready and, when the TV gives a half answer, lets the user settle it. */
@Composable
private fun GwMouseHelp(onRecheck: () -> Unit) {
    val context = LocalContext.current
    var problem by remember { mutableStateOf(MouseDiagnosis.current(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            problem = MouseDiagnosis.current(context)
        }
    }
    when (val p = problem) {
        is MouseProblem.AskAboutDevice -> GwQuestion(
            title = "Is \"${p.name}\" your mouse?",
            text = "Your TV reports it as a pointer, but it could also be a TV remote. A TV remote does not count as a mouse.",
            button = "Yes, it is my mouse",
            onYes = {
                DeviceRoleStore.setOverride(context, p.stableKey, DeviceRoleOverride.MOUSE)
                onRecheck()
            },
        )
        MouseProblem.AskAboutHiddenPointer -> GwQuestion(
            title = "Are you moving a mouse right now?",
            text = "The pointer moves, but your TV does not say what moves it. Only answer yes for a real mouse, not a TV remote.",
            button = "Yes, it is my mouse",
            onYes = {
                VirtualPointer.confirm()
                onRecheck()
            },
        )
        is MouseProblem.ReceiverWithoutMouse -> GwNote(
            text = "Your TV sees a ${p.name} USB device but gets no mouse from it. Switch the mouse on, " +
                "check its battery, and make sure it is paired with that receiver. Then try another USB port.",
        )
        MouseProblem.NothingFound -> GwNote(
            text = "Mouse not found? Go to the TV's home screen and move it. If no pointer appears there, " +
                "the TV itself does not see the mouse: try another USB port or its battery, or pair it " +
                "in Bluetooth settings. A TV remote does not count as a mouse.",
        )
    }
}

@Composable
private fun GwQuestion(title: String, text: String, button: String, onYes: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .background(TvElevated, shape)
            .border(1.dp, UxVolt, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, color = TvWhite, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
        Text(text, color = TvMuted, fontSize = 14.sp, lineHeight = 19.sp)
        TvButton(label = button, onClick = onYes)
    }
}

@Composable
private fun GwNote(text: String, color: Color = TvMuted) {
    Text(text, color = color, fontSize = 14.sp, lineHeight = 19.sp)
}

@Composable
private fun GwInfoBox(title: String, text: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .background(TvElevated, shape)
            .border(1.dp, GlassBorderSubtle, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, color = TvWhite, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        Text(text, color = TvMuted, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

private fun gwOpenBluetoothSettings(context: Context) {
    try {
        context.startActivity(
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: Exception) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (_: Exception) {
            // No settings app available on this device: stay on the dialog.
        }
    }
}
