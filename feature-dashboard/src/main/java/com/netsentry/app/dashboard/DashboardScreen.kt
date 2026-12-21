package com.netsentry.app.dashboard

import com.netsentry.app.rules.Features
import com.netsentry.app.design.ScreenTitle
import com.netsentry.app.engine.Engine
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import com.netsentry.app.rules.AppRules
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.IconBadge
import com.netsentry.app.design.Motion
import com.netsentry.app.design.PowerButton
import com.netsentry.app.design.PowerState
import com.netsentry.app.design.Radii
import com.netsentry.app.design.SectionLabel
import com.netsentry.app.design.BarSpacer
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.SegmentedControl
import com.netsentry.app.data.History
import com.netsentry.app.data.Range
import com.netsentry.app.data.RangeStats
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.netsentry.app.design.Sparkline
import com.netsentry.app.design.StatSquare
import com.netsentry.app.design.Tile
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.tabular
import com.netsentry.app.premium.Feature
import com.netsentry.app.premium.LockCorner
import com.netsentry.app.premium.Pro
import com.netsentry.app.premium.rememberProOpen
import com.netsentry.app.design.R as DesignR
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.heading
import com.netsentry.app.data.AppTotals
import com.netsentry.app.design.LiveDot
import com.netsentry.app.design.RollingCounter
import com.netsentry.app.design.ScreenHeader
import com.netsentry.app.design.SkeletonBlock
import com.netsentry.app.design.backPreview
import com.netsentry.app.design.contentWidth
import com.netsentry.app.design.pressClick
import com.netsentry.app.design.staggerIn
import com.netsentry.app.design.Art
import com.netsentry.app.design.Illustration
import com.netsentry.app.premium.PredictiveBack
import kotlinx.coroutines.delay
/**
 * Home, top to bottom: the shield (the one big control) in a hero panel with live counters, where
 * lookups go and lockdown, anything that needs attention, then the chosen period's activity, tools,
 * chattiest apps and the map. Sections rise in once on first paint, never again on return.
 */
