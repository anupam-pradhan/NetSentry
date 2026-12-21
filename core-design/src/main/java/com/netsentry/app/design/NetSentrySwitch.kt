package com.netsentry.app.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Custom switch: a squared 50x28 track (8dp corners) inside a 56x48 touch target, with a rounded-square
 * thumb that carries a small notch. The thumb rides a spring so it overshoots slightly and settles.
 * Off = hairline track and muted thumb, on = filled accent with an ink thumb.
 */
@Composable
fun NetSentrySwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = NetSentry.colors
    val haptics = rememberHaptics()
    val t by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (NetSentry.reduceMotion) snap() else Motion.press(),
        label = "thumb",
    )
    val track by animateColorAsState(
        targetValue = if (checked) c.primary else Color.Transparent,
        animationSpec = Motion.emphasized(Motion.SHORT),
        label = "track",
    )
    Box(
        modifier
            .size(56.dp, 48.dp)
            .graphicsLayer { alpha = if (enabled) 1f else DISABLED_ALPHA }
            .semantics { this.contentDescription = contentDescription }
            .toggleable(checked, enabled = enabled, role = Role.Switch, interactionSource = null, indication = null) {
                haptics.toggle(it)
                onCheckedChange(it)
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(50.dp, 28.dp)) {
            val corner = CornerRadius(8.dp.toPx())
            val fraction = t.coerceIn(0f, 1f)
            val stroke = 1.dp.toPx()
            drawRoundRect(track, cornerRadius = corner)
            if (fraction < 1f) {
                drawRoundRect(
                    c.muted.copy(alpha = 1f - fraction),
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = corner,
                    style = Stroke(stroke),
                )
            }
            // Thumb: 20dp rounded square; t (not fraction) drives position so the spring overshoot shows.
            val inset = 4.dp.toPx()
            val thumb = size.height - 2 * inset
            val ltrX = inset + (size.width - 2 * inset - thumb) * t
            // Mirrored in right-to-left layouts, where "on" sits at the start (left).
            val x = if (layoutDirection == LayoutDirection.Rtl) size.width - ltrX - thumb else ltrX
            val ink = lerp(c.muted, c.onPrimary, fraction)
            drawRoundRect(ink, topLeft = Offset(x, inset), size = Size(thumb, thumb), cornerRadius = CornerRadius(5.dp.toPx()))
            // Notch: a short vertical groove in the track colour, so the thumb reads as a physical slider.
            val notch = 2.dp.toPx()
            drawRoundRect(
                if (fraction > 0.5f) track else c.background,
                topLeft = Offset(x + thumb / 2 - notch / 2, inset + thumb * 0.3f),
                size = Size(notch, thumb * 0.4f),
                cornerRadius = CornerRadius(notch / 2),
            )
        }
    }
}
