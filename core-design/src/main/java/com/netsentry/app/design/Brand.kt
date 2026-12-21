package com.netsentry.app.design

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics

/**
 * The NetSentry mark (the "sunset eye": white eye, plum iris, orange pupil), the same geometry as
 * the launcher icon, drawn live so it can animate:
 * [outline] 0..1 traces the eye's edge, [fill] 0..1 fills it, [arcs] 0..1 is one soft pupil pulse
 * (the pupil swells, then settles). Every parameter is a lambda read in the draw phase, so animating
 * it never recomposes; callers keep reduce-motion by passing fixed values. Decorative.
 * [hexColor] / [inkColor] keep their names for API compatibility: eye white and iris colour.
 */
@Composable
fun HexMark(
    modifier: Modifier = Modifier,
    outline: () -> Float = { 1f },
    fill: () -> Float = { 1f },
    arcs: () -> Float = { 0f },
    hexColor: Color = EyeWhite,
    inkColor: Color = EyeIris,
) {
    val eye = remember { Path() }
    val traced = remember { Path() }
    val measure = remember { PathMeasure() }
    Canvas(modifier.clearAndSetSemantics {}) {
        val u = size.minDimension / MARK_SPAN // one launcher-icon unit
        val ox = (size.width - MARK_SPAN * u) / 2 - MARK_MIN * u
        val oy = (size.height - MARK_SPAN * u) / 2 - MARK_MIN * u
        fun pt(x: Float, y: Float) = Offset(ox + x * u, oy + y * u)
        eye.reset()
        pt(EYE_LEFT, EYE_Y).let { eye.moveTo(it.x, it.y) }
        listOf(EYE_TOP, EYE_BOTTOM).forEachIndexed { i, cy ->
            val (fromX, toX) = if (i == 0) EYE_LEFT to EYE_RIGHT else EYE_RIGHT to EYE_LEFT
            val a = pt(fromX + (toX - fromX) * CTRL_IN, cy)
            val b = pt(toX - (toX - fromX) * CTRL_IN, cy)
            val e = pt(toX, EYE_Y)
            eye.cubicTo(a.x, a.y, b.x, b.y, e.x, e.y)
        }
        eye.close()

        val f = fill().coerceIn(0f, 1f)
        if (f > 0f) drawPath(eye, hexColor.copy(alpha = f))
        val o = outline().coerceIn(0f, 1f)
        if (o in 0.001f..0.999f || (o >= 0.999f && f < 1f)) {
            measure.setPath(eye, true)
            traced.reset()
            measure.getSegment(0f, measure.length * o, traced, true)
            drawPath(traced, hexColor, style = Stroke(2.5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (f <= 0f) return@Canvas
        // Iris, pupil and highlight on the filled eye.
        val c = pt(EYE_CX, EYE_Y)
        drawCircle(inkColor.copy(alpha = f), IRIS_R * u, c)
        val pulse = arcs().coerceIn(0f, 1f)
        val swell = 1f + 0.22f * kotlin.math.sin(pulse * Math.PI).toFloat()
        drawCircle(EyePupil.copy(alpha = f), PUPIL_R * u * swell, c)
        drawCircle(EyeWhite.copy(alpha = f), GLINT_R * u, pt(GLINT_X, GLINT_Y))
    }
}

/** Brand colours of the mark itself: fixed, independent of the app theme (the splash is always dark). */
/** The plum of the eye's iris and of the launch screen. */
val BrandInk = Color(0xFF2A0F2E)

/** The launch screen's night sky: the same colour as the system splash, so the hand-over shows no seam. */
val BrandNight = Color(0xFF1A0B1E)

// Geometry from res/drawable/ic_launcher_foreground.xml (108-unit canvas):
// eye M30,54 C40,37 68,37 78,54 C68,71 40,71 30,54 Z, iris r10.5, pupil r4.5, highlight r1.9 at (57.5,50.5).
private val EyeWhite = Color(0xFFFFFFFF)
private val EyeIris = Color(0xFF2A0F2E)
private val EyePupil = Color(0xFFFF8A3D)
private const val EYE_LEFT = 30f
private const val EYE_RIGHT = 78f
private const val EYE_CX = 54f
private const val EYE_Y = 54f
private const val EYE_TOP = 37f
private const val EYE_BOTTOM = 71f
private const val CTRL_IN = 10f / 48f // control points sit 10 units in from each corner
private const val IRIS_R = 10.5f
private const val PUPIL_R = 4.5f
private const val GLINT_R = 1.9f
private const val GLINT_X = 57.5f
private const val GLINT_Y = 50.5f
private const val MARK_MIN = 30f
private const val MARK_SPAN = 48f