@Composable
fun DashboardScreen(
    state: PowerState,
    appLabel: (Int) -> String,
    appIcon: (Int) -> ImageBitmap?,
    onPowerClick: () -> Unit,
    onOpenMap: () -> Unit,
    onOpenApp: (Int) -> Unit,
    blocklistsOn: Boolean,
    onOpenSettings: () -> Unit,
    vpnScreen: @Composable (onBack: () -> Unit) -> Unit,
    blocklistScreen: @Composable (onBack: () -> Unit) -> Unit,
    vpnCountry: suspend (ip: String) -> String?,
    modifier: Modifier = Modifier,
) {
    // Everything below the shield comes from saved history, for the chosen range. Null until it loads.
    var range by rememberSaveable { mutableStateOf(Range.Today) }
    val stats by remember(range) { History.stats(range) }.collectAsState(null as RangeStats?)
    val activity by remember(range) { History.activity(range) }.collectAsState(null as List<Int>?)
    val top by remember(range) { History.apps(range, limit = TOP_APPS) }.collectAsState(null as List<AppTotals>?)
    var tool by rememberSaveable { mutableStateOf<Tool?>(null) }
    val scroll = rememberScrollState()
    val reduceMotion = NetSentry.reduceMotion
    // Entrance plays on the very first paint only; saved, so coming back from a tool or tab doesn't replay it.
    var entering by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(ENTRANCE_MS)
        entering = false
    }
    val back = PredictiveBack(enabled = tool != null) { tool = null }

    AnimatedContent(
        tool,
        modifier,
        transitionSpec = {
            if (reduceMotion) ContentTransform(EnterTransition.None, ExitTransition.None) else drillDown(targetState != null)
        },
        label = "tool",
    ) { open ->
        if (open != null) {
            Box(Modifier.fillMaxSize().backPreview(back)) {
                when (open) {
                    Tool.Vpn -> vpnScreen { tool = null }
                    Tool.Blocklists -> blocklistScreen { tool = null }
                    else -> ToolScreen(open, range, appLabel, appIcon, onOpenApp, onBack = { tool = null })
                }
            }
            return@AnimatedContent
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .contentWidth()
                .padding(horizontal = Spacing.xl),
        ) {
            var section = 0
            ScreenHeader(
                stringResource(R.string.dashboard_title),
                Modifier.staggerIn(section++, entering),
                eyebrow = stringResource(if (state == PowerState.On) R.string.dashboard_eyebrow_on else R.string.dashboard_eyebrow_off),
                live = state == PowerState.On,
            )
            HeroPanel(state, onPowerClick, stats, range, Modifier.staggerIn(section++, entering))
            Spacer(Modifier.height(Spacing.s))
            // DNS and lockdown share a row, 3:1, the same height.
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min).staggerIn(section++, entering),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                DnsCard(active = state == PowerState.On, onOpenSettings = onOpenSettings, modifier = Modifier.weight(3f).fillMaxHeight())
                LockdownButton(Modifier.weight(1f).fillMaxHeight())
            }
            PrivateDnsWarning()
            AttentionCallouts()
            OfferAfterValue(state == PowerState.On, stats)
            if (!blocklistsOn) {
                // Nothing is blocked until a list is on; say so where the zero shows up.
                Spacer(Modifier.height(Spacing.s))
                Callout(
                    DesignR.drawable.ph_prohibit,
                    NetSentry.colors.blocked,
                    stringResource(R.string.dashboard_lists_title),
                    stringResource(R.string.dashboard_lists_body),
                ) { tool = Tool.Blocklists }
            }

            Spacer(Modifier.height(Spacing.xxl))
            Column(Modifier.staggerIn(section++, entering)) {
                SegmentedControl(
                    listOf(
                        stringResource(R.string.dashboard_range_today),
                        stringResource(R.string.dashboard_range_week),
                        stringResource(R.string.dashboard_range_month),
                    ),
                    range.ordinal,
                    { range = Range.entries[it] },
                )
                Spacer(Modifier.height(Spacing.m))
                ActivityPanel(activity, stats, range)
            }

            // Quick controls, the privacy grade and (when set) the prepaid pack. Expert mode adds Battery guard.
            Spacer(Modifier.height(Spacing.xxl))
            Column(Modifier.staggerIn(section++, entering), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                SectionLabel(stringResource(R.string.home_controls))
                QuickControls(appLabel, appIcon, vpnCountry, onStartProtection = { if (state == PowerState.Off) onPowerClick() })
                PrivacyScoreCard(vpnCountry)
                PackCard(stats)
                val features by Features.settings.collectAsState()
                if (features.expertMode) BatteryGuardCard(appLabel)
            }

            Spacer(Modifier.height(Spacing.xxl))
            Column(Modifier.staggerIn(section++, entering)) {
                SectionLabel(stringResource(R.string.dashboard_tools))
                Spacer(Modifier.height(Spacing.s))
                ToolsGrid(range, vpnCountry) { tool = it }
            }

            Spacer(Modifier.height(Spacing.xxl))
            Column(Modifier.staggerIn(section, entering)) {
                SectionLabel(stringResource(R.string.dashboard_chatty))
                Spacer(Modifier.height(Spacing.s))
                ChattyApps(top, appLabel, appIcon, onOpenApp)
                Spacer(Modifier.height(Spacing.s))
                MapTeaser(stats?.domains ?: 0, onOpenMap)
            }
            BarSpacer()
        }
    }
}

/** Drill-down: the tool screen slides in from the end, Home drifts a little the other way. */
private fun drillDown(forward: Boolean): ContentTransform {
    val dir = if (forward) 1 else -1
    return (slideInHorizontally(Motion.emphasized(Motion.LONG)) { dir * it / 4 } + fadeIn(Motion.emphasized(Motion.LONG)))
        .togetherWith(slideOutHorizontally(Motion.emphasized(Motion.LONG)) { -dir * it / 4 } + fadeOut(Motion.emphasized(Motion.MEDIUM)))
}

/**
 * The hero: the shield control centred in a panel that warms with a teal glow while protecting,
 * the state in words under it, and two rolling counters for the chosen period.
 */
