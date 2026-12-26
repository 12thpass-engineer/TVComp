package com.example.tvremote

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay

/** Two columns side by side; on a narrow phone or window one below the other. A TV is always wide. */
@Composable
internal fun TwoPane(
    modifier: Modifier,
    gap: Dp,
    firstWeight: Float,
    secondWeight: Float,
    spacing: Dp,
    firstFrame: Modifier = Modifier,
    secondFrame: Modifier = Modifier,
    firstPadding: Modifier = Modifier,
    secondPadding: Modifier = Modifier,
    first: @Composable ColumnScope.() -> Unit,
    second: @Composable ColumnScope.() -> Unit,
) {
    if (FormFactor.isTv || LocalConfiguration.current.screenWidthDp >= 640) {
        Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            Column(
                Modifier.weight(firstWeight).fillMaxHeight().then(firstFrame)
                    .verticalScroll(rememberScrollState()).then(firstPadding),
                verticalArrangement = Arrangement.spacedBy(spacing),
                content = first,
            )
            Column(
                Modifier.weight(secondWeight).fillMaxHeight().then(secondFrame)
                    .verticalScroll(rememberScrollState()).then(secondPadding),
                verticalArrangement = Arrangement.spacedBy(spacing),
                content = second,
            )
        }
    } else {
        Column(
            modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            Column(
                Modifier.fillMaxWidth().then(firstFrame).then(firstPadding),
                verticalArrangement = Arrangement.spacedBy(spacing),
                content = first,
            )
            Column(
                Modifier.fillMaxWidth().then(secondFrame).then(secondPadding),
                verticalArrangement = Arrangement.spacedBy(spacing),
                content = second,
            )
        }
    }
}

@Composable
internal fun HandheldHome(
    profiles: List<Profile>,
    message: String?,
    onAdd: () -> Unit,
    onConnect: (Profile) -> Unit,
    onEdit: (Profile) -> Unit,
    onDelete: (Profile) -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
) {
    var removing by remember { mutableStateOf<Profile?>(null) }
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(280.dp),
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "TVComp",
                            color = TvWhite,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.weight(1f),
                        )
                        HhLink("About", onAbout)
                        HhLink("Settings", onSettings)
                    }
                    Text(
                        if (profiles.isEmpty()) "Add your first computer" else "Choose a computer",
                        color = TvWhite,
                        fontSize = 28.sp,
                        lineHeight = 34.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    if (profiles.isEmpty()) {
                        Text(
                            "You need its address, your username and your password. Remote Desktop must be on.",
                            color = TvMuted,
                            fontSize = 16.sp,
                            lineHeight = 22.sp,
                        )
                    }
                    if (message != null) Text(message, color = TvBlue, fontSize = 15.sp, lineHeight = 20.sp)
                }
            }
            items(profiles, key = { it.id }) { p ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(TvPanel)
                        .border(1.dp, GlassBorderSubtle, RoundedCornerShape(20.dp))
                        .clickable { onConnect(p) }
                        .padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 8.dp),
                ) {
                    Text(
                        p.name,
                        color = TvWhite,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (p.port == 3389) p.host else "${p.host}:${p.port}",
                        color = TvMuted,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Connect", color = UxVolt, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        HhLink("Edit") { onEdit(p) }
                        HhLink("Remove") { removing = p }
                    }
                }
            }
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (profiles.isEmpty()) UxVolt else TvElevated)
                        .clickable(onClick = onAdd)
                        .padding(18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Add computer",
                        color = if (profiles.isEmpty()) TvInk else TvWhite,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(8.dp)) }
        }
        removing?.let { p ->
            HmConfirmRemove(
                name = p.name,
                onCancel = { removing = null },
                onRemove = {
                    removing = null
                    onDelete(p)
                },
            )
        }
    }
}

