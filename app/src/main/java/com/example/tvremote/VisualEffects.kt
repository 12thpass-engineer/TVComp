package com.example.tvremote

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.net.Uri
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

internal object TvUiSoundEffects {
    private const val FOCUS_POP_VOLUME = 0.14f
    private const val SELECT_POP_VOLUME = 0.22f
    private const val MIN_GAP_MS = 32L

    @Volatile var enabled: Boolean = true

    private val lock = Any()
    private var pool: SoundPool? = null
    private var focusSoundId: Int = 0
    private var selectSoundId: Int = 0
    private var focusLoaded: Boolean = false
    private var selectLoaded: Boolean = false
    private var lastPlayedMs: Long = 0L

    internal fun shouldPlayUiSound(
        enabled: Boolean,
        loaded: Boolean,
        nowMs: Long,
        lastPlayedMs: Long,
        minIntervalMs: Long = MIN_GAP_MS,
    ): Boolean {
        if (!enabled || !loaded) return false
        return lastPlayedMs <= 0L || (nowMs - lastPlayedMs) >= minIntervalMs
    }

    fun preload(context: Context) {
        synchronized(lock) {
            ensurePoolLocked(context.applicationContext)
        }
    }

    fun playFocusPop(context: Context) {
        playInternal(context, isSelect = false, volume = FOCUS_POP_VOLUME)
    }

    fun playSelectPop(context: Context) {
        playInternal(context, isSelect = true, volume = SELECT_POP_VOLUME)
    }

    fun release() {
        synchronized(lock) {
            runCatching { pool?.release() }
            pool = null
            focusSoundId = 0
            selectSoundId = 0
            focusLoaded = false
            selectLoaded = false
            lastPlayedMs = 0L
        }
    }

    private fun playInternal(context: Context, isSelect: Boolean, volume: Float) {
        val now = SystemClock.elapsedRealtime()
        val sp: SoundPool
        val sid: Int
        synchronized(lock) {
            val p = ensurePoolLocked(context.applicationContext) ?: return
            sid = if (isSelect) selectSoundId else focusSoundId
            val loaded = if (isSelect) selectLoaded else focusLoaded
            if (!shouldPlayUiSound(enabled, loaded && sid != 0, now, lastPlayedMs)) return
            lastPlayedMs = now
            sp = p
        }
        runCatching {
            sp.play(sid, volume, volume, 1, 0, 1.0f)
        }
    }

    private fun ensurePoolLocked(appContext: Context): SoundPool? {
        pool?.let { return it }
        return runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val created = SoundPool.Builder()
                .setMaxStreams(3)
                .setAudioAttributes(attrs)
                .build()
            created.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    synchronized(lock) {
                        if (sampleId == focusSoundId) focusLoaded = true
                        if (sampleId == selectSoundId) selectLoaded = true
                    }
                }
            }
            focusSoundId = created.load(appContext, R.raw.ui_focus_pop, 1)
            selectSoundId = created.load(appContext, R.raw.ui_select_pop, 1)
            pool = created
            created
        }.getOrNull()
    }
}

// Calm, high-legibility 10-foot Android TV surface & accent tokens (TVComp)
internal data class TvUiMetrics(
    val screenWidthDp: Int,
    val screenHeightDp: Int,
    val fontScale: Float,
    val compactWidth: Boolean,
    val compactHeight: Boolean,
    val compact: Boolean,
    val screenHDp: Int,
    val screenVDp: Int,
    val railWidthDp: Int,
    val showWizardSummary: Boolean,
    val titleScale: Float,
)

