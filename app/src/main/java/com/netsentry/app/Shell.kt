package com.netsentry.app

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.VpnService
import android.os.Process
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.netsentry.app.apps.AppsScreen
import com.netsentry.app.dashboard.DashboardScreen
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import com.netsentry.app.design.LocalBarInset
import com.netsentry.app.design.Motion
import com.netsentry.app.design.PowerState
import com.netsentry.app.design.Radii
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.ThemeMode
import com.netsentry.app.design.glow
import com.netsentry.app.design.backPreview
import com.netsentry.app.design.rememberHaptics
import com.netsentry.app.premium.PredictiveBack
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import com.netsentry.app.data.History
import com.netsentry.app.data.Range
import com.netsentry.app.data.RangeStats
import com.netsentry.app.engine.Engine
import com.netsentry.app.rules.Blocklists
import com.netsentry.app.engine.NetSentryVpnService
import com.netsentry.app.logs.LogScreen
import com.netsentry.app.map.MapScreen
import com.netsentry.app.settings.SettingsScreen
import com.netsentry.app.settings.VpnScreen
import com.netsentry.app.settings.BlocklistsScreen
import com.netsentry.app.map.ipCountry
import com.netsentry.app.premium.Feature
import com.netsentry.app.premium.LockedScreen
import com.netsentry.app.premium.MapLockedBody
import com.netsentry.app.premium.ProBanner
import com.netsentry.app.premium.ProOverlays
import com.netsentry.app.premium.AppNav
import com.netsentry.app.premium.Growth
import com.netsentry.app.premium.PlayUpdatesEffect
import com.netsentry.app.premium.UpdateBanner
import com.netsentry.app.premium.rememberProOpen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.netsentry.app.design.R as DesignR

private enum class Tab(@StringRes val label: Int, @DrawableRes val icon: Int) {
    Home(R.string.tab_home, DesignR.drawable.ph_shield_check),
    Apps(R.string.tab_apps, DesignR.drawable.ph_squares_four),
    Map(R.string.tab_map, DesignR.drawable.ph_globe_hemisphere_west),
    Log(R.string.tab_log, DesignR.drawable.ph_pulse),
    Settings(R.string.tab_settings, DesignR.drawable.ph_gear_six),
}

