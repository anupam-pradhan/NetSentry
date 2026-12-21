package com.netsentry.app.design

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/**
 * A bento tile: surface layer with a 1dp hairline and 12dp corners, a faint top-edge highlight that
 * gives it depth without a shadow, and an optional tap with the theme's scan indication.
 */
@Composable
fun Tile(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = NetSentry.colors
    val shape = RoundedCornerShape(Radii.large)
    Column(
        modifier
            .clip(shape)
            .background(c.surface)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = Spacing.l, vertical = Spacing.l - Spacing.xs / 2),
        verticalArrangement = Arrangement.spacedBy(Spacing.s + Spacing.xs / 2),
        content = content,
    )
}

/** Small icon in a squared, outlined chip of its own hue: where the palette shows up in the chrome. */
@Composable
fun IconBadge(@DrawableRes icon: Int, color: Color, modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    // Only a status colour (accent, blocked, warning) tints the icon; an identity hue would just be decoration.
    val tint = if (color == c.blocked || color == c.warning || color == c.accentInk || color == c.primary) color else c.text
    Box(modifier.size(28.dp), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(22.dp), tint = if (tint == c.primary) c.accentInk else tint)
    }
}

/** Status tag with a live beacon. On = teal fill with ink, beacon breathing; off = outlined neutral. */
@Composable
fun StatusChip(on: Boolean, label: String, modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    val pulse = if (on && !NetSentry.reduceMotion) {
        rememberInfiniteTransition("chip").animateFloat(0.3f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), "dot").value
    } else {
        1f
    }
    val ink = if (on) c.onPrimary else c.muted
    Row(
        modifier
            .background(if (on) c.primary else c.surfaceVariant, RoundedCornerShape(percent = 50))
            .padding(horizontal = Spacing.m - 2.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(10.dp)
                .border(1.dp, ink.copy(alpha = 0.45f * pulse), CircleShape)
                .padding(2.5.dp)
                .background(ink, CircleShape),
        )
        Text(label, style = NetSentry.type.label, color = if (on) c.onPrimary else c.text)
    }
}

/** Section heading: a short accent tick, then small wide-tracked uppercase in muted ink. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    Text(
        text,
        modifier.padding(start = Spacing.xs, bottom = Spacing.xs).semantics { heading() },
        style = NetSentry.type.title.copy(fontSize = 17.sp, lineHeight = 22.sp),
        color = c.text,
    )
}

/** Filter chip: squared tag, teal fill with ink when selected, hairline outline otherwise. 36dp tall in a 48dp target. */
@Composable
fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    Box(modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
        Text(
            label,
            Modifier
                .clip(RoundedCornerShape(percent = 50))
                .background(if (selected) c.text else Color.Transparent)
                .border(1.dp, if (selected) c.text else c.outline, RoundedCornerShape(percent = 50))
                .selectable(selected, role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = Spacing.l, vertical = Spacing.s),
            style = NetSentry.type.label,
            color = if (selected) c.background else c.text,
        )
    }
}

/** Stat cell: a hairline of its hue over a faint tint, a hue bar at the top, big tabular number, caption. */
@Composable
fun StatSquare(@DrawableRes icon: Int, hue: Color, value: Int, label: String, modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    Column(
        modifier
            .aspectRatio(0.82f)
            .clip(RoundedCornerShape(Radii.medium))
            .background(c.surface)
            .padding(Spacing.m),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            Icon(painterResource(icon), null, Modifier.size(20.dp), tint = if (hue == c.blocked) hue else c.muted)
        }
        Column {
            // Shrinks to fit the square rather than clipping ("1.1K" at large font scales).
            CountUpText(
                value,
                figure(34),
                compact = true,
                autoSize = TextAutoSize.StepBased(14.sp, 34.sp),
            )
            Text(
                label,
                style = NetSentry.type.caption,
                color = c.muted,
                maxLines = 1,
            )
        }
    }
}

/**
 * Activity line: a smoothed curve with a soft gradient beneath, faint guide lines, and a glowing dot
 * on the latest value. Draws in left to right on first show. One hue only.
 */
@Composable
fun Sparkline(
    values: List<Int>,
    color: Color,
    modifier: Modifier = Modifier,
    startLabel: String? = null,
    endLabel: String? = null,
) {
    val c = NetSentry.colors
    val reduceMotion = NetSentry.reduceMotion
    val reveal = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, Motion.emphasized(900)) }
    val line = remember { Path() }
    val fill = remember { Path() }
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            if (values.size < 2) return@Canvas
            val max = (values.maxOrNull() ?: 0).coerceAtLeast(1).toFloat()
            val step = size.width / (values.size - 1)
            val top = 10.dp.toPx()
            val bottom = size.height - 2.dp.toPx()
            fun y(v: Int) = top + (bottom - top) * (1f - v / max)

            // One baseline, so the line has ground to stand on.
            drawLine(c.outline, Offset(0f, bottom), Offset(size.width, bottom), 1.dp.toPx())

            // Smooth curve: cubic segments with control points at the horizontal midpoints.
            line.reset()
            line.moveTo(0f, y(values[0]))
            for (i in 1 until values.size) {
                val x0 = (i - 1) * step
                val x1 = i * step
                val mid = (x0 + x1) / 2
                line.cubicTo(mid, y(values[i - 1]), mid, y(values[i]), x1, y(values[i]))
            }
            fill.reset()
            fill.addPath(line)
            fill.lineTo(size.width, bottom)
            fill.lineTo(0f, bottom)
            fill.close()

            clipRect(right = size.width * reveal.value) {
                drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.20f), color.copy(alpha = 0f)), top, bottom))
                drawPath(line, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            if (reveal.value == 1f) {
                val last = Offset((values.size - 1) * step, y(values.last()))
                // Latest value: one solid dot.
                drawCircle(c.surface, 6.dp.toPx(), last)
                drawCircle(color, 4.dp.toPx(), last)
            }
        }
        if (startLabel != null || endLabel != null) {
            Row(Modifier.fillMaxWidth().padding(top = Spacing.xs)) {
                Text(startLabel.orEmpty(), Modifier.weight(1f), style = NetSentry.type.caption, color = c.muted)
                Text(endLabel.orEmpty(), style = NetSentry.type.caption, color = c.muted)
            }
        }
    }
}

/** Mutually exclusive options as a wrapping row of chips. */
@Composable
fun ChoiceChips(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        options.forEachIndexed { i, label -> FilterChip(label, i == selected, { onSelect(i) }) }
    }
}