@Composable
private fun HeroPanel(state: PowerState, onPowerClick: () -> Unit, stats: RangeStats?, range: Range, modifier: Modifier) {
    val c = NetSentry.colors
    val on = state == PowerState.On
    val glow by animateFloatAsState(if (on) 1f else 0f, Motion.emphasized(Motion.LONG * 2), label = "glow")
    val shape = RoundedCornerShape(Radii.large)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .drawBehind {
                if (glow > 0f) {
                    drawRect(
                        Brush.radialGradient(
                            listOf(c.primary.copy(alpha = HERO_GLOW * glow), c.primary.copy(alpha = 0f)),
                            center = center.copy(y = size.height * 0.36f),
                            radius = size.maxDimension * 0.62f,
                        ),
                    )
                }
            }
            .border(1.dp, if (on) c.accentInk.copy(alpha = 0.45f) else c.outline, shape)
            .padding(top = Spacing.l, bottom = Spacing.l),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val reduceMotion = NetSentry.reduceMotion
        PowerButton(state, onPowerClick, size = 136.dp)
        AnimatedContent(
            state,
            transitionSpec = {
                if (reduceMotion) {
                    ContentTransform(EnterTransition.None, ExitTransition.None)
                } else {
                    fadeIn(Motion.emphasized(Motion.MEDIUM)) togetherWith fadeOut(Motion.emphasized(Motion.SHORT))
                }
            },
            label = "status",
        ) { s ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = Spacing.l)) {
                Text(
                    stringResource(
                        when (s) {
                            PowerState.Off -> R.string.dashboard_off
                            PowerState.Connecting -> R.string.dashboard_connecting
                            PowerState.On -> R.string.dashboard_on
                        },
                    ),
                    Modifier.semantics { heading() },
                    style = NetSentry.type.headline,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Text(
                    stringResource(if (s == PowerState.On) R.string.dashboard_pill_on else R.string.dashboard_pill_off).uppercase(),
                    style = NetSentry.type.caption,
                    color = c.muted,
                )
            }
        }
        Spacer(Modifier.height(Spacing.l))
        Box(Modifier.fillMaxWidth().padding(horizontal = Spacing.l).height(1.dp).background(c.outline))
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = Spacing.l).padding(top = Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeroCounter(stats?.blocked, stringResource(R.string.dashboard_sq_blocked), c.blocked, range, Modifier.weight(1f))
            Box(Modifier.width(1.dp).fillMaxHeight().background(c.outline))
            HeroCounter(stats?.connections, stringResource(R.string.dashboard_sq_connections), c.accentInk, range, Modifier.weight(1f))
        }
    }
}