internal fun computeTvUiMetrics(
    screenWidthDp: Int,
    screenHeightDp: Int,
    fontScale: Float,
): TvUiMetrics {
    val safeW = screenWidthDp.coerceAtLeast(320)
    val safeH = screenHeightDp.coerceAtLeast(320)
    val fs = fontScale.coerceAtLeast(0.85f)
    val compactWidth = safeW < 880 || fs > 1.2f
    val compactHeight = safeH < 500 || fs > 1.12f
    val compact = compactWidth || compactHeight
    val titleScale = when {
        fs > 1.15f -> (1.15f / fs).coerceAtLeast(0.72f)
        safeH < 480 -> 0.88f
        else -> 1f
    }
    return TvUiMetrics(
        screenWidthDp = safeW,
        screenHeightDp = safeH,
        fontScale = fs,
        compactWidth = compactWidth,
        compactHeight = compactHeight,
        compact = compact,
        screenHDp = when {
            safeW < 760 -> 18
            compactWidth -> 24
            else -> 38
        },
        screenVDp = when {
            safeH < 460 -> 10
            compactHeight -> 14
            else -> 18
        },
        railWidthDp = when {
            safeW < 760 -> 184
            compactWidth -> 196
            else -> 222
        },
        showWizardSummary = safeW >= 720 && !(safeW < 840 && fs > 1.25f),
        titleScale = titleScale,
    )
}

internal data class TvUiSpec(
    val metrics: TvUiMetrics,
) {
    val screenWidthDp: Int get() = metrics.screenWidthDp
    val screenHeightDp: Int get() = metrics.screenHeightDp
    val fontScale: Float get() = metrics.fontScale
    val compactWidth: Boolean get() = metrics.compactWidth
    val compactHeight: Boolean get() = metrics.compactHeight
    val compact: Boolean get() = metrics.compact
    val screenH: Dp get() = metrics.screenHDp.dp
    val screenV: Dp get() = metrics.screenVDp.dp
    val railWidth: Dp get() = metrics.railWidthDp.dp
    val showWizardSummary: Boolean get() = metrics.showWizardSummary
    val titleScale: Float get() = metrics.titleScale

    fun headingSp(base: Float): TextUnit = (base * titleScale).sp
}

@Composable
internal fun rememberTvUiSpec(): TvUiSpec {
    val cfg = LocalConfiguration.current
    return remember(cfg.screenWidthDp, cfg.screenHeightDp, cfg.fontScale) {
        TvUiSpec(
            computeTvUiMetrics(
                screenWidthDp = cfg.screenWidthDp,
                screenHeightDp = cfg.screenHeightDp,
                fontScale = cfg.fontScale,
            ),
        )
    }
}
internal val TvInk = Color(0xFF07070B)
internal val TvPanel = Color(0xFF12121A)
internal val TvElevated = Color(0xFF1C1C28)
internal val GlassSurface = TvPanel
internal val GlassSurfaceElevated = TvElevated
internal val GlassBorderSubtle = Color(0xFF34344A)

internal val TvBlue = Color(0xFFD8FF3D)
internal val TvSkyFocus = Color(0xFFD8FF3D)
internal val TvWhite = Color(0xFFF5F5FA)
internal val TvMuted = Color(0xFFA3A3B8)

// "Punchy dark" accent palette used by UxKit / UxBackground
internal val UxCyan = Color(0xFF27E1FF)
internal val UxCoral = Color(0xFFFF5C4D)
internal val UxVolt = Color(0xFFD8FF3D)
internal val UxMint = Color(0xFF3DFFA2)

internal val TvGreenBg = Color(0xE0133429)
internal val TvGreen = Color(0xFF3DFFA2)
internal val TvAmberBg = Color(0xE0312510)
internal val TvAmber = Color(0xFFFF5C4D)
internal val TvRedBg = Color(0xEC2E1318)
internal val TvRed = Color(0xFFFF5C4D)
internal val TvOffTrack = Color(0xCC213244)

/**
 * Calm, restrained non-session background representing a direct local TV-to-computer link.
 * Avoids datacenter/cloud imagery and bright contrast spikes so focus rings and text remain
 * effortless to read at 10 feet. Automatically falls back to a static scene when system
 * animations are disabled or when [playing] is false during an active RDP session.
 */
