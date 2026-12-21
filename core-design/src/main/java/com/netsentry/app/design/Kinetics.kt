package com.netsentry.app.design

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.text.NumberFormat

/** Widest a reading column gets on tablets and unfolded foldables; phones are narrower anyway. */
val MaxContentWidth = 640.dp

/** Centres the content and caps it at [MaxContentWidth] (or [max]) on large screens. Phones: full width. */
fun Modifier.contentWidth(max: Dp = MaxContentWidth): Modifier =
    fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = max).fillMaxWidth()

/** The one press scale used everywhere: smaller feels exaggerated. */
const val PRESS_SCALE = 0.96f

/**
 * A tap with NetSentry's feel: spring scale to [PRESS_SCALE] while held (composited in a graphics
 * layer, so no relayout), the theme's scan indication and an optional haptic. Scale is skipped when
 * the system's "Remove animations" is on.
 */
@Composable
fun Modifier.pressClick(
    enabled: Boolean = true,
    role: Role? = Role.Button,
    onClickLabel: String? = null,
    haptic: HapticFeedbackType? = HapticFeedbackType.ContextClick,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed && !NetSentry.reduceMotion) PRESS_SCALE else 1f,
        Motion.press(),
        label = "press",
    )
    val feedback = LocalHapticFeedback.current
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = source,
            indication = LocalIndication.current,
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
        ) {
            haptic?.let(feedback::performHapticFeedback)
            onClick()
        }
}

/**
 * A number whose digits roll like an odometer when it changes: each digit slides up when the value
 * grows and down when it shrinks. Tabular figures keep the width steady. Screen readers get the
 * whole number once. With reduce motion on, digits simply swap.
 */
@Composable
fun RollingCounter(
    value: Long,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    compact: Boolean = false,
) {
    val format = remember { NumberFormat.getIntegerInstance() }
    val text = if (compact && value <= Int.MAX_VALUE) formatCount(value.toInt()) else format.format(value)
    val reduceMotion = NetSentry.reduceMotion
    Row(modifier.clearAndSetSemantics { contentDescription = text }) {
        text.forEachIndexed { i, ch ->
            // Keyed from the right, so 99 -> 100 rolls the existing digits instead of shifting them.
            key(text.length - i) {
                AnimatedContent(
                    ch,
                    transitionSpec = {
                        if (reduceMotion || !targetState.isDigit() || !initialState.isDigit()) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            val dir = if (targetState > initialState) 1 else -1
                            (
                                slideInVertically(Motion.emphasized(Motion.LONG)) { dir * it } +
                                    fadeIn(Motion.emphasized(Motion.MEDIUM))
                                ).togetherWith(
                                slideOutVertically(Motion.emphasized(Motion.LONG)) { -dir * it } +
                                    fadeOut(Motion.emphasized(Motion.SHORT)),
                            ).using(SizeTransform(clip = true))
                        }
                    },
                    label = "digit",
                ) { d -> androidx.compose.material3.Text(d.toString(), style = style.tabular(), color = color, maxLines = 1) }
            }
        }
    }
}

/**
 * Skeleton fill while content loads: a surface-variant block with a soft highlight sweeping across.
 * The sweep is read in the draw phase only. Static block when motion is reduced.
 */
@Composable
fun Modifier.shimmer(): Modifier {
    val c = NetSentry.colors
    val base = c.surfaceVariant
    val highlight = if (c.isDark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.7f)
    val sweep = if (NetSentry.reduceMotion) {
        null
    } else {
        rememberInfiniteTransition("shimmer").animateFloat(
            0f,
            1f,
            infiniteRepeatable(tween(SHIMMER_MS, easing = LinearEasing), RepeatMode.Restart),
            "sweep",
        )
    }
    return drawWithCache {
        val w = size.width
        onDrawBehind {
            drawRect(base)
            val p = sweep?.value ?: return@onDrawBehind
            val x = -w + 2.5f * w * p
            drawRect(
                Brush.linearGradient(
                    listOf(Color.Transparent, highlight, Color.Transparent),
                    start = Offset(x, 0f),
                    end = Offset(x + w * 0.5f, size.height),
                ),
            )
        }
    }
}

/**
 * Live beacon: a solid dot with a ring that ripples out every ~1.6s while [active]. Idle = plain dot,
 * so a stopped engine costs no frames. Pair with a text label: colour is never the only signal.
 */
@Composable
fun LiveDot(active: Boolean, modifier: Modifier = Modifier, color: Color = NetSentry.colors.accentInk, dotSize: Dp = 8.dp) {
    val c = NetSentry.colors
    val ripple = if (active && !NetSentry.reduceMotion) {
        rememberInfiniteTransition("live").animateFloat(
            0f,
            1f,
            infiniteRepeatable(tween(LIVE_MS, easing = Motion.Emphasized), RepeatMode.Restart),
            "ripple",
        )
    } else {
        null
    }
    val dot = if (active) color else c.muted
    Box(modifier.size(dotSize * 2.5f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(dotSize * 2.5f)) {
            val r = dotSize.toPx() / 2
            ripple?.value?.let { p ->
                drawCircle(dot.copy(alpha = 0.5f * (1f - p)), r + r * 1.6f * p, style = Stroke(1.5.dp.toPx()))
            }
            drawCircle(dot, r)
        }
    }
}

private const val SHIMMER_MS = 1300
private const val LIVE_MS = 1600
