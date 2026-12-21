package com.netsentry.app.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class PowerState { Off, Connecting, On }

/**
 * The signature control: a "sentinel shield" with a radar inside. Off: an ink shield outline over faint
 * range rings. Connecting: a radar beam sweeps the shield. On: the shield fills with teal and sends a
 * shield-shaped ping outward every ~2.6s. Infinite animations only exist in the state that needs them,
 * so an idle dashboard costs no frames.
 */
@Composable
fun PowerButton(state: PowerState, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 168.dp) {
    val c = NetSentry.colors
    val haptics = rememberHaptics()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && !NetSentry.reduceMotion) 0.95f else 1f, Motion.press(), label = "press")
    val fill by animateColorAsState(
        if (state == PowerState.On) c.primary else Color.Transparent,
        Motion.emphasized(Motion.LONG),
        label = "fill",
    )
    val ink by animateColorAsState(
        when (state) {
            PowerState.Off -> c.text
            PowerState.Connecting -> c.accentInk
            PowerState.On -> c.onPrimary
        },
        Motion.emphasized(Motion.LONG),
        label = "ink",
    )
    val stateLabel = stringResource(
        when (state) {
            PowerState.Off -> R.string.power_state_off
            PowerState.Connecting -> R.string.power_state_connecting
            PowerState.On -> R.string.power_state_on
        },
    )
    val description = stringResource(R.string.power_description)

    // Extra room around the shield for the ping.
    Box(modifier.size(size * PULSE_ROOM), contentAlignment = Alignment.Center) {
        if (state == PowerState.On && !NetSentry.reduceMotion) ShieldPing(c.accentInk)
        Box(
            Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(ShieldShape)
                .clickable(
                    source,
                    indication = remember(state, c) { glow(if (state == PowerState.On) c.onPrimary else c.accentInk) },
                    role = Role.Button,
                ) {
                    // Turning protection on confirms; turning it off (or cancelling a start) rejects.
                    if (state == PowerState.Off) haptics.confirm() else haptics.reject()
                    onClick()
                }
                .semantics {
                    contentDescription = description
                    stateDescription = stateLabel
                    role = Role.Button
                },
            contentAlignment = Alignment.Center,
        ) {
            val outline = if (state == PowerState.Off) c.text else c.outline
            val rings = if (state == PowerState.On) c.onPrimary.copy(alpha = 0.18f) else c.outline
            val shield = remember { Path() }
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 2.dp.toPx()
                shield.shield(this.size.width, this.size.height)
                drawPath(shield, fill)
                drawRangeRings(rings)
                if (state != PowerState.On) {
                    drawPath(shield, outline, style = Stroke(stroke, join = StrokeJoin.Round))
                }
            }
            if (state == PowerState.Connecting) RadarSweep(c.accentInk, NetSentry.reduceMotion)
            val lift = size * ICON_LIFT
            Icon(
                painterResource(R.drawable.ph_power),
                null,
                Modifier.size(size * ICON_RATIO).graphicsLayer { translationY = -lift.toPx() },
                tint = ink,
            )
        }
    }
}

/** Two faint range rings and a cross-hair: the radar scope behind the icon. */
private fun DrawScope.drawRangeRings(color: Color) {
    val hair = 1.dp.toPx()
    val o = center.copy(y = size.height * SCOPE_CENTER)
    drawCircle(color, radius = size.minDimension * 0.30f, center = o, style = Stroke(hair))
    drawCircle(color, radius = size.minDimension * 0.18f, center = o, style = Stroke(hair))
    val tick = size.minDimension * 0.06f
    val r = size.minDimension * 0.30f
    drawLine(color, o.copy(x = o.x - r - tick), o.copy(x = o.x - r + tick), hair)
    drawLine(color, o.copy(x = o.x + r - tick), o.copy(x = o.x + r + tick), hair)
    drawLine(color, o.copy(y = o.y - r - tick), o.copy(y = o.y - r + tick), hair)
    drawLine(color, o.copy(y = o.y + r - tick), o.copy(y = o.y + r + tick), hair)
}

@Composable
private fun RadarSweep(color: Color, reduceMotion: Boolean) {
    // Rotation is read inside the draw lambda, so sweeping only redraws.
    val rotation = if (reduceMotion) {
        null
    } else {
        rememberInfiniteTransition("radar").animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), "sweep")
    }
    val shield = remember { Path() }
    Canvas(Modifier.fillMaxSize()) {
        shield.shield(size.width, size.height)
        val stroke = 2.dp.toPx()
        val o = center.copy(y = size.height * SCOPE_CENTER)
        clipPath(shield) {
            rotate(rotation?.value ?: 0f, o) {
                // The beam trails behind its leading edge at 90 degrees.
                drawArc(
                    Brush.sweepGradient(
                        0f to Color.Transparent,
                        0.25f to color.copy(alpha = 0.45f),
                        0.2501f to Color.Transparent,
                        center = o,
                    ),
                    startAngle = 0f,
                    sweepAngle = 90f,
                    useCenter = true,
                    topLeft = o.copy(x = o.x - size.maxDimension, y = o.y - size.maxDimension),
                    size = Size(size.maxDimension * 2, size.maxDimension * 2),
                )
            }
        }
        drawPath(shield, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun ShieldPing(color: Color) {
    val transition = rememberInfiniteTransition("ping")
    val p by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = 2600
                0f at 0
                1f at 1500 using Motion.Emphasized
                1f at 2600
            },
            RepeatMode.Restart,
        ),
        label = "ping",
    )
    val shield = remember { Path() }
    Canvas(Modifier.fillMaxSize()) {
        // Draw the shield at button size, centred, then grow it out into the spare room.
        val base = size.minDimension / PULSE_ROOM
        val inset = (size.minDimension - base) / 2
        shield.shield(base, base, inset, inset)
        scale(1f + (PULSE_ROOM - 1f) * p, center) {
            drawPath(shield, color.copy(alpha = 0.4f * (1f - p)), style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
        }
    }
}

/** NetSentry's shield silhouette in a w x h box, offset by (dx, dy). Resets the path first. */
private fun Path.shield(w: Float, h: Float, dx: Float = 0f, dy: Float = 0f) {
    reset()
    fun x(f: Float) = dx + w * f
    fun y(f: Float) = dy + h * f
    moveTo(x(0.5f), y(0.03f))
    cubicTo(x(0.63f), y(0.11f), x(0.77f), y(0.15f), x(0.91f), y(0.16f))
    cubicTo(x(0.95f), y(0.165f), x(0.96f), y(0.19f), x(0.96f), y(0.23f))
    cubicTo(x(0.95f), y(0.55f), x(0.82f), y(0.80f), x(0.5f), y(0.97f))
    cubicTo(x(0.18f), y(0.80f), x(0.05f), y(0.55f), x(0.04f), y(0.23f))
    cubicTo(x(0.04f), y(0.19f), x(0.05f), y(0.165f), x(0.09f), y(0.16f))
    cubicTo(x(0.23f), y(0.15f), x(0.37f), y(0.11f), x(0.5f), y(0.03f))
    close()
}

private val ShieldShape = GenericShape { s, _ -> shield(s.width, s.height) }

private const val PULSE_ROOM = 1.3f
private const val ICON_RATIO = 0.28f
private const val ICON_LIFT = 0.03f
private const val SCOPE_CENTER = 0.47f