@Composable
internal fun CalmTvBackground(
    playing: Boolean,
    modifier: Modifier = Modifier,
) {
    val animatorsEnabled = remember {
        runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
    }
    val animate = playing && animatorsEnabled

    val pulseAlpha = if (animate) {
        val transition = rememberInfiniteTransition(label = "calmBg")
        val value by transition.animateFloat(
            initialValue = 0.04f,
            targetValue = 0.11f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 7000, easing = EaseInOutSine),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "calmGlow",
        )
        value
    } else {
        0.06f
    }

    val linkDrift = if (animate) {
        val transition = rememberInfiniteTransition(label = "calmBgDrift")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "linkPhase",
        )
        value
    } else {
        0.25f
    }

    Box(
        modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF060E18),
                        Color(0xFF0B1929),
                        Color(0xFF07111D),
                    ),
                ),
            ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Soft low-contrast radial ambiance in top-right and bottom-left
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(TvSkyFocus.copy(alpha = pulseAlpha), Color.Transparent),
                    center = Offset(w * 0.78f, h * 0.24f),
                    radius = w * 0.42f,
                ),
                radius = w * 0.42f,
                center = Offset(w * 0.78f, h * 0.24f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF60A5FA).copy(alpha = pulseAlpha * 0.75f), Color.Transparent),
                    center = Offset(w * 0.18f, h * 0.82f),
                    radius = w * 0.36f,
                ),
                radius = w * 0.36f,
                center = Offset(w * 0.18f, h * 0.82f),
            )

            // Subtle TV-to-computer local network motif on the right edge, very low contrast
            val tvCenter = Offset(w * 0.82f, h * 0.74f)
            val pcCenter = Offset(w * 0.90f, h * 0.62f)

            for (ring in 1..3) {
                val radius = w * (0.05f + ring * 0.045f)
                drawCircle(
                    color = TvBlue.copy(alpha = 0.045f - ring * 0.009f),
                    radius = radius,
                    center = tvCenter,
                    style = Stroke(width = 1.2.dp.toPx()),
                )
            }

            drawLine(
                color = TvBlue.copy(alpha = 0.08f),
                start = tvCenter,
                end = pcCenter,
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(
                    floatArrayOf(10.dp.toPx(), 10.dp.toPx()),
                    phase = -linkDrift * 40.dp.toPx(),
                ),
            )
            drawCircle(
                color = TvBlue.copy(alpha = 0.10f),
                radius = 4.dp.toPx(),
                center = tvCenter,
            )
            drawCircle(
                color = TvBlue.copy(alpha = 0.10f),
                radius = 4.dp.toPx(),
                center = pcCenter,
            )
        }

        // Consistent subtle vignette scrim for predictable 10-foot text contrast
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0x52050B14),
                            Color(0x2E07101B),
                            Color(0x66050B14),
                        ),
                    ),
                ),
        )
    }
}

/**
 * Looping dark-blue datacenter video background (`res/raw/datacenter_bg.mp4`) shown behind every
 * non-session TVComp screen (`playing = !SessionState.connected`). Uses [TextureView] + [MediaPlayer],
 * pauses/releases cleanly during an active RDP session or app pause, and falls back to
 * [CalmTvBackground] while loading or if the device media codec is unavailable.
 */