@Composable
private fun HeroCounter(value: Int?, label: String, hue: androidx.compose.ui.graphics.Color, range: Range, modifier: Modifier) {
    val c = NetSentry.colors
    Column(modifier.padding(horizontal = Spacing.m), horizontalAlignment = Alignment.CenterHorizontally) {
        if (value == null) {
            SkeletonBlock(Modifier.size(width = 64.dp, height = 30.dp))
        } else {
            RollingCounter(value.toLong(), NetSentry.type.headline.copy(fontFamily = com.netsentry.app.design.Grotesk), color = hue)
        }
        Text(
            (label + " · " + stringResource(rangeLabel(range))).uppercase(),
            style = NetSentry.type.caption,
            color = c.muted,
            maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/** The period at a glance: apps and domains as rolling numbers, then the activity line drawing in. */
@Composable
private fun ActivityPanel(activity: List<Int>?, stats: RangeStats?, range: Range) {
    val c = NetSentry.colors
    Tile(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Spacing.xl)) {
            Metric(stats?.apps, stringResource(R.string.dashboard_sq_apps), c.palette[3])
            Metric(stats?.domains, stringResource(R.string.dashboard_sq_domains), c.palette[4])
            Spacer(Modifier.weight(1f))
            SectionLabel(stringResource(R.string.dashboard_activity))
        }
        when {
            activity == null -> SkeletonBlock(Modifier.fillMaxWidth().height(120.dp))
            activity.any { it > 0 } -> Sparkline(
                activity,
                c.accentInk,
                Modifier.fillMaxWidth().height(120.dp),
                startLabel = stringResource(startLabel(range)),
                endLabel = stringResource(R.string.dashboard_activity_end),
            )
            else -> Row(
                Modifier.fillMaxWidth().height(120.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            ) {
                Illustration(Art.Radar, Modifier.size(88.dp))
                Text(stringResource(R.string.dashboard_activity_none), Modifier.weight(1f), style = NetSentry.type.body, color = c.muted)
            }
        }
    }
}

@Composable
private fun Metric(value: Int?, label: String, hue: androidx.compose.ui.graphics.Color) {
    Column {
        if (value == null) {
            SkeletonBlock(Modifier.size(width = 44.dp, height = 26.dp))
        } else {
            RollingCounter(value.toLong(), NetSentry.type.title.copy(fontFamily = com.netsentry.app.design.Grotesk), color = hue, compact = true)
        }
        Text(label.uppercase(), style = NetSentry.type.caption, color = NetSentry.colors.muted, maxLines = 1)
    }
}

/** The busiest apps, each with a bar for its share of the leader's connections. */
@Composable
private fun ChattyApps(top: List<AppTotals>?, appLabel: (Int) -> String, appIcon: (Int) -> ImageBitmap?, onOpenApp: (Int) -> Unit) {
    val c = NetSentry.colors
    Tile(Modifier.fillMaxWidth()) {
        when {
            top == null -> com.netsentry.app.design.SkeletonList(rows = TOP_APPS)
            top.isEmpty() -> Text(stringResource(R.string.dashboard_chatty_empty), style = NetSentry.type.body, color = c.muted)
            else -> {
                val most = top.maxOf { it.connections }.coerceAtLeast(1)
                top.forEachIndexed { i, app ->
                    if (i > 0) HorizontalDivider(color = c.outline)
                    ChattyRow(app, i, most, appLabel, appIcon) { onOpenApp(app.uid) }
                }
            }
        }
    }
}

@Composable
private fun ChattyRow(app: AppTotals, index: Int, most: Int, appLabel: (Int) -> String, appIcon: (Int) -> ImageBitmap?, onClick: () -> Unit) {
    val c = NetSentry.colors
    val hue = c.palette[index % c.palette.size]
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(Radii.small))
            .pressClick(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Text((index + 1).toString(), style = NetSentry.type.caption.tabular(), color = c.muted)
        val icon = appIcon(app.uid)
        if (icon != null) Image(icon, null, Modifier.size(32.dp)) else IconBadge(DesignR.drawable.ph_squares_four, hue)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(appLabel(app.uid), style = NetSentry.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            ShareBar(app.connections / most.toFloat(), hue)
        }
        Text(com.netsentry.app.design.formatCount(app.connections), style = NetSentry.type.label.tabular(), color = c.muted)
        Icon(painterResource(DesignR.drawable.ph_caret_right), null, Modifier.size(16.dp), tint = c.muted)
    }
}

/** A thin bar that grows to its share once, on first show. */
@Composable
private fun ShareBar(share: Float, hue: androidx.compose.ui.graphics.Color) {
    val c = NetSentry.colors
    val reduceMotion = NetSentry.reduceMotion
    val grown = remember { androidx.compose.animation.core.Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(Unit) { grown.animateTo(1f, Motion.emphasized(Motion.COUNT_UP)) }
    Box(
        Modifier
            .fillMaxWidth()
            .height(3.dp)
            .background(c.surfaceVariant, RoundedCornerShape(2.dp))
            .drawBehind {
                val w = size.width * share.coerceIn(0f, 1f) * grown.value
                val start = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) size.width - w else 0f
                drawRoundRect(hue, androidx.compose.ui.geometry.Offset(start, 0f), androidx.compose.ui.geometry.Size(w, size.height), androidx.compose.ui.geometry.CornerRadius(size.height / 2))
            },
    )
}

@Composable
private fun MapTeaser(domains: Int, onOpenMap: () -> Unit) {
    val c = NetSentry.colors
    Callout(
        DesignR.drawable.ph_globe_hemisphere_west,
        c.palette[4],
        stringResource(R.string.dashboard_map_title),
        pluralStringResource(R.plurals.dashboard_map_body, domains, domains),
        onClick = onOpenMap,
    )
}

/** One tappable notice row: hue badge, title, one line of why, chevron. */
@Composable
private fun Callout(icon: Int, hue: androidx.compose.ui.graphics.Color, title: String, body: String, onClick: () -> Unit) {
    val c = NetSentry.colors
    val shape = RoundedCornerShape(Radii.medium)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(hue.copy(alpha = if (c.isDark) 0.08f else 0.05f))
            .border(1.dp, hue.copy(alpha = 0.35f), shape)
            .pressClick(onClick = onClick)
            .padding(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        IconBadge(icon, hue)
        Column(Modifier.weight(1f)) {
            Text(title, style = NetSentry.type.body.copy(fontWeight = FontWeight.SemiBold))
            Text(body, style = NetSentry.type.label, color = c.muted)
        }
        Icon(painterResource(DesignR.drawable.ph_caret_right), null, Modifier.size(18.dp), tint = c.muted)
    }
}

private const val TOP_APPS = 4
private const val ENTRANCE_MS = 900L
private const val HERO_GLOW = 0.22f

/**
 * Strict Private DNS (a hostname like dns.google in system settings) sends DNS over TLS straight past
 * NetSentry, so domain blocking silently stops. Detect it and point to the setting.
 */
@Composable
private fun PrivateDnsWarning() {
    val context = LocalContext.current
    val c = NetSentry.colors
    // Re-checked whenever Home is shown; it changes only from system settings.
    val strict = remember {
        if (Build.VERSION.SDK_INT < 28) return@remember null
        val cm = context.getSystemService(ConnectivityManager::class.java)
        cm.getLinkProperties(cm.activeNetwork)?.privateDnsServerName
    } ?: return
    Spacer(Modifier.height(Spacing.s))
    Callout(
        DesignR.drawable.ph_lock_simple,
        c.warning,
        stringResource(R.string.dashboard_pdns_title),
        stringResource(R.string.dashboard_pdns_body, strict),
    ) { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
}

/** Lockdown on or off from Home: red lock when every app not allowed on its own page is offline. */
@Composable
private fun LockdownButton(modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    val on by AppRules.lockdown.collectAsState()
    val running by Engine.running.collectAsState()
    val context = LocalContext.current
    val shape = RoundedCornerShape(Radii.medium)
    val haptics = com.netsentry.app.design.rememberHaptics()
    // Turning lockdown off is always allowed; turning it on needs Pro (free in ad countries).
    val allowed = rememberProOpen(Feature.Lockdown)
    Box(
        modifier
            .clip(shape)
            .background(if (on) c.blocked.copy(alpha = 0.16f) else c.surface)
            .border(1.dp, if (on) c.blocked.copy(alpha = 0.5f) else c.outline, shape)
            .pressClick(role = Role.Switch, haptic = null) {
                if (!on && !allowed) {
                    Pro.ask(Feature.Lockdown)
                    return@pressClick
                }
                // Lockdown on is a block: it gets the "reject" buzz; off gets "confirm".
                if (on) haptics.confirm() else haptics.reject()
                AppRules.setLockdown(!on)
                // Lockdown only blocks while NetSentry filters traffic, so say so when protection is off.
                if (!on && !running) {
                    Toast.makeText(context, R.string.dashboard_lockdown_needs_protection, Toast.LENGTH_SHORT).show()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            // Shape shows the state, not only colour: open lock when off, closed and filled when on.
            painterResource(if (on) DesignR.drawable.ph_lock_simple_fill else DesignR.drawable.ph_lock_simple_open),
            stringResource(if (on) R.string.dashboard_lockdown_on else R.string.dashboard_lockdown_off),
            Modifier.size(24.dp),
            tint = if (on) c.blocked else c.muted,
        )
        if (!on && !allowed) LockCorner(Modifier.align(Alignment.TopEnd).padding(Spacing.s))
    }
}
