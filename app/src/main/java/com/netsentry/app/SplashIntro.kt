package com.netsentry.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.BrandNight
import com.netsentry.app.design.HexMark
import com.netsentry.app.design.Motion
import kotlinx.coroutines.launch

/**
 * The launch intro, under 900ms, on the brand navy. On Android 12+ it picks up from the system splash
 * (same mark, same place: [MARK_SIZE] is the launcher art's hexagon at splash-icon scale), so the mark
 * starts filled; older versions have no splash icon, so the hexagon first traces its outline and
 * floods. Then the signal arcs pulse once and the mark swells and dissolves into Home behind it.
 * Purely decorative and never blocks input for long; not shown with "Remove animations" on.
 */
@Composable
internal fun SplashIntro(startFilled: Boolean, onDone: () -> Unit) {
    val outline = remember { Animatable(if (startFilled) 1f else 0f) }
    val fill = remember { Animatable(if (startFilled) 1f else 0f) }
    val arcs = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (!startFilled) {
            launch { outline.animateTo(1f, tween(TRACE_MS, easing = Motion.Emphasized)) }
            fill.animateTo(1f, tween(FILL_MS, delayMillis = TRACE_MS - FILL_OVERLAP_MS, easing = Motion.Emphasized))
        }
        arcs.animateTo(1f, tween(PULSE_MS, easing = LinearEasing))
        exit.animateTo(1f, tween(EXIT_MS, easing = Motion.Emphasized))
        onDone()
    }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 1f - exit.value }
            .background(BrandNight),
        contentAlignment = Alignment.Center,
    ) {
        HexMark(
            Modifier
                .size(MARK_SIZE)
                .graphicsLayer {
                    val s = 1f + SWELL * exit.value
                    scaleX = s
                    scaleY = s
                },
            outline = { outline.value },
            fill = { fill.value },
            arcs = { arcs.value },
        )
    }
}

// 50 of the icon's 108 units, drawn in the 240dp splash-icon box.
private val MARK_SIZE = 111.dp
private const val TRACE_MS = 240
private const val FILL_MS = 160
private const val FILL_OVERLAP_MS = 80
private const val PULSE_MS = 240
private const val EXIT_MS = 280
private const val SWELL = 0.9f