@Composable
internal fun DatacenterVideoBackground(
    playing: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var videoFailed by remember { mutableStateOf(false) }
    var videoReady by remember { mutableStateOf(false) }
    val videoAlpha by animateFloatAsState(
        targetValue = if (playing && videoReady && !videoFailed) 1f else 0f,
        animationSpec = tween(durationMillis = 450),
        label = "bgVideoAlpha",
    )

    Box(modifier.fillMaxSize()) {
        if (playing && (videoFailed || !videoReady)) {
            CalmTvBackground(playing = true)
        }

        if (playing && !videoFailed) {
            val playerHolder = remember { arrayOfNulls<MediaPlayer>(1) }
            val surfaceHolder = remember { arrayOfNulls<Surface>(1) }

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    val mp = playerHolder[0] ?: return@LifecycleEventObserver
                    when (event) {
                        Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                            runCatching { if (mp.isPlaying) mp.pause() }
                        }
                        Lifecycle.Event.ON_RESUME -> {
                            runCatching { if (!mp.isPlaying) mp.start() }
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                    playerHolder[0]?.let { mp ->
                        runCatching { mp.stop() }
                        runCatching { mp.release() }
                    }
                    playerHolder[0] = null
                    surfaceHolder[0]?.release()
                    surfaceHolder[0] = null
                    videoReady = false
                }
            }

            AndroidView(
                modifier = Modifier.fillMaxSize().alpha(videoAlpha),
                factory = { ctx ->
                    fun applyCenterCrop(tv: TextureView, vw: Int, vh: Int) {
                        val viewW = tv.width.toFloat()
                        val viewH = tv.height.toFloat()
                        if (viewW <= 0f || viewH <= 0f || vw <= 0 || vh <= 0) return
                        val scale = maxOf(viewW / vw.toFloat(), viewH / vh.toFloat())
                        val scaledW = vw * scale
                        val scaledH = vh * scale
                        val matrix = Matrix().apply {
                            setScale(scaledW / viewW, scaledH / viewH, viewW / 2f, viewH / 2f)
                        }
                        tv.setTransform(matrix)
                    }

                    TextureView(ctx).apply {
                        isOpaque = true
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                val surf = Surface(st)
                                surfaceHolder[0] = surf
                                try {
                                    val mp = MediaPlayer()
                                    playerHolder[0] = mp
                                    val uri = Uri.parse("android.resource://${context.packageName}/${R.raw.datacenter_bg}")
                                    mp.setDataSource(ctx, uri)
                                    mp.setSurface(surf)
                                    mp.isLooping = true
                                    mp.setVolume(0f, 0f)
                                    mp.setOnVideoSizeChangedListener { _, vw, vh ->
                                        applyCenterCrop(this@apply, vw, vh)
                                    }
                                    mp.setOnPreparedListener { prepared ->
                                        applyCenterCrop(this@apply, prepared.videoWidth, prepared.videoHeight)
                                        videoReady = true
                                        prepared.start()
                                    }
                                    mp.setOnErrorListener { _, _, _ ->
                                        videoFailed = true
                                        true
                                    }
                                    mp.prepareAsync()
                                } catch (_: Throwable) {
                                    videoFailed = true
                                }
                            }

                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                                val mp = playerHolder[0] ?: return
                                applyCenterCrop(this@apply, mp.videoWidth, mp.videoHeight)
                            }

                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                playerHolder[0]?.let { mp ->
                                    runCatching { mp.stop() }
                                    runCatching { mp.release() }
                                }
                                playerHolder[0] = null
                                surfaceHolder[0]?.release()
                                surfaceHolder[0] = null
                                videoReady = false
                                return true
                            }

                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                        }
                    }
                },
            )

            // Balanced contrast scrim so 10-foot text & sky-blue focus rings remain crisp over video frames
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0x9A050B14),
                                Color(0x7807101B),
                                Color(0xA6050B14),
                            ),
                        ),
                    ),
            )
        }
    }
}

/**
 * Calm, standardized Android TV DPAD focus treatment:
 * - Sky-blue focus outline (`#38BDF8`), or red `#F87171` when [isError] is true.
 * - Restrained static ambient glow (no continuous rainbow spinning).
 * - Modest elevation/scale with a crisp 150ms entry animation.
 */
