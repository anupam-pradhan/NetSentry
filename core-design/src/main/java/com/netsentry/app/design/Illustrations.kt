package com.netsentry.app.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** NetSentry's own line illustrations, drawn in code: crisp at any size, themed, no bitmaps. */
enum class Art { Shield, Lock, Bell, Battery, Globe, Envelope, Radar, Grid, Search, Offline, Lists }

/**
 * A line illustration: a faint scope (rings and an orbit with two satellites) behind a glyph in
 * [tint] with a soft tinted fill. [parallax] (read in the draw/layer phase, so paging never
 * recomposes) slides the scope and glyph at different rates for depth; [floating] adds a slow bob.
 * Pops in once on first show unless motion is reduced. Decorative: hidden from screen readers.
 */
@Composable
fun Illustration(
    art: Art,
    modifier: Modifier = Modifier,
    tint: Color = NetSentry.colors.accentInk,
    parallax: () -> Float = { 0f },
    floating: Boolean = false,
) {
    val c = NetSentry.colors
    val reduceMotion = NetSentry.reduceMotion
    val enter = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, Motion.emphasized(ENTER_MS)) }
    val bob = if (floating && !reduceMotion) {
        rememberInfiniteTransition("bob").animateFloat(-1f, 1f, infiniteRepeatable(tween(BOB_MS, easing = Motion.Emphasized), RepeatMode.Reverse), "y")
    } else {
        null
    }
    val orbit = if (floating && !reduceMotion) {
        rememberInfiniteTransition("orbit").animateFloat(0f, 360f, infiniteRepeatable(tween(ORBIT_MS, easing = androidx.compose.animation.core.LinearEasing)), "a")
    } else {
        null
    }
    Box(modifier.clearAndSetSemantics {}) {
        // Back layer: scope rings drift with the page more than the glyph does.
        Canvas(
            Modifier.fillMaxSize().graphicsLayer {
                translationX = parallax() * size.width * BACK_PARALLAX
                alpha = enter.value
            },
        ) { drawOrbit(c.outline, tint, orbit?.value ?: ORBIT_REST) }
        // Front layer: the glyph, popping in and bobbing.
        Canvas(
            Modifier.fillMaxSize().graphicsLayer {
                translationX = parallax() * size.width * FRONT_PARALLAX
                translationY = (bob?.value ?: 0f) * 4.dp.toPx() + (1f - enter.value) * 10.dp.toPx()
                val s = 0.86f + 0.14f * enter.value
                scaleX = s
                scaleY = s
                alpha = enter.value
            },
        ) { drawGlyph(art, tint, c.background) }
    }
}

private fun DrawScope.drawOrbit(ring: Color, tint: Color, angle: Float) {
    val r = size.minDimension / 2
    drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.16f), tint.copy(alpha = 0f)), center, r), r)
    drawCircle(ring, r * 0.92f, style = Stroke(1.dp.toPx()))
    drawCircle(ring, r * 0.70f, style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 5.dp.toPx()))))
    // Two satellites on the outer ring, opposite each other.
    listOf(angle, angle + 180f).forEachIndexed { i, a ->
        val rad = Math.toRadians(a.toDouble())
        val p = Offset(center.x + r * 0.92f * cos(rad).toFloat(), center.y + r * 0.92f * sin(rad).toFloat())
        drawCircle(if (i == 0) tint else ring, if (i == 0) 3.dp.toPx() else 2.dp.toPx(), p)
    }
}

