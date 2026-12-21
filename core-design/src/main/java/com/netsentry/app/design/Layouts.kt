package com.netsentry.app.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Top of every main screen: the title with trailing actions, then a status line (with an optional live
 * beacon) and an optional subtitle under it.
 */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    subtitle: String? = null,
    live: Boolean? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val c = NetSentry.colors
    Column(modifier.padding(top = Spacing.l, bottom = Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScreenTitle(title, Modifier.weight(1f).semantics { heading() })
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.CenterVertically, content = actions)
        }
        // The status line sits under the title, in plain sentence case: what the screen is showing right now.
        if (eyebrow != null || live != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                if (live != null) LiveDot(live, dotSize = 8.dp)
                if (eyebrow != null) Text(eyebrow, style = NetSentry.type.label, color = c.muted)
            }
        }
        if (subtitle != null) Text(subtitle, style = NetSentry.type.body, color = c.muted)
    }
}

/**
 * Two to five options in one squared track; a teal block springs to the chosen one. Each option is
 * a 48dp radio target with a segment tick. The track grows with font scale instead of clipping.
 */
@Composable
fun SegmentedControl(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    val haptics = rememberHaptics()
    val outer = RoundedCornerShape(percent = 50)
    val inner = RoundedCornerShape(percent = 50)
    // The chosen option is a raised pill a step lighter than the track: quiet, so the accent stays rare.
    val thumb = if (c.isDark) Color.White.copy(alpha = 0.16f) else Color.White
    val pos by animateFloatAsState(
        selected.toFloat(),
        if (NetSentry.reduceMotion) spring(stiffness = 10_000f) else spring(dampingRatio = 0.8f, stiffness = 420f),
        label = "segment",
    )
    val count = options.size.coerceAtLeast(1)
    Row(
        modifier
            .fillMaxWidth()
            .clip(outer)
            .background(c.surfaceVariant)
            .padding(4.dp)
            // The block is drawn, not laid out: sliding it only redraws, and it always matches the row's height.
            .drawBehind {
                // selected = -1 means none (e.g. a picked day stands in for the range).
                if (selected !in options.indices) return@drawBehind
                val w = size.width / count
                val start = w * pos
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - start - w else start
                drawRoundRect(thumb, Offset(left, 0f), Size(w, size.height), CornerRadius(size.height / 2))
            }
            .selectableGroup(),
    ) {
        options.forEachIndexed { i, label ->
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 42.dp)
                    .clip(inner)
                    .selectable(i == selected, role = Role.Tab) {
                        if (i != selected) haptics.tick()
                        onSelect(i)
                    }
                    .padding(horizontal = Spacing.s, vertical = Spacing.s),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = NetSentry.type.label.copy(fontWeight = if (i == selected) FontWeight.Bold else FontWeight.SemiBold),
                    color = if (i == selected) c.text else c.muted,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Centred illustration, title, body and an optional action: the empty state of every list. */
@Composable
fun EmptyState(
    art: Art,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val c = NetSentry.colors
    Column(
        modifier.padding(horizontal = Spacing.xxl, vertical = Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Illustration(art, Modifier.size(132.dp))
        Spacer(Modifier.height(Spacing.s))
        Text(title, Modifier.semantics { heading() }, style = NetSentry.type.title, textAlign = TextAlign.Center)
        Text(body, style = NetSentry.type.body, color = c.muted, textAlign = TextAlign.Center)
        if (action != null && onAction != null) {
            Spacer(Modifier.height(Spacing.s))
            NetSentryButton(action, onAction, kind = ButtonKind.Tonal)
        }
    }
}

/** Something failed: plain words and Try again. Announced politely to screen readers. */
@Composable
fun ErrorState(title: String, body: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    val c = NetSentry.colors
    Column(
        modifier.padding(horizontal = Spacing.xxl, vertical = Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Illustration(Art.Offline, Modifier.size(120.dp), tint = c.warning)
        Spacer(Modifier.height(Spacing.s))
        Column(
            Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            Text(title, style = NetSentry.type.title, textAlign = TextAlign.Center)
            Text(body, style = NetSentry.type.body, color = c.muted, textAlign = TextAlign.Center)
        }
        if (onRetry != null) {
            Spacer(Modifier.height(Spacing.s))
            NetSentryButton(stringResource(R.string.state_retry), onRetry, kind = ButtonKind.Tonal, icon = R.drawable.ph_arrows_clockwise)
        }
    }
}

/** Skeleton rows (icon, two text bars, a value) shown until the first data lands. */
@Composable
fun SkeletonList(modifier: Modifier = Modifier, rows: Int = SKELETON_ROWS) {
    val loading = stringResource(R.string.state_loading)
    Column(modifier.semantics { contentDescription = loading }, verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
        repeat(rows) { i ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(Radii.medium)).shimmer())
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    // Varied widths read as text, not as a grid of bars.
                    Box(Modifier.fillMaxWidth(if (i % 2 == 0) 0.62f else 0.48f).height(12.dp).clip(RoundedCornerShape(3.dp)).shimmer())
                    Box(Modifier.fillMaxWidth(0.34f).height(10.dp).clip(RoundedCornerShape(3.dp)).shimmer())
                }
                Box(Modifier.size(width = 44.dp, height = 14.dp).clip(RoundedCornerShape(3.dp)).shimmer())
            }
        }
    }
}

/** One skeleton block (a tile, a chart) at whatever size the modifier gives. */
@Composable
fun SkeletonBlock(modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(Radii.medium)).shimmer())
}

/**
 * A settings-style row: optional leading slot, title and subtitle, trailing slot (switch, value,
 * chevron). The whole row is one 56dp+ press target; text wraps instead of clipping at large font scale.
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val c = NetSentry.colors
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(Radii.medium))
            .then(if (onClick != null) Modifier.pressClick(onClick = onClick) else Modifier)
            .padding(horizontal = Spacing.m, vertical = Spacing.s + Spacing.xs / 2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = NetSentry.type.body.copy(fontWeight = FontWeight.SemiBold))
            if (subtitle != null) Text(subtitle, style = NetSentry.type.label, color = c.muted, overflow = TextOverflow.Ellipsis, maxLines = 3)
        }
        trailing?.invoke()
    }
}

/** A tiny round count badge: ink on teal, hidden at zero. */
@Composable
fun CountBadge(count: Int, modifier: Modifier = Modifier) {
    if (count <= 0) return
    val c = NetSentry.colors
    Text(
        formatCount(count),
        modifier.background(c.primary, CircleShape).padding(horizontal = 6.dp, vertical = 1.dp),
        style = NetSentry.type.caption.tabular(),
        color = c.onPrimary,
    )
}

private const val SKELETON_ROWS = 6