internal fun Modifier.tvFocusGlow(
    focused: Boolean,
    cornerRadius: Dp = 14.dp,
    popScale: Float = 1.06f,
    glowSpread: Dp = 4.dp,
    isError: Boolean = false,
    selected: Boolean = false,
    disabled: Boolean = false,
): Modifier = composed {
    val context = LocalContext.current
    var focusSoundSettled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(160L)
        focusSoundSettled = true
    }
    LaunchedEffect(focused) {
        if (focusSoundSettled && focused && !disabled) {
            TvUiSoundEffects.playFocusPop(context)
        }
    }

    val targetScale = when {
        disabled -> 1f
        focused -> popScale.coerceAtMost(1.06f)
        else -> 1f
    }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "tvFocusScale",
    )
    val glowAlpha by animateFloatAsState(
        targetValue = when {
            disabled -> 0f
            focused -> 1f
            selected || isError -> 0.45f
            else -> 0f
        },
        animationSpec = tween(durationMillis = 150),
        label = "tvFocusGlowAlpha",
    )
    val accentColor by animateColorAsState(
        targetValue = when {
            isError -> TvRed
            focused -> TvSkyFocus
            selected -> TvBlue
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = 150),
        label = "tvFocusAccent",
    )

    this
        .zIndex(if (focused) 10f else 0f)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .drawBehind {
            if (glowAlpha > 0.01f && accentColor.alpha > 0f) {
                val cr = cornerRadius.toPx()
                val spreadPx = glowSpread.coerceAtMost(10.dp).toPx()
                if (focused) {
                    // Restrained static outer halo
                    drawRoundRect(
                        color = accentColor.copy(alpha = 0.07f * glowAlpha),
                        topLeft = Offset(-spreadPx * 0.7f, -spreadPx * 0.7f),
                        size = Size(size.width + spreadPx * 1.4f, size.height + spreadPx * 1.4f),
                        cornerRadius = CornerRadius(cr + spreadPx * 0.55f, cr + spreadPx * 0.55f),
                        style = Stroke(width = spreadPx * 1.15f),
                    )
                    // Inner crisp sky-blue glow edge
                    drawRoundRect(
                        color = accentColor.copy(alpha = 0.14f * glowAlpha),
                        topLeft = Offset(-spreadPx * 0.28f, -spreadPx * 0.28f),
                        size = Size(size.width + spreadPx * 0.56f, size.height + spreadPx * 0.56f),
                        cornerRadius = CornerRadius(cr + spreadPx * 0.22f, cr + spreadPx * 0.22f),
                        style = Stroke(width = spreadPx * 0.55f),
                    )
                }
                val strokeWidth = if (focused) 2.5.dp.toPx() else 1.5.dp.toPx()
                drawRoundRect(
                    color = accentColor.copy(alpha = (if (focused) 0.96f else 0.75f) * glowAlpha),
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(width = strokeWidth),
                )
            }
        }
}

/**
 * Cheap static "punchy dark" backdrop: near-black TvInk with soft cyan (top-left),
 * coral (top-right) and volt (bottom-right) glows. Drawn once per frame with
 * radial gradients only: no blur, no infinite animations.
 */
@Composable
internal fun UxBackground(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxSize()
            .background(TvInk)
            .drawBehind {
                val w = size.width
                val h = size.height
                // Dark near-black centre fading out to the ink colour at the edges
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF0B0B12), TvInk),
                        center = Offset(w * 0.5f, h * 0.5f),
                        radius = maxOf(w, h) * 0.7f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(UxCyan.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(0f, 0f),
                        radius = w * 0.55f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(UxCoral.copy(alpha = 0.12f), Color.Transparent),
                        center = Offset(w, 0f),
                        radius = w * 0.45f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(UxVolt.copy(alpha = 0.15f), Color.Transparent),
                        center = Offset(w, h),
                        radius = w * 0.5f,
                    ),
                )
            },
    )
}

internal fun FocusRequester.requestFocusSafely(): Boolean =
    runCatching { requestFocus() }.isSuccess

internal suspend fun FocusRequester.requestFocusAfterFrame(): Boolean {
    if (requestFocusSafely()) return true
    withFrameNanos { }
    return requestFocusSafely()
}
