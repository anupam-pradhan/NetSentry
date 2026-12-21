/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.design

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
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
 * The one big control, and the brand mark brought to life: an eye on a disc.
 * Off: an empty ring with the eye shut. Connecting: the disc fills with the sunset, the eye half opens and
 * looks from side to side while an arc circles the rim. On: the eye is wide open, blinks now and then, and
 * a ring drifts outward like a slow pulse. All motion stops with the system's reduce-motion setting.
 */
@Composable
fun PowerButton(state: PowerState, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 168.dp) {
    val c = NetSentry.colors
    val reduceMotion = NetSentry.reduceMotion
    val haptics = rememberHaptics()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && !reduceMotion) 0.95f else 1f, Motion.press(), label = "press")
    val open by animateFloatAsState(
        when (state) {
            PowerState.Off -> 0f
            PowerState.Connecting -> HALF_OPEN
            PowerState.On -> 1f
        },
        if (reduceMotion) snap() else spring(dampingRatio = 0.62f, stiffness = 180f),
        label = "open",
    )
    val fill by animateFloatAsState(
        if (state == PowerState.Off) 0f else 1f,
        if (reduceMotion) snap() else Motion.emphasized(Motion.LONG),
        label = "fill",
    )
    val still = remember { mutableFloatStateOf(1f) }
    val centred = remember { mutableFloatStateOf(0f) }
    val blink: State<Float> = if (state == PowerState.On && !reduceMotion) blinking() else still
    val gaze: State<Float> = if (state == PowerState.Connecting && !reduceMotion) lookingAround() else centred
    val stateLabel = stringResource(
        when (state) {
            PowerState.Off -> R.string.power_state_off
            PowerState.Connecting -> R.string.power_state_connecting
            PowerState.On -> R.string.power_state_on
        },
    )
    val description = stringResource(R.string.power_description)

    // Extra room around the disc for the pulse and the connecting arc.
    Box(modifier.size(size * PULSE_ROOM), contentAlignment = Alignment.Center) {
        if (!reduceMotion) {
            when (state) {
                PowerState.On -> Pulse(c.accentInk)
                PowerState.Connecting -> RimArc(c.accentInk)
                PowerState.Off -> Unit
            }
        }
        Box(
            Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .clickable(source, indication = remember(c) { glow(Color.White) }, role = Role.Button) {
                    // Turning protection on confirms; turning it off (or cancelling a start) rejects.
                    if (state == PowerState.Off) haptics.confirm() else haptics.reject()
                    onClick()
                }
                .semantics {
                    contentDescription = description
                    stateDescription = stateLabel
                    role = Role.Button
                },
        ) {
            val eye = remember { Path() }
            val ring = c.outline
            val lid = c.text
            Canvas(Modifier.fillMaxSize()) {
                val d = this.size.minDimension
                val stroke = 2.dp.toPx()
                if (fill > 0f) drawCircle(sunsetBrush(d, d), d / 2, alpha = fill)
                if (fill < 1f) drawCircle(ring, d / 2 - stroke / 2, style = Stroke(stroke), alpha = 1f - fill)
                drawEye(eye, open * blink.value, gaze.value, lid)
            }
        }
    }
}

/**
 * The eye from the brand mark, centred: a white almond, plum iris, ember pupil and one highlight. Below
 * [SHUT] it is drawn closed instead: the lower lid's curve and three lashes, in [lid].
 */
