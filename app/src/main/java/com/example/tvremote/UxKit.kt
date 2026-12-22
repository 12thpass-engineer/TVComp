package com.example.tvremote

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class GearKind { Keyboard, Mouse }

enum class UxGlyphKind { Keyboard, Mouse, Tv, Check, Warn, Lock }

/**
 * Vector glyph drawn with Canvas strokes (no icon dependency). Drawn in a 24-dp-style
 * unit box; the caller controls the size through [modifier] (defaults to 24.dp).
 */
@Composable
internal fun UxGlyph(
    kind: UxGlyphKind,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.size(24.dp)) {
        val w = size.width
        val h = size.height
        val strokeW = size.minDimension * 0.09f
        val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (kind) {
            UxGlyphKind.Keyboard -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.06f, h * 0.24f),
                    size = Size(w * 0.88f, h * 0.52f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke,
                )
                val dot = strokeW * 0.55f
                for (x in listOf(0.25f, 0.42f, 0.58f, 0.75f)) {
                    drawCircle(color = color, radius = dot, center = Offset(w * x, h * 0.40f))
                    drawCircle(color = color, radius = dot, center = Offset(w * x, h * 0.56f))
                }
                drawLine(
                    color = color,
                    start = Offset(w * 0.34f, h * 0.68f),
                    end = Offset(w * 0.66f, h * 0.68f),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
            }
            UxGlyphKind.Mouse -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.28f, h * 0.08f),
                    size = Size(w * 0.44f, h * 0.84f),
                    cornerRadius = CornerRadius(w * 0.22f, w * 0.22f),
                    style = stroke,
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.5f, h * 0.08f),
                    end = Offset(w * 0.5f, h * 0.38f),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.28f, h * 0.38f),
                    end = Offset(w * 0.72f, h * 0.38f),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
            }
            UxGlyphKind.Tv -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.08f, h * 0.16f),
                    size = Size(w * 0.84f, h * 0.58f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke,
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.5f, h * 0.74f),
                    end = Offset(w * 0.3f, h * 0.9f),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.5f, h * 0.74f),
                    end = Offset(w * 0.7f, h * 0.9f),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
            }
            UxGlyphKind.Check -> {
                drawCircle(
                    color = color,
                    radius = w * 0.42f,
                    center = Offset(w * 0.5f, h * 0.5f),
                    style = stroke,
                )
                val path = Path().apply {
                    moveTo(w * 0.28f, h * 0.52f)
                    lineTo(w * 0.44f, h * 0.68f)
                    lineTo(w * 0.73f, h * 0.36f)
                }
                drawPath(path = path, color = color, style = stroke)
            }
            UxGlyphKind.Warn -> {
                val tri = Path().apply {
                    moveTo(w * 0.5f, h * 0.1f)
                    lineTo(w * 0.92f, h * 0.86f)
                    lineTo(w * 0.08f, h * 0.86f)
                    close()
                }
                drawPath(path = tri, color = color, style = stroke)
                drawLine(
                    color = color,
                    start = Offset(w * 0.5f, h * 0.40f),
                    end = Offset(w * 0.5f, h * 0.62f),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
                drawCircle(color = color, radius = strokeW * 0.6f, center = Offset(w * 0.5f, h * 0.74f))
            }
            UxGlyphKind.Lock -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.2f, h * 0.45f),
                    size = Size(w * 0.6f, h * 0.45f),
                    cornerRadius = CornerRadius(w * 0.1f, w * 0.1f),
                    style = stroke,
                )
                val shackle = Path().apply {
                    moveTo(w * 0.32f, h * 0.46f)
                    lineTo(w * 0.32f, h * 0.3f)
                    quadraticBezierTo(w * 0.32f, h * 0.1f, w * 0.5f, h * 0.1f)
                    quadraticBezierTo(w * 0.68f, h * 0.1f, w * 0.68f, h * 0.3f)
                    lineTo(w * 0.68f, h * 0.46f)
                }
                drawPath(path = shackle, color = color, style = stroke)
            }
        }
    }
}

/**
 * Rounded status chip for a connected (or not yet connected) keyboard / mouse.
 * Border turns [UxMint] when [connected]; the status dot blinks while waiting.
 */
@Composable
internal fun GearChip(
    kind: GearKind,
    connected: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    val borderColor = if (connected) UxMint else GlassBorderSubtle
    val statusColor = if (connected) UxMint else UxCoral
    val label = when (kind) {
        GearKind.Keyboard -> "Keyboard"
        GearKind.Mouse -> "Mouse"
    }
    val glyph = when (kind) {
        GearKind.Keyboard -> UxGlyphKind.Keyboard
        GearKind.Mouse -> UxGlyphKind.Mouse
    }

    // Always composed (not conditional) so the composition stays stable when [connected] toggles.
    val transition = rememberInfiniteTransition(label = "gearChipDot")
    val blink by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1300),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "gearChipBlink",
    )
    val dotAlpha = if (connected) 1f else blink

    Row(
        modifier
            .clip(shape)
            .background(TvElevated, shape)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UxGlyph(kind = glyph, color = TvWhite, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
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
            text = if (connected) "Connected" else "Waiting",
            color = statusColor,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

/**
 * Segmented progress bar. Segments 1..[current] (1-based) are lit Volt, the rest are dim.
 */
@Composable
internal fun StepBar(
    current: Int,
    total: Int,
    modifier: Modifier = Modifier,
) {
    if (total <= 0) return
    val shape = RoundedCornerShape(3.dp)
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (i in 0 until total) {
            val lit = i < current
            Box(
                Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(shape)
                    .background(if (lit) UxVolt else Color(0xFF2B2B3B), shape),
            )
        }
    }
}

/**
 * Coral-tinted warning box for required-step messages.
 */
@Composable
internal fun RequiredNotice(
    text: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .clip(shape)
            .background(UxCoral.copy(alpha = 0.14f), shape)
            .border(1.dp, UxCoral, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UxGlyph(kind = UxGlyphKind.Warn, color = UxCoral, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            text = text,
            color = TvWhite,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