/** Glyphs live in the middle 56% of the box. Coordinates are fractions of the box. */
private fun DrawScope.drawGlyph(art: Art, tint: Color, hole: Color) {
    val s = size.minDimension
    val o = Offset((size.width - s) / 2, (size.height - s) / 2)
    fun p(x: Float, y: Float) = Offset(o.x + s * x, o.y + s * y)
    val line = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val wash = tint.copy(alpha = 0.14f)
    when (art) {
        Art.Shield -> {
            val path = shieldPath(p(0.5f, 0.24f), s * 0.44f, s * 0.52f)
            drawPath(path, wash)
            drawPath(path, tint, style = line)
            val check = Path().apply {
                moveTo(p(0.40f, 0.50f).x, p(0.40f, 0.50f).y)
                lineTo(p(0.47f, 0.57f).x, p(0.47f, 0.57f).y)
                lineTo(p(0.61f, 0.43f).x, p(0.61f, 0.43f).y)
            }
            drawPath(check, tint, style = line)
        }
        Art.Lock -> {
            drawRoundRect(wash, p(0.33f, 0.45f), Size(s * 0.34f, s * 0.28f), CornerRadius(s * 0.05f))
            drawRoundRect(tint, p(0.33f, 0.45f), Size(s * 0.34f, s * 0.28f), CornerRadius(s * 0.05f), style = line)
            drawArc(tint, 180f, 180f, false, p(0.39f, 0.29f), Size(s * 0.22f, s * 0.30f), style = line)
            drawLine(tint, p(0.39f, 0.44f), p(0.39f, 0.45f), line.width, StrokeCap.Round)
            drawLine(tint, p(0.61f, 0.44f), p(0.61f, 0.45f), line.width, StrokeCap.Round)
            drawCircle(tint, s * 0.025f, p(0.5f, 0.57f))
            drawLine(tint, p(0.5f, 0.58f), p(0.5f, 0.64f), line.width, StrokeCap.Round)
        }
        Art.Bell -> {
            val bell = Path().apply {
                moveTo(p(0.30f, 0.66f).x, p(0.30f, 0.66f).y)
                cubicTo(p(0.36f, 0.58f).x, p(0.36f, 0.58f).y, p(0.34f, 0.50f).x, p(0.34f, 0.50f).y, p(0.36f, 0.42f).x, p(0.36f, 0.42f).y)
                cubicTo(p(0.39f, 0.31f).x, p(0.39f, 0.31f).y, p(0.61f, 0.31f).x, p(0.61f, 0.31f).y, p(0.64f, 0.42f).x, p(0.64f, 0.42f).y)
                cubicTo(p(0.66f, 0.50f).x, p(0.66f, 0.50f).y, p(0.64f, 0.58f).x, p(0.64f, 0.58f).y, p(0.70f, 0.66f).x, p(0.70f, 0.66f).y)
                close()
            }
            drawPath(bell, wash)
            drawPath(bell, tint, style = line)
            drawArc(tint, 20f, 140f, false, p(0.44f, 0.64f), Size(s * 0.12f, s * 0.08f), style = line)
            drawLine(tint, p(0.5f, 0.27f), p(0.5f, 0.31f), line.width, StrokeCap.Round)
            // One quiet signal arc: a single, calm notification.
            drawArc(tint.copy(alpha = 0.6f), -60f, 50f, false, p(0.56f, 0.24f), Size(s * 0.20f, s * 0.20f), style = line)
        }
        Art.Battery -> {
            drawRoundRect(tint, p(0.36f, 0.30f), Size(s * 0.28f, s * 0.44f), CornerRadius(s * 0.05f), style = line)
            drawRoundRect(tint, p(0.45f, 0.25f), Size(s * 0.10f, s * 0.04f), CornerRadius(s * 0.01f))
            drawRoundRect(tint.copy(alpha = 0.35f), p(0.40f, 0.48f), Size(s * 0.20f, s * 0.22f), CornerRadius(s * 0.02f))
            val bolt = Path().apply {
                moveTo(p(0.52f, 0.36f).x, p(0.52f, 0.36f).y)
                lineTo(p(0.45f, 0.51f).x, p(0.45f, 0.51f).y)
                lineTo(p(0.51f, 0.51f).x, p(0.51f, 0.51f).y)
                lineTo(p(0.48f, 0.64f).x, p(0.48f, 0.64f).y)
                lineTo(p(0.56f, 0.47f).x, p(0.56f, 0.47f).y)
                lineTo(p(0.50f, 0.47f).x, p(0.50f, 0.47f).y)
                close()
            }
            drawPath(bolt, tint)
        }
        Art.Globe -> {
            drawCircle(wash, s * 0.22f, p(0.5f, 0.5f))
            drawCircle(tint, s * 0.22f, p(0.5f, 0.5f), style = line)
            drawOval(tint, p(0.40f, 0.28f), Size(s * 0.20f, s * 0.44f), style = line)
            drawLine(tint, p(0.28f, 0.5f), p(0.72f, 0.5f), line.width, StrokeCap.Round)
            drawArc(tint, 200f, 140f, false, p(0.31f, 0.36f), Size(s * 0.38f, s * 0.12f), style = Stroke(1.5.dp.toPx()))
            // The phone: a pin that marks "here".
            drawCircle(hole, s * 0.05f, p(0.66f, 0.34f))
            drawCircle(tint, s * 0.035f, p(0.66f, 0.34f))
        }
        Art.Envelope -> {
            drawRoundRect(wash, p(0.28f, 0.36f), Size(s * 0.44f, s * 0.30f), CornerRadius(s * 0.03f))
            drawRoundRect(tint, p(0.28f, 0.36f), Size(s * 0.44f, s * 0.30f), CornerRadius(s * 0.03f), style = line)
            val flap = Path().apply {
                moveTo(p(0.29f, 0.38f).x, p(0.29f, 0.38f).y)
                lineTo(p(0.5f, 0.53f).x, p(0.5f, 0.53f).y)
                lineTo(p(0.71f, 0.38f).x, p(0.71f, 0.38f).y)
            }
            drawPath(flap, tint, style = line)
            // The seal: what's inside stays closed.
            drawCircle(hole, s * 0.06f, p(0.5f, 0.53f))
            drawCircle(tint, s * 0.045f, p(0.5f, 0.53f))
            drawLine(tint.copy(alpha = 0.6f), p(0.28f, 0.74f), p(0.56f, 0.74f), line.width, StrokeCap.Round)
        }
        Art.Radar -> {
            drawCircle(tint, s * 0.22f, p(0.5f, 0.5f), style = line)
            drawCircle(tint.copy(alpha = 0.5f), s * 0.12f, p(0.5f, 0.5f), style = Stroke(1.5.dp.toPx()))
            rotate(-35f, p(0.5f, 0.5f)) {
                drawArc(
                    Brush.sweepGradient(listOf(Color.Transparent, tint.copy(alpha = 0.35f)), p(0.5f, 0.5f)),
                    -90f, 90f, true, p(0.28f, 0.28f), Size(s * 0.44f, s * 0.44f),
                )
            }
            drawCircle(tint, s * 0.025f, p(0.5f, 0.5f))
            drawCircle(tint, s * 0.02f, p(0.62f, 0.38f))
        }
        Art.Grid -> {
            listOf(0.30f to 0.30f, 0.52f to 0.30f, 0.30f to 0.52f, 0.52f to 0.52f).forEachIndexed { i, (x, y) ->
                if (i == 3) drawRoundRect(wash, p(x, y), Size(s * 0.18f, s * 0.18f), CornerRadius(s * 0.04f))
                drawRoundRect(tint, p(x, y), Size(s * 0.18f, s * 0.18f), CornerRadius(s * 0.04f), style = line)
            }
        }
        Art.Search -> {
            drawCircle(wash, s * 0.14f, p(0.45f, 0.45f))
            drawCircle(tint, s * 0.14f, p(0.45f, 0.45f), style = line)
            drawLine(tint, p(0.55f, 0.55f), p(0.68f, 0.68f), line.width * 1.4f, StrokeCap.Round)
        }
        Art.Offline -> {
            drawArc(tint, 205f, 130f, false, p(0.26f, 0.34f), Size(s * 0.48f, s * 0.48f), style = line)
            drawArc(tint, 215f, 110f, false, p(0.35f, 0.43f), Size(s * 0.30f, s * 0.30f), style = line)
            drawCircle(tint, s * 0.03f, p(0.5f, 0.64f))
            drawLine(tint, p(0.30f, 0.30f), p(0.70f, 0.70f), line.width, StrokeCap.Round)
        }
        Art.Lists -> {
            listOf(0.36f, 0.48f, 0.60f).forEachIndexed { i, y ->
                drawCircle(if (i == 1) tint else tint.copy(alpha = 0.5f), s * 0.022f, p(0.32f, y + 0.01f))
                drawLine(tint, p(0.40f, y + 0.01f), p(if (i == 2) 0.58f else 0.68f, y + 0.01f), line.width, StrokeCap.Round)
            }
        }
    }
}

/** NetSentry's shield silhouette, top centre at [top], [w] wide and [h] tall. */
internal fun shieldPath(top: Offset, w: Float, h: Float): Path = Path().apply {
    val l = top.x - w / 2
    fun x(f: Float) = l + w * f
    fun y(f: Float) = top.y + h * f
    moveTo(x(0.5f), y(0f))
    cubicTo(x(0.66f), y(0.09f), x(0.82f), y(0.13f), x(0.97f), y(0.14f))
    cubicTo(x(0.97f), y(0.52f), x(0.84f), y(0.80f), x(0.5f), y(1f))
    cubicTo(x(0.16f), y(0.80f), x(0.03f), y(0.52f), x(0.03f), y(0.14f))
    cubicTo(x(0.18f), y(0.13f), x(0.34f), y(0.09f), x(0.5f), y(0f))
    close()
}

private const val ENTER_MS = 520
private const val BOB_MS = 2800
private const val ORBIT_MS = 24_000
private const val ORBIT_REST = -40f
private const val BACK_PARALLAX = 0.35f
private const val FRONT_PARALLAX = -0.12f