@Composable
internal fun Shell(themeMode: ThemeMode, onThemeMode: (ThemeMode) -> Unit, onReplayIntro: () -> Unit) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var openApp by rememberSaveable { mutableStateOf<Int?>(null) }
    // Where an app's detail was opened from, so Back returns there instead of to the Apps list.
    var returnTo by rememberSaveable { mutableStateOf<Tab?>(null) }
    // An app to show on the Map, handed over from its detail screen; the Map clears it once applied.
    var mapFocus by rememberSaveable { mutableStateOf<Int?>(null) }
    // Set when the Map was opened from an app's detail, so Back goes back to that app.
    var mapFromApp by rememberSaveable { mutableStateOf(false) }
    val openFrom: (Int) -> Unit = {
        openApp = it
        returnTo = tab
        tab = Tab.Apps
    }
    // Each tab keeps its own saved state (open tool, country, scroll) while another tab is showing.
    val tabStates = rememberSaveableStateHolder()
    // Back from any tab goes Home first (Home's Back leaves the app); from a Map opened by an app, back to that app.
    // Screens with their own drill-downs (app detail, tools, sub-settings) register deeper handlers that win.
    val back = PredictiveBack(enabled = tab != Tab.Home) {
        if (tab == Tab.Map && mapFromApp) {
            mapFromApp = false
            tab = Tab.Apps
        } else {
            tab = Tab.Home
        }
    }

    val running by Engine.running.collectAsState()
    // "Help & support" from anywhere (the "App not working?" helper) lands on Settings, which opens it.
    val helpWanted by AppNav.helpRequested.collectAsState()
    LaunchedEffect(helpWanted) { if (helpWanted) tab = Tab.Settings }
    // A good moment to ask for a review: protection on after a week of use (Growth applies every limit).
    LaunchedEffect(running) {
        if (running && Growth.daysOfUse() >= REVIEW_AFTER_DAYS) {
            delay(REVIEW_DELAY_MS)
            (context as? Activity)?.let(Growth::maybeReview)
        }
    }
    // Another good moment: all-time blocked first passes 1,000 (marked done once the card was requested).
    val allTime by remember { History.stats(Range.All) }.collectAsState(null as RangeStats?)
    val pastThousand = (allTime?.blocked ?: 0) >= REVIEW_BLOCKED
    LaunchedEffect(pastThousand) {
        if (pastThousand && !Growth.flag(REVIEW_BLOCKED_DONE)) {
            delay(REVIEW_DELAY_MS)
            val asked = (context as? Activity)?.let { Growth.maybeReview(it) } ?: false
            if (asked) Growth.setFlag(REVIEW_BLOCKED_DONE, true)
        }
    }
    // Saved history, so lists survive restarts; the engine feeds it in 1.5s batches.
    val events by remember { History.recent() }.collectAsState(emptyList())
    val lists by Blocklists.states.collectAsState()
    val (power, onPower) = rememberPower(running)
    val apps = remember { AppInfo(context.packageManager, context) }
    val reduceMotion = NetSentry.reduceMotion

    // Content fills the screen and scrolls under a floating liquid-glass tab bar.
    val haze = rememberHazeState()
    val density = LocalDensity.current
    var barHeight by remember { mutableStateOf(0.dp) }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBarInset provides barHeight) {
            AnimatedContent(
                tab,
                Modifier.fillMaxSize().hazeSource(haze).backPreview(back).statusBarsPadding(),
                transitionSpec = {
                    if (reduceMotion) {
                        ContentTransform(EnterTransition.None, ExitTransition.None)
                    } else {
                        // Sideways, in the direction of travel; the outgoing screen drifts a third for depth.
                        val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                        (slideInHorizontally(Motion.emphasized(Motion.LONG)) { dir * it } + fadeIn(Motion.emphasized(Motion.LONG)))
                            .togetherWith(
                                slideOutHorizontally(Motion.emphasized(Motion.LONG)) { -dir * it / 3 } +
                                    fadeOut(Motion.emphasized(Motion.MEDIUM)),
                            )
                    }
                },
                label = "tabs",
            ) { t ->
                tabStates.SaveableStateProvider(t.name) {
                    when (t) {
                        Tab.Home -> DashboardScreen(
                            state = power,
                            appLabel = apps::label,
                            appIcon = apps::icon,
                            onPowerClick = onPower,
                            onOpenMap = { tab = Tab.Map },
                            blocklistsOn = lists.values.any { it.enabled },
                            onOpenSettings = { tab = Tab.Settings },
                            onOpenApp = openFrom,
                            vpnScreen = { back ->
                                VpnScreen(
                                    stringResource(R.string.tab_home),
                                    { ip -> ipCountry(context, ip) },
                                    apps::label,
                                    apps::icon,
                                    back,
                                )
                            },
                            blocklistScreen = { back -> BlocklistsScreen(stringResource(R.string.tab_home), back) },
                            vpnCountry = { ip -> ipCountry(context, ip) },
                        )
                        Tab.Apps -> AppsScreen(events, apps::label, apps::icon, openApp, {
                            openApp = it
                            val back = returnTo
                            if (it == null && back != null) {
                                returnTo = null
                                tab = back
                            }
                        }, onShowOnMap = {
                            mapFocus = it
                            mapFromApp = true
                            tab = Tab.Map
                        })
                        Tab.Map -> if (rememberProOpen(Feature.Map)) {
                            MapScreen(
                                apps::label,
                                apps::icon,
                                onOpenApp = openFrom,
                                focusApp = mapFocus,
                                onFocusApplied = { mapFocus = null },
                            )
                        } else {
                            LockedScreen(Feature.Map, MapLockedBody)
                        }
                        Tab.Log -> LogScreen(events, running, apps::label, apps::icon)
                        Tab.Settings -> SettingsScreen(
                            version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
                            themeMode = themeMode,
                            onThemeMode = onThemeMode,
                            onReplayIntro = onReplayIntro,
                            appLabel = apps::label,
                            appIcon = apps::icon,
                        )
                    }
                }
            }
        }
        // The ad banner (ad countries only, main tabs only) sits just above the tab bar; both count as the bar's inset.
        Column(Modifier.align(Alignment.BottomCenter).onSizeChanged { barHeight = with(density) { it.height.toDp() } }) {
            UpdateBanner()
            ProBanner(Modifier.padding(horizontal = Spacing.l))
            BottomBar(tab, haze, Modifier) {
                if (it == Tab.Apps && tab == Tab.Apps) openApp = null // re-tap the tab to get back to the list
                returnTo = null
                mapFromApp = false
                tab = it
            }
        }
        // Unlock dialog, Pro screen and the ad consent form; the shell only shows after onboarding.
        ProOverlays()
        // Notifications are asked here, in context, the first time protection comes on.
        NotificationPrimer(running)
        // Google Play in-app updates (Play builds from Play only) and the once-only start offers.
        PlayUpdatesEffect()
    }
}

/**
 * The floating dock: a frosted bar (Haze blur over the content scrolling beneath; plain tint where
 * the platform can't blur) capped in width on tablets. One teal capsule sits behind the selected
 * icon and travels with a stretch: its leading edge springs ahead and the trailing edge catches up,
 * so a move reads as motion, not a jump. Drawn in the draw phase: switching tabs never relayouts the bar.
 */
@Composable
private fun BottomBar(current: Tab, haze: HazeState, modifier: Modifier, onSelect: (Tab) -> Unit) {
    val c = NetSentry.colors
    val shape = RoundedCornerShape(Radii.large)
    val style = remember(c) {
        HazeBlurStyle {
            blurRadius(48.dp)
            backgroundColor(c.background)
            colorEffects(listOf(HazeColorEffect.tint(c.background.copy(alpha = 0.55f))))
            noiseFactor(0.04f)
        }
    }
    // Capsule edges in "tab units" (0 = first tab). Leading edge fast, trailing edge slow.
    val start = remember { Animatable(current.ordinal.toFloat()) }
    val end = remember { Animatable(current.ordinal.toFloat()) }
    val reduceMotion = NetSentry.reduceMotion
    LaunchedEffect(current) {
        val target = current.ordinal.toFloat()
        if (reduceMotion) {
            start.snapTo(target)
            end.snapTo(target)
            return@LaunchedEffect
        }
        val forward = target > start.value
        val fast = spring<Float>(dampingRatio = 0.8f, stiffness = 900f)
        val slow = spring<Float>(dampingRatio = 0.85f, stiffness = 260f)
        launch { (if (forward) end else start).animateTo(target, fast) }
        launch { (if (forward) start else end).animateTo(target, slow) }
    }
    val count = Tab.entries.size
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Spacing.l, vertical = Spacing.s), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .widthIn(max = BAR_MAX_WIDTH)
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clip(shape)
                .hazeBlur(HazeInput.Sources(haze), style, HazePerformanceMode.Balanced)
                .border(1.dp, c.outline.copy(alpha = 0.7f), shape)
                .padding(horizontal = Spacing.xs, vertical = Spacing.s)
                .drawBehind {
                    val slot = size.width / count
                    val pill = minOf(CAPSULE_WIDTH.toPx(), slot - 8.dp.toPx())
                    val inset = (slot - pill) / 2
                    val l = start.value * slot + inset
                    val r = end.value * slot + slot - inset
                    val left = if (layoutDirection == LayoutDirection.Rtl) size.width - r else l
                    drawRoundRect(
                        c.primary,
                        Offset(left, 0f),
                        Size(r - l, CAPSULE_HEIGHT.toPx()),
                        CornerRadius(CAPSULE_HEIGHT.toPx() / 2),
                    )
                }
                .selectableGroup(),
        ) {
            Tab.entries.forEach { t -> TabItem(t, t == current, Modifier.weight(1f)) { onSelect(t) } }
        }
    }
}

@Composable
private fun TabItem(tab: Tab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = NetSentry.colors
    val haptics = rememberHaptics()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed && !NetSentry.reduceMotion) 0.9f else 1f, Motion.press(), label = "press")
    val tint by animateColorAsState(if (selected) c.onPrimary else c.muted, Motion.emphasized(Motion.MEDIUM), label = "tint")
    val label by animateColorAsState(if (selected) c.text else c.muted, Motion.emphasized(Motion.MEDIUM), label = "label")
    Column(
        modifier
            .clip(RoundedCornerShape(Radii.medium))
            .selectable(selected, source, indication = null, role = Role.Tab) {
                if (!selected) haptics.tick()
                onClick()
            }
            .graphicsLayer {
                scaleX = press
                scaleY = press
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        // The icon sits in the capsule's box, so the capsule drawn by the bar lines up with it.
        Box(Modifier.height(CAPSULE_HEIGHT).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Icon(painterResource(tab.icon), null, Modifier.size(22.dp), tint = tint)
        }
        Text(
            stringResource(tab.label),
            style = NetSentry.type.label.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold),
            color = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val BAR_MAX_WIDTH = 560.dp
private val CAPSULE_WIDTH = 56.dp
private val CAPSULE_HEIGHT = 32.dp

/** Power button state plus its click: asks for VPN consent when needed, shows Connecting until the engine reports in. */
@Composable
private fun rememberPower(running: Boolean): Pair<PowerState, () -> Unit> {
    val context = LocalContext.current
    var connecting by remember { mutableStateOf(false) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) NetSentryVpnService.start(context) else connecting = false
    }
    LaunchedEffect(running) { if (running) connecting = false }
    LaunchedEffect(connecting) {
        if (connecting) {
            delay(CONNECT_TIMEOUT_MS) // engine failed to start; fall back to Off rather than spin forever
            connecting = false
        }
    }
    val state = when {
        running -> PowerState.On
        connecting -> PowerState.Connecting
        else -> PowerState.Off
    }
    return state to {
        when {
            running -> NetSentryVpnService.stop(context)
            !connecting -> {
                connecting = true
                VpnService.prepare(context)?.let(consent::launch) ?: NetSentryVpnService.start(context)
            }
        }
    }
}

/** UID to a human app name and icon, cached. :core-attribution takes this over in Milestone 4. */
internal class AppInfo(private val pm: PackageManager, context: Context) {
    private val unknown = context.getString(R.string.uid_unknown)
    private val system = context.getString(R.string.uid_system)
    private val iconPx = (40 * context.resources.displayMetrics.density).toInt()
    private val labels = java.util.concurrent.ConcurrentHashMap<Int, String>()
    private val icons = mutableStateMapOf<Int, ImageBitmap?>()
    private val loading = HashSet<Int>() // main thread only
    private val scope = MainScope()

    // Traffic can carry UIDs the package manager won't answer for; that must read as "unknown", not crash (issue #1).
    private fun pkg(uid: Int) =
        if (uid >= Process.FIRST_APPLICATION_UID) runCatching { pm.getPackagesForUid(uid)?.firstOrNull() }.getOrNull() else null

    fun label(uid: Int): String = labels.getOrPut(uid) {
        when {
            uid < 0 -> unknown
            uid < Process.FIRST_APPLICATION_UID -> system
            else -> pkg(uid)?.let { runCatching { pm.getApplicationLabel(pm.getApplicationInfo(it, 0)).toString() }.getOrDefault(it) }
                ?: unknown
        }
    }

    /**
     * Cached icon, or null while it loads off the main thread. The cache is snapshot state, so
     * whoever read null recomposes when the icon lands. Decoding on the main thread caused stutter.
     */
    fun icon(uid: Int): ImageBitmap? {
        if (uid !in icons && loading.add(uid)) {
            scope.launch {
                val bitmap = withContext(Dispatchers.IO) { decode(uid) }
                icons[uid] = bitmap
            }
        }
        return icons[uid]
    }

    private fun decode(uid: Int): ImageBitmap? = pkg(uid)?.let { pkg ->
        runCatching {
            val d = pm.getApplicationIcon(pkg)
            Bitmap.createBitmap(iconPx, iconPx, Bitmap.Config.ARGB_8888).also {
                d.setBounds(0, 0, iconPx, iconPx)
                d.draw(android.graphics.Canvas(it))
            }.asImageBitmap()
        }.getOrNull()
    }
}

private const val CONNECT_TIMEOUT_MS = 10_000L
private const val REVIEW_AFTER_DAYS = 7
private const val REVIEW_BLOCKED = 1_000
private const val REVIEW_BLOCKED_DONE = "review_1k_blocked"
private const val REVIEW_DELAY_MS = 4_000L