private fun DrawScope.drawEye(eye: Path, openness: Float, gaze: Float, lid: Color) {
    val w = size.minDimension * EYE_WIDTH
    val left = center.x - w / 2
    val right = center.x + w / 2
    val cy = center.y
    if (openness < SHUT) {
        val sag = w * 0.17f
        eye.reset()
        eye.moveTo(left, cy)
        eye.cubicTo(left + w * 0.21f, cy + sag, left + w * 0.79f, cy + sag, right, cy)
        val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
        drawPath(eye, lid, style = stroke)
        // Lashes hang from the lid: at a cubic's 30%, 50% and 70% the curve sits 63%, 75% and 63% of the sag down.
        val lash = w * 0.09f
        listOf(0.3f to 0.63f, 0.5f to 0.75f, 0.7f to 0.63f).forEach { (t, drop) ->
            val x = left + w * (0.21f + (t - 0.3f) * 1.45f)
            val y = cy + sag * drop + lash * 0.45f
            drawLine(lid, Offset(x, y), Offset(x + (t - 0.5f) * lash * 1.6f, y + lash), stroke.width, StrokeCap.Round)
        }
        return
    }
    val lift = w * 0.354f * openness
    eye.reset()
    eye.moveTo(left, cy)
    eye.cubicTo(left + w * 0.21f, cy - lift, left + w * 0.79f, cy - lift, right, cy)
    eye.cubicTo(left + w * 0.79f, cy + lift, left + w * 0.21f, cy + lift, left, cy)
    eye.close()
    drawPath(eye, Color.White)
    clipPath(eye) {
        val iris = Offset(center.x + gaze * w * 0.14f, cy)
        drawCircle(BrandInk, w * 0.22f, iris)
        drawCircle(SunsetOrange, w * 0.094f, iris)
        drawCircle(Color.White, w * 0.04f, Offset(iris.x + w * 0.073f, cy - w * 0.073f))
    }
}

/** 1 = open. Shuts and reopens quickly every few seconds, the way a calm eye does. */
@Composable
private fun blinking(): State<Float> = rememberInfiniteTransition("blink").animateFloat(
    initialValue = 1f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(
        keyframes {
            durationMillis = BLINK_EVERY_MS
            1f at 0
            1f at BLINK_EVERY_MS - 320
            0f at BLINK_EVERY_MS - 190 using FastOutSlowInEasing
            1f at BLINK_EVERY_MS - 20 using FastOutSlowInEasing
        },
        RepeatMode.Restart,
    ),
    label = "blink",
)

/** -1..1: the iris sweeping from one corner of the eye to the other while a connection is being set up. */
@Composable
private fun lookingAround(): State<Float> = rememberInfiniteTransition("gaze").animateFloat(
    initialValue = -1f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(tween(760, easing = FastOutSlowInEasing), RepeatMode.Reverse),
    label = "gaze",
)

/** A quarter arc circling just outside the disc: work in progress. */
@Composable
private fun RimArc(color: Color) {
    val angle by rememberInfiniteTransition("rim").animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), "angle")
    Canvas(Modifier.fillMaxSize()) {
        val stroke = 3.dp.toPx()
        val d = size.minDimension / PULSE_ROOM + stroke * 5
        rotate(angle) {
            drawArc(
                color,
                startAngle = 0f,
                sweepAngle = 80f,
                useCenter = false,
                topLeft = Offset(center.x - d / 2, center.y - d / 2),
                size = Size(d, d),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
    }
}

/** A thin ring leaving the disc and fading into the spare room, then a rest. */
@Composable
private fun Pulse(color: Color) {
    val p by rememberInfiniteTransition("pulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = 3200
                0f at 0
                1f at 1900 using Motion.Emphasized
                1f at 3200
            },
            RepeatMode.Restart,
        ),
        label = "pulse",
    )
    Canvas(Modifier.fillMaxSize()) {
        val base = size.minDimension / PULSE_ROOM / 2
        val radius = base + (size.minDimension / 2 - base) * p
        drawCircle(color.copy(alpha = 0.45f * (1f - p)), radius, style = Stroke(1.5.dp.toPx()))
    }
}

private const val PULSE_ROOM = 1.3f
private const val EYE_WIDTH = 0.62f
private const val HALF_OPEN = 0.6f
private const val SHUT = 0.14f
private const val BLINK_EVERY_MS = 5200
