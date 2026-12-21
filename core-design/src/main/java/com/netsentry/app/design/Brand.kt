package com.netsentry.app.design

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics

/**
 * The NetSentry mark (teal hexagon, navy beacon with two signal arcs), the same geometry as the
 * launcher icon, drawn live so it can animate:
 * [outline] 0..1 traces the hexagon's edge, [fill] 0..1 floods it, [arcs] 0..1 is one signal pulse
 * (arcs brighten and the outer arc swells, then settle). Every parameter is a lambda read in the
 * draw phase, so animating it never recomposes. Decorative.
 */
@Composable
fun HexMark(
    modifier: Modifier = Modifier,
    outline: () -> Float = { 1f },
    fill: () -> Float = { 1f },
    arcs: () -> Float = { 0f },
    hexColor: Color = BrandTeal,
    inkColor: Color = BrandInk,
) {
    val hex = remember { Path() }
    val traced = remember { Path() }
    val measure = remember { PathMeasure() }
    Canvas(modifier.clearAndSetSemantics {}) {
        val u = size.minDimension / MARK_SPAN // one launcher-icon unit
        val ox = (size.width - MARK_SPAN * u) / 2 - MARK_MIN * u
        val oy = (size.height - MARK_SPAN * u) / 2 - MARK_MIN * u
        fun pt(x: Float, y: Float) = Offset(ox + x * u, oy + y * u)
        hex.reset()
        HEX.forEachIndexed { i, (x, y) -> pt(x, y).let { if (i == 0) hex.moveTo(it.x, it.y) else hex.lineTo(it.x, it.y) } }
        hex.close()

        val f = fill().coerceIn(0f, 1f)
        if (f > 0f) drawPath(hex, hexColor.copy(alpha = f))
        val o = outline().coerceIn(0f, 1f)
        if (o in 0.001f..0.999f || (o >= 0.999f && f < 1f)) {
            measure.setPath(hex, true)
            traced.reset()
            measure.getSegment(0f, measure.length * o, traced, true)
            drawPath(traced, hexColor, style = Stroke(2.5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (f <= 0f) return@Canvas
        // Beacon and arcs, in ink on the filled hexagon.
        val ink = inkColor.copy(alpha = f)
        val c = pt(BEACON_X, BEACON_Y)
        drawCircle(ink, 4f * u, c)
        val pulse = arcs().coerceIn(0f, 1f)
        val swell = 1f + 0.12f * kotlin.math.sin(pulse * Math.PI).toFloat()
        ARC_RADII.forEachIndexed { i, r ->
            val rr = r * u * (if (i == 1) swell else 1f)
            drawArc(
                ink,
                startAngle = ARC_START,
                sweepAngle = ARC_SWEEP,
                useCenter = false,
                topLeft = Offset(c.x - rr, c.y - rr),
                size = Size(rr * 2, rr * 2),
                style = Stroke(4f * u, cap = StrokeCap.Round),
            )
        }
    }
}

/** Brand colours of the mark itself: fixed, independent of the app theme (the splash is always dark). */
val BrandTeal = Color(0xFF3FE0C5)
val BrandInk = Color(0xFF0B0F14)

// Geometry from res/drawable/ic_launcher_foreground.xml (108-unit canvas).
private val HEX = listOf(54f to 29f, 75.65f to 41.5f, 75.65f to 66.5f, 54f to 79f, 32.35f to 66.5f, 32.35f to 41.5f)
private const val MARK_MIN = 29f
private const val MARK_SPAN = 50f
private const val BEACON_X = 54f
private const val BEACON_Y = 57f
private val ARC_RADII = listOf(11f, 18f)
private const val ARC_START = 225f
private const val ARC_SWEEP = 90f