@Composable
private fun HhLink(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = TvMuted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun HandheldSettings(onBack: () -> Unit, onKeyboard: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val prefs = remember { HandheldPrefs(context) }
    var touch by remember { mutableStateOf(prefs.touchMode) }
    var screen by remember { mutableStateOf(prefs.screenMode) }
    var mic by remember { mutableStateOf(prefs.microphoneActive) }
    var micRefused by remember { mutableStateOf(false) }
    var sound by remember { mutableStateOf(prefs.sound) }
    var large by remember { mutableStateOf(prefs.largeText) }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        prefs.microphone = granted
        mic = granted
        micRefused = !granted
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Settings", color = TvWhite, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            TvButton("Done", onBack, primary = true)
        }
        TwoPane(
            modifier = Modifier.weight(1f),
            gap = 20.dp,
            firstWeight = 1f,
            secondWeight = 1f,
            spacing = 12.dp,
            first = {
                HhHeading("Screen mode")
                HhChoice("Automatic", "Desktop controls on a monitor or with a mouse, touch controls otherwise.", screen == ScreenMode.AUTO) {
                    screen = ScreenMode.AUTO
                    prefs.screenMode = screen
                }
                HhChoice("Touch", "Always show the on-screen buttons.", screen == ScreenMode.TOUCH) {
                    screen = ScreenMode.TOUCH
                    prefs.screenMode = screen
                }
                HhChoice("Desktop", "For Samsung DeX, vivo and other desktop modes. Full window, mouse and keyboard.", screen == ScreenMode.DESKTOP) {
                    screen = ScreenMode.DESKTOP
                    prefs.screenMode = screen
                }
                HhHeading("Touch")
                HhChoice("Touchpad", "Slide to move the pointer. Tap to click. Hold, then slide, to drag.", touch == TouchMode.TOUCHPAD) {
                    touch = TouchMode.TOUCHPAD
                    prefs.touchMode = touch
                }
                HhChoice("Tap directly", "Tap what you want to click. Hold to right-click.", touch == TouchMode.DIRECT) {
                    touch = TouchMode.DIRECT
                    prefs.touchMode = touch
                }
                Text(
                    "Both: tap with two fingers to right-click, slide two fingers to scroll, pinch to zoom.",
                    color = TvMuted,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
            },
            second = {
                HhHeading("Sound and microphone")
                TvOnOffToggleCard(
                    title = "Computer sound",
                    description = "Play the computer's sound here, on the speaker or your headphones.",
                    checked = sound,
                    onToggle = {
                        sound = !sound
                        prefs.sound = sound
                    },
                )
                TvOnOffToggleCard(
                    title = "Microphone",
                    description = if (micRefused) {
                        "Android blocked the microphone. Allow it for TVComp Mobile in the app's permissions."
                    } else {
                        "Let the computer hear you, for calls and meetings. Only while you are connected."
                    },
                    checked = mic,
                    onToggle = {
                        if (mic) {
                            mic = false
                            prefs.microphone = false
                        } else {
                            askMic.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                )
                HhHeading("Display and keys")
                TvOnOffToggleCard(
                    title = "Larger text on a phone screen",
                    description = "Asks the computer to draw text and buttons bigger. Not used in desktop mode.",
                    checked = large,
                    onToggle = {
                        large = !large
                        prefs.largeText = large
                    },
                )
                TvButton("Keyboard and Special keys", onKeyboard, modifier = Modifier.fillMaxWidth())
                Text("Changes apply the next time you connect.", color = TvMuted, fontSize = 14.sp)
            },
        )
    }
}

@Composable
private fun HhHeading(text: String) {
    Text(text, color = TvWhite, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun HhChoice(title: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) TvElevated else TvPanel)
            .border(if (selected) 2.dp else 1.dp, if (selected) UxVolt else GlassBorderSubtle, shape)
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Text(if (selected) "$title (selected)" else title, color = TvWhite, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(detail, color = TvMuted, fontSize = 14.sp, lineHeight = 20.sp)
    }
}

/** Full screen while a computer is shown on the phone itself; a desktop mode keeps its own bars. */
@Composable
internal fun HandheldSessionWindow(refreshTick: Int) {
    val activity = LocalActivity.current ?: return
    val config = LocalConfiguration.current
    LaunchedEffect(refreshTick, config) {
        HandheldSession.desktop = DesktopMode.isActive(activity, HandheldPrefs(activity).screenMode)
        RdpSessionView.active?.requestWindowMatch()
    }
    val desktop = HandheldSession.desktop
    DisposableEffect(desktop) {
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (!desktop) {
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { bars.show(WindowInsetsCompat.Type.systemBars()) }
    }
    DisposableEffect(Unit) { onDispose { KeyLatch.keys.clear() } }
}

/** Buttons over the remote screen. Desktop mode keeps only Menu, so nothing covers the desktop. */
@Composable
internal fun BoxScope.HandheldSessionControls(onMenu: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val prefs = remember { HandheldPrefs(context) }
    val imeBottom = WindowInsets.ime.getBottom(density)
    val typing = imeBottom > 0
    val keyRow = 52.dp
    LaunchedEffect(imeBottom) {
        val row = if (typing) with(density) { keyRow.roundToPx() } else 0
        RdpSessionView.active?.setCoveredBottom(imeBottom + row)
    }
    var wasTyping by remember { mutableStateOf(false) }
    LaunchedEffect(typing) {
        if (wasTyping && !typing) RdpSessionView.active?.onScreenKeyboardClosed()
        wasTyping = typing
    }
    // The bar shrinks to one small button so it does not cover the computer's own tabs and title bars.
    var open by remember { mutableStateOf(true) }
    LaunchedEffect(open, typing, HandheldSession.touchMode) {
        if (open && !typing) {
            delay(6000)
            open = false
        }
    }
    Row(
        Modifier
            .align(Alignment.TopCenter)
            .windowInsetsPadding(WindowInsets.displayCutout)
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(50))
            .background(Color(0xB3101118))
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!open && !typing) {
            HhKey(if (HandheldSession.microphoneOn) "\u2022\u2022\u2022 Mic on" else "\u2022\u2022\u2022") { open = true }
            return@Row
        }
        if (!HandheldSession.desktop) {
            HhKey(if (typing) "Hide keyboard" else "Keyboard") {
                if (typing) RdpSessionView.active?.hideScreenKeyboard() else RdpSessionView.active?.showScreenKeyboard()
            }
            HhKey(if (HandheldSession.touchMode == TouchMode.TOUCHPAD) "Touchpad" else "Tap") {
                val next = if (HandheldSession.touchMode == TouchMode.TOUCHPAD) TouchMode.DIRECT else TouchMode.TOUCHPAD
                HandheldSession.touchMode = next
                prefs.touchMode = next
            }
        }
        if (HandheldSession.microphoneOn) {
            Text("Mic on", color = UxCoral, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp))
        }
        HhKey("Menu", onClick = onMenu)
    }
    if (typing) {
        val ext = RdpKeyMapper.KBD_EXT
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .imePadding()
                .fillMaxWidth()
                .height(keyRow)
                .background(Color(0xF2101118))
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HhLatch("Ctrl", RdpKeyMapper.VK_LCONTROL)
            HhLatch("Alt", RdpKeyMapper.VK_LMENU)
            HhLatch("Shift", RdpKeyMapper.VK_LSHIFT)
            HhLatch("Win", RdpKeyMapper.VK_LWIN or ext)
            listOf(
                "Esc" to RdpKeyMapper.VK_ESCAPE,
                "Tab" to RdpKeyMapper.VK_TAB,
                "\u2190" to (RdpKeyMapper.VK_LEFT or ext),
                "\u2191" to (RdpKeyMapper.VK_UP or ext),
                "\u2193" to (RdpKeyMapper.VK_DOWN or ext),
                "\u2192" to (RdpKeyMapper.VK_RIGHT or ext),
                "Del" to (RdpKeyMapper.VK_DELETE or ext),
                "Home" to (RdpKeyMapper.VK_HOME or ext),
                "End" to (RdpKeyMapper.VK_END or ext),
                "PgUp" to (RdpKeyMapper.VK_PRIOR or ext),
                "PgDn" to (RdpKeyMapper.VK_NEXT or ext),
            ).forEach { (label, vk) -> HhKey(label) { RdpSessionView.active?.tapKey(vk) } }
            for (n in 1..12) HhKey("F$n") { RdpSessionView.active?.tapKey(0x6F + n) }
        }
    }
}

@Composable
private fun HhLatch(label: String, vk: Int) =
    HhKey(label, on = vk in KeyLatch.keys) { KeyLatch.toggle(vk) }

@Composable
private fun HhKey(label: String, on: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (on) UxVolt else Color.Transparent)
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (on) TvInk else TvWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}