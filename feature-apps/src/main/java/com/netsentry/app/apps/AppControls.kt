/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.DisposableEffect
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.ChoiceChips
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.SwitchRow
import com.netsentry.app.design.Tile
import com.netsentry.app.design.formatBytes
import com.netsentry.app.design.rememberHaptics
import com.netsentry.app.design.timeLeft
import com.netsentry.app.engine.Bandwidth
import com.netsentry.app.engine.ForegroundApps
import com.netsentry.app.engine.Sims
import com.netsentry.app.premium.AppNav
import com.netsentry.app.premium.Feature
import com.netsentry.app.premium.ProSwitchRow
import com.netsentry.app.premium.rememberMinute
import com.netsentry.app.rules.AppConditions
import com.netsentry.app.rules.FirstMinute
import com.netsentry.app.rules.Helper
import com.netsentry.app.rules.Policy
import com.netsentry.app.rules.TEMP_ALLOW_MINUTES
import com.netsentry.app.rules.TempAllow
import com.netsentry.app.rules.TempAllowList
import kotlinx.coroutines.delay
import com.netsentry.app.design.R as DesignR

/** Allow this app for a few minutes, past every block rule; shows the time left and End now. */
@Composable
internal fun TempAllowCard(uid: Int) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val list by TempAllow.state.collectAsState()
    val now = rememberMinute()
    val key = TempAllowList.app(uid)
    val until = list.entries[key]?.takeIf { it > now }
    val haptics = rememberHaptics()
    Tile(Modifier.fillMaxWidth()) {
        if (until != null) {
            Text(
                stringResource(R.string.temp_active, timeLeft(context, until, now)),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = NetSentry.type.body,
                color = c.accentInk,
            )
            NetSentryButton(stringResource(R.string.temp_end), {
                haptics.reject()
                TempAllow.revoke(key)
            }, Modifier.fillMaxWidth(), kind = ButtonKind.Tonal)
        } else {
            Text(stringResource(R.string.temp_body), style = NetSentry.type.label, color = c.muted)
            ChoiceChips(
                TEMP_ALLOW_MINUTES.map { stringResource(R.string.temp_minutes, it) },
                -1,
                {
                    haptics.confirm()
                    TempAllow.allowApp(uid, TEMP_ALLOW_MINUTES[it])
                },
            )
        }
    }
}

/** When this app may connect: screen off, roaming, only while open (Pro, needs usage access). */
@Composable
internal fun ConditionsCard(uid: Int, name: String) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val all by Policy.appConditions.collectAsState()
    val cond = all[uid] ?: AppConditions()
    val access = rememberUsageAccessNow()
    Tile(Modifier.fillMaxWidth()) {
        SwitchRow(
            stringResource(R.string.cond_screen_off),
            cond.blockScreenOff,
            { Policy.setConditions(uid, cond.copy(blockScreenOff = it)) },
            subtitle = stringResource(R.string.cond_screen_off_body, name),
            icon = DesignR.drawable.ph_device_mobile_light,
        )
        HorizontalDivider(color = c.outline)
        SwitchRow(
            stringResource(R.string.cond_roaming),
            cond.blockRoaming,
            { Policy.setConditions(uid, cond.copy(blockRoaming = it)) },
            subtitle = stringResource(R.string.cond_roaming_body),
            icon = DesignR.drawable.ph_globe_hemisphere_west,
        )
        HorizontalDivider(color = c.outline)
        ProSwitchRow(
            Feature.ForegroundOnly,
            stringResource(R.string.cond_foreground),
            cond.foregroundOnly,
            { Policy.setConditions(uid, cond.copy(foregroundOnly = it)) },
            subtitle = stringResource(if (access) R.string.cond_foreground_body else R.string.cond_foreground_needs),
            icon = DesignR.drawable.ph_squares_four_light,
        )
        if (cond.foregroundOnly && !access) {
            NetSentryButton(
                stringResource(R.string.cond_grant_access),
                { runCatching { context.startActivity(ForegroundApps.accessSettingsIntent(context)) } },
                Modifier.fillMaxWidth(),
                kind = ButtonKind.Tonal,
            )
        }
    }
}

/** Usage access, re-checked each time the screen resumes (the user grants it in system settings). */
@Composable
internal fun rememberUsageAccessNow(): Boolean {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(ForegroundApps.hasAccess(context)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) granted = ForegroundApps.hasAccess(context) }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return granted
}

/** Block this app on the SIM that carries mobile data now (Pro). SIM names need a permission NetSentry skips. */
@Composable
internal fun SimCard(uid: Int) {
    val c = NetSentry.colors
    val rules by Policy.simRules.collectAsState()
    val active = remember { Sims.activeDataSubId() }
    val subs = (rules.filterValues { uid in it }.keys + listOfNotNull(active.takeIf { it >= 0 })).distinct().sorted()
    Tile(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.sim_body), style = NetSentry.type.label, color = c.muted)
        if (subs.isEmpty()) Text(stringResource(R.string.sim_none), style = NetSentry.type.body, color = c.muted)
        subs.forEachIndexed { i, sub ->
            if (i > 0) HorizontalDivider(color = c.outline)
            ProSwitchRow(
                Feature.DualSim,
                stringResource(R.string.sim_block, sub),
                uid in rules[sub].orEmpty(),
                { Policy.setSimBlocked(sub, uid, it) },
                subtitle = if (sub == active) stringResource(R.string.sim_active) else null,
                icon = DesignR.drawable.ph_cell_signal_full,
            )
        }
    }
}

/** What a just-installed app did in its first minute. Shown only when there is a report. */
@Composable
internal fun FirstMinuteCard(packageName: String?) {
    val c = NetSentry.colors
    val reports by FirstMinute.reports.collectAsState()
    val r = reports.lastOrNull { it.packageName == packageName } ?: return
    Tile(Modifier.fillMaxWidth()) {
        Text(
            pluralStringResource(R.plurals.first_minute_line, r.domains.size, r.domains.size, r.blocked),
            style = NetSentry.type.body.copy(fontWeight = FontWeight.SemiBold),
        )
        if (!r.done) Text(stringResource(R.string.first_minute_running), style = NetSentry.type.label, color = c.accentInk)
        r.domains.take(FIRST_MINUTE_ROWS).forEach { Text(it, style = NetSentry.type.label, color = c.muted) }
        if (r.domains.size > FIRST_MINUTE_ROWS) {
            Text(stringResource(R.string.apps_more, r.domains.size - FIRST_MINUTE_ROWS), style = NetSentry.type.label, color = c.muted)
        }
    }
}

/** Live speed of this app, from connections that closed in the last 10 s. Hidden when idle. */
@Composable
internal fun LiveRateLine(uid: Int) {
    val live by Bandwidth.live.collectAsState()
    val rate = live.firstOrNull { it.uid == uid }?.takeIf { it.bytesPerSec > 0 } ?: return
    Text(
        stringResource(R.string.live_rate, formatBytes(rate.bytesPerSec)),
        style = NetSentry.type.label,
        color = NetSentry.colors.accentInk,
    )
}

/**
 * "App not working?": what NetSentry blocked for this app in the last 10 minutes, with one-tap
 * fixes (allow, allow 30 min), what this kind of app is known to need, and the last resort.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HelperSheet(uid: Int, packageName: String?, name: String, onDismiss: () -> Unit) {
    val c = NetSentry.colors
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var refresh by remember { mutableIntStateOf(0) }
    val recent by produceState(Helper.recentBlocked(uid), refresh) {
        while (true) {
            value = Helper.recentBlocked(uid)
            delay(REFRESH_MS)
        }
    }
    val known = remember(packageName) { packageName?.let(Helper::knownBreaks).orEmpty() }
    var done by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(done) {
        if (done != null) {
            delay(DONE_MS)
            done = null
        }
    }
    val haptics = rememberHaptics()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = c.background) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Spacing.xl).padding(bottom = Spacing.xl).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            Text(stringResource(R.string.helper_title), style = NetSentry.type.headline)
            Text(stringResource(R.string.helper_body, name), style = NetSentry.type.body, color = c.muted)
            done?.let {
                Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = NetSentry.type.label, color = c.accentInk)
            }
            Tile(Modifier.fillMaxWidth()) {
                if (recent.isEmpty()) {
                    Text(stringResource(R.string.helper_nothing), style = NetSentry.type.body, color = c.muted)
                }
                val allowed = stringResource(R.string.helper_allowed)
                recent.forEachIndexed { i, hit ->
                    if (i > 0) HorizontalDivider(color = c.outline)
                    FixRow(hit.domain, pluralStringResource(R.plurals.helper_times, hit.count, hit.count), onAllow = {
                        haptics.confirm()
                        Helper.allow(uid, hit.domain)
                        done = allowed
                        refresh++
                    }, onAllowFor = {
                        haptics.confirm()
                        Helper.allowFor(uid, hit.domain, HELPER_MINUTES)
                        done = allowed
                    })
                }
            }
            if (known.isNotEmpty()) {
                Text(stringResource(R.string.helper_known), style = NetSentry.type.title)
                Tile(Modifier.fillMaxWidth()) {
                    val allowed = stringResource(R.string.helper_allowed)
                    known.forEachIndexed { i, k ->
                        if (i > 0) HorizontalDivider(color = c.outline)
                        FixRow(k.domain, k.what, onAllow = {
                            haptics.confirm()
                            Helper.allow(uid, k.domain)
                            done = allowed
                        }, onAllowFor = null)
                    }
                }
            }
            Text(stringResource(R.string.helper_more), style = NetSentry.type.title)
            NetSentryButton(stringResource(R.string.helper_allow_all, HELPER_MINUTES), {
                haptics.confirm()
                TempAllow.allowApp(uid, HELPER_MINUTES)
                onDismiss()
            }, Modifier.fillMaxWidth(), kind = ButtonKind.Tonal)
            if (packageName != null) {
                NetSentryButton(stringResource(R.string.helper_exclude), {
                    Helper.exclude(packageName)
                    onDismiss()
                }, Modifier.fillMaxWidth(), kind = ButtonKind.Text)
                Text(stringResource(R.string.helper_exclude_note), style = NetSentry.type.label, color = c.muted)
            }
            NetSentryButton(stringResource(R.string.helper_support), {
                AppNav.openHelp()
                onDismiss()
            }, Modifier.fillMaxWidth(), kind = ButtonKind.Text)
        }
    }
}

@Composable
private fun FixRow(domain: String, note: String, onAllow: () -> Unit, onAllowFor: (() -> Unit)?) {
    val c = NetSentry.colors
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(domain, style = NetSentry.type.body)
        Text(note, style = NetSentry.type.label, color = c.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            NetSentryButton(stringResource(R.string.helper_allow), onAllow, kind = ButtonKind.Tonal)
            if (onAllowFor != null) NetSentryButton(stringResource(R.string.helper_allow_for, HELPER_MINUTES), onAllowFor, kind = ButtonKind.Text)
        }
    }
}

private const val REFRESH_MS = 5_000L
private const val DONE_MS = 2_500L
private const val HELPER_MINUTES = 30
private const val FIRST_MINUTE_ROWS = 8
