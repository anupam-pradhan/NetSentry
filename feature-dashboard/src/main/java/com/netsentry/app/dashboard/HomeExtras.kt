/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.dashboard

import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.netsentry.app.apps.PackDialog
import com.netsentry.app.data.RangeStats
import com.netsentry.app.design.AppPickerSheet
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.ChoiceChips
import com.netsentry.app.design.Grotesk
import com.netsentry.app.design.IconBadge
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.Radii
import com.netsentry.app.design.SectionLabel
import com.netsentry.app.design.SkeletonList
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.Tile
import com.netsentry.app.design.UiPrefs
import com.netsentry.app.design.ValueLine
import com.netsentry.app.design.formatBytes
import com.netsentry.app.design.pressClick
import com.netsentry.app.design.rememberHaptics
import com.netsentry.app.design.rememberInternetApps
import com.netsentry.app.design.tabular
import com.netsentry.app.design.timeLeft
import com.netsentry.app.engine.Engine
import com.netsentry.app.engine.DataSaver
import com.netsentry.app.engine.GameSession
import com.netsentry.app.engine.Guard
import com.netsentry.app.engine.LeakProbe
import com.netsentry.app.engine.Panic
import com.netsentry.app.premium.Feature
import com.netsentry.app.premium.LockCorner
import com.netsentry.app.premium.Pro
import com.netsentry.app.premium.ProBadge
import com.netsentry.app.premium.rememberMinute
import com.netsentry.app.premium.rememberProOpen
import com.netsentry.app.rules.BatteryGuard
import com.netsentry.app.rules.CapLevel
import com.netsentry.app.rules.DataCaps
import com.netsentry.app.rules.Dns
import com.netsentry.app.rules.Features
import com.netsentry.app.rules.FixHint
import com.netsentry.app.rules.GameMode
import com.netsentry.app.rules.Grade
import com.netsentry.app.rules.Impact
import com.netsentry.app.rules.LeakFinding
import com.netsentry.app.rules.LeakKind
import com.netsentry.app.rules.PinLock
import com.netsentry.app.rules.Policy
import com.netsentry.app.rules.Severity
import com.netsentry.app.rules.moneySaved
import com.netsentry.app.rules.pricePerGb
import java.text.NumberFormat
import java.util.Currency
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.netsentry.app.design.R as DesignR

/**
 * Things that need the user now, each one tappable callout: Always-on VPN off, Block all on,
 * a PIN lock tamper. Nothing shows when all is well.
 */
@Composable
internal fun AttentionCallouts() {
    val context = LocalContext.current
    val c = NetSentry.colors
    val running by Engine.running.collectAsState()
    val alwaysOn by Guard.alwaysOn.collectAsState()
    val panic by Policy.panic.collectAsState()
    val lock by PinLock.state.collectAsState()
    if (panic.active) {
        Spacer(Modifier.height(Spacing.s))
        HomeCallout(DesignR.drawable.ph_prohibit, c.blocked, stringResource(R.string.home_panic_title), stringResource(R.string.home_panic_body)) {
            Panic.toggle(context)
        }
    }
    if (lock.tampered) {
        Spacer(Modifier.height(Spacing.s))
        HomeCallout(DesignR.drawable.ph_lock_simple, c.warning, stringResource(R.string.home_tamper_title), stringResource(R.string.home_tamper_body)) {
            PinLock.acknowledgeTamper()
        }
    }
    if (running && alwaysOn.shouldWarn) {
        Spacer(Modifier.height(Spacing.s))
        HomeCallout(DesignR.drawable.ph_shield_check, c.warning, stringResource(R.string.home_always_on_title), stringResource(R.string.home_always_on_body)) {
            runCatching { context.startActivity(Guard.alwaysOnSettingsIntent()) }
        }
    }
}

/**
 * Quick controls, two to a row: Focus, Data saver, Block all and the leak check. Each is a square
 * that shows its state in words and colour (not colour alone), with a 48dp+ target.
 */
@Composable
internal fun QuickControls(
    appLabel: (Int) -> String,
    appIcon: (Int) -> ImageBitmap?,
    vpnCountry: suspend (ip: String) -> String?,
    onStartProtection: () -> Unit,
) {
    val context = LocalContext.current
    val c = NetSentry.colors
    val haptics = rememberHaptics()
    val focus by Policy.focus.collectAsState()
    val saver by Policy.dataSaver.collectAsState()
    val panic by Policy.panic.collectAsState()
    val now = rememberMinute()
    var focusOpen by rememberSaveable { mutableStateOf(false) }
    var leakOpen by rememberSaveable { mutableStateOf(false) }
    val game by GameMode.state.collectAsState()
    var gameOpen by rememberSaveable { mutableStateOf(false) }
    val cardRequested by PrivacyCardRequest.requested.collectAsState()
    var cardOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(cardRequested) {
        if (cardRequested) {
            cardOpen = true
            PrivacyCardRequest.consume()
        }
    }
    val focusOn = focus.active(now)
    val gameOn = game.active(now)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            ControlBox(
                DesignR.drawable.ph_target,
                c.palette[1],
                stringResource(R.string.home_focus),
                if (focusOn) stringResource(R.string.home_focus_left, timeLeft(context, focus.endsAt, now)) else stringResource(R.string.home_off),
                focusOn,
                Modifier.weight(1f),
            ) {
                if (focusOn) {
                    haptics.confirm()
                    Policy.endFocus()
                } else {
                    focusOpen = true
                }
            }
            ControlBox(
                DesignR.drawable.ph_leaf,
                c.palette[2],
                stringResource(R.string.home_saver),
                stringResource(if (saver.on) R.string.home_saver_on else R.string.home_off),
                saver.on,
                Modifier.weight(1f),
            ) {
                haptics.toggle(!saver.on)
                DataSaver.enable(context, !saver.on, UiPrefs.strings(context, UiPrefs.SAVER_EXTRA))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            ControlBox(
                DesignR.drawable.ph_prohibit,
                c.blocked,
                stringResource(R.string.home_panic),
                stringResource(if (panic.active) R.string.home_panic_on else R.string.home_panic_off),
                panic.active,
                Modifier.weight(1f),
            ) {
                if (panic.active) haptics.confirm() else haptics.reject()
                Panic.toggle(context)
            }
            ControlBox(
                DesignR.drawable.ph_scan,
                c.palette[4],
                stringResource(R.string.home_leak),
                stringResource(R.string.home_leak_run),
                false,
                Modifier.weight(1f),
            ) { leakOpen = true }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            ControlBox(
                DesignR.drawable.ph_game_controller,
                c.palette[3],
                stringResource(R.string.home_game),
                when {
                    !gameOn -> stringResource(R.string.home_off)
                    game.endsAt > 0 -> stringResource(R.string.home_focus_left, timeLeft(context, game.endsAt, now))
                    else -> stringResource(R.string.home_game_on)
                },
                gameOn,
                Modifier.weight(1f),
            ) {
                if (gameOn) {
                    haptics.confirm()
                    GameSession.end(context)
                } else {
                    gameOpen = true
                }
            }
            ControlBox(
                DesignR.drawable.ph_export,
                c.palette[0],
                stringResource(R.string.home_card),
                stringResource(R.string.home_card_state),
                false,
                Modifier.weight(1f),
            ) { cardOpen = true }
        }
    }
    if (focusOpen) FocusSheet(appLabel, appIcon) { focusOpen = false }
    if (gameOpen) GameModeSheet(appLabel, appIcon) { gameOpen = false }
    if (cardOpen) PrivacyCardSheet(rememberWeekScore(vpnCountry), appLabel) { cardOpen = false }
    if (leakOpen) LeakSheet(onStartProtection) { leakOpen = false }
}

@Composable
private fun ControlBox(
    @DrawableRes icon: Int,
    hue: Color,
    title: String,
    state: String,
    on: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val c = NetSentry.colors
    val shape = RoundedCornerShape(Radii.medium)
    Column(
        modifier
            .heightIn(min = 88.dp)
            .clip(shape)
            .background(if (on) hue.copy(alpha = if (c.isDark) 0.14f else 0.1f) else c.surface)
            .border(1.dp, if (on) hue.copy(alpha = 0.55f) else c.outline, shape)
            .pressClick(role = Role.Button, haptic = null, onClick = onClick)
            .semantics(mergeDescendants = true) { stateDescription = state }
            .padding(Spacing.m),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = hue)
        Text(title, style = NetSentry.type.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 2)
        Text(state, style = NetSentry.type.label, color = if (on) c.text else c.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Pick the distracting apps and how long; 25 minutes is free, longer sessions are Pro. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FocusSheet(appLabel: (Int) -> String, appIcon: (Int) -> ImageBitmap?, onDismiss: () -> Unit) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val custom = rememberProOpen(Feature.FocusCustom)
    var apps by remember {
        mutableStateOf(Policy.focus.value.apps.ifEmpty { UiPrefs.strings(context, UiPrefs.FOCUS_APPS).mapNotNull(String::toIntOrNull).toSet() })
    }
    var minutes by remember { mutableStateOf(Policy.FOCUS_FREE_PRESET) }
    var picking by remember { mutableStateOf(false) }
    val includeSystem by Features.settings.collectAsState()
    val installed = rememberInternetApps(includeSystem.includeSystemApps)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = c.background) {
        Column(
            Modifier.padding(horizontal = Spacing.xl).padding(bottom = Spacing.xl).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            Text(stringResource(R.string.home_focus), style = NetSentry.type.headline)
            Text(stringResource(R.string.focus_body), style = NetSentry.type.body, color = c.muted)
            Tile(Modifier.fillMaxWidth(), onClick = { picking = true }) {
                Text(
                    if (apps.isEmpty()) stringResource(R.string.focus_pick) else pluralStringResource(R.plurals.focus_apps, apps.size, apps.size),
                    style = NetSentry.type.body.copy(fontWeight = FontWeight.SemiBold),
                )
                if (apps.isNotEmpty()) {
                    Text(apps.take(PREVIEW_APPS).joinToString(", ") { appLabel(it) }, style = NetSentry.type.label, color = c.muted, maxLines = 2)
                }
            }
            SectionLabel(stringResource(R.string.focus_length))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                ChoiceChips(
                    FOCUS_CHOICES.map { stringResource(R.string.focus_minutes, it) },
                    FOCUS_CHOICES.indexOf(minutes),
                    { i ->
                        val m = FOCUS_CHOICES[i]
                        if (m != Policy.FOCUS_FREE_PRESET && !custom) Pro.ask(Feature.FocusCustom) else minutes = m
                    },
                    Modifier.weight(1f),
                )
            }
            if (!custom) ProBadge()
            NetSentryButton(
                stringResource(R.string.focus_start),
                {
                    haptics.confirm()
                    UiPrefs.putStrings(context, UiPrefs.FOCUS_APPS, apps.map(Int::toString).toSet())
                    Policy.startFocus(apps, minutes)
                    onDismiss()
                },
                Modifier.fillMaxWidth(),
                enabled = apps.isNotEmpty(),
            )
        }
    }
    if (picking) {
        AppPickerSheet(
            stringResource(R.string.focus_pick),
            installed,
            appLabel,
            appIcon,
            apps,
            onDone = {
                apps = it
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}

/** Runs the leak and DNS check off the main thread and lists what it found, each with its fix. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LeakSheet(onStartProtection: () -> Unit, onDismiss: () -> Unit) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var round by remember { mutableStateOf(0) }
    val result by produceState<Result<List<LeakFinding>>?>(null, round) {
        value = null
        value = withContext(Dispatchers.Default) { runCatching { LeakProbe.run(context.applicationContext) } }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = c.background) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Spacing.xl).padding(bottom = Spacing.xl).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            Text(stringResource(R.string.home_leak), style = NetSentry.type.headline)
            val r = result
            when {
                r == null -> SkeletonList(rows = 3)
                r.isFailure -> {
                    Text(stringResource(R.string.leak_failed), style = NetSentry.type.body, color = c.muted)
                    NetSentryButton(stringResource(R.string.leak_again), { round++ }, kind = ButtonKind.Tonal)
                }
                r.getOrDefault(emptyList()).isEmpty() -> Text(stringResource(R.string.leak_clean), style = NetSentry.type.body, color = c.accentInk)
                else -> Tile(Modifier.fillMaxWidth()) {
                    r.getOrDefault(emptyList()).forEachIndexed { i, f ->
                        if (i > 0) HorizontalDivider(color = c.outline)
                        LeakRow(f) {
                            when (f.fix) {
                                FixHint.StartProtection -> onStartProtection()
                                FixHint.OpenPrivateDnsSettings -> runCatching { context.startActivity(LeakProbe.privateDnsSettingsIntent()) }
                                FixHint.OpenVpnSettings -> runCatching { context.startActivity(Guard.alwaysOnSettingsIntent()) }
                                FixHint.TurnOnBypassGuard -> Dns.setStopBypass(true)
                                FixHint.Reconnect -> Toast.makeText(context, R.string.leak_reconnect_hint, Toast.LENGTH_LONG).show()
                                FixHint.None -> Unit
                            }
                            scope.launch { round++ }
                        }
                    }
                }
            }
            if (r != null) NetSentryButton(stringResource(R.string.leak_again), { round++ }, Modifier.fillMaxWidth(), kind = ButtonKind.Text)
        }
    }
}

@Composable
private fun LeakRow(f: LeakFinding, onFix: () -> Unit) {
    val c = NetSentry.colors
    val hue = when (f.severity) {
        Severity.Problem -> c.blocked
        Severity.Warning -> c.warning
        Severity.Info -> c.muted
    }
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(stringResource(leakTitle(f.kind)), style = NetSentry.type.body.copy(fontWeight = FontWeight.SemiBold), color = hue)
        Text(stringResource(leakBody(f.kind)), style = NetSentry.type.label, color = c.muted)
        if (f.fix != FixHint.None) NetSentryButton(stringResource(R.string.leak_fix), onFix, kind = ButtonKind.Tonal)
    }
}

private fun leakTitle(k: LeakKind) = when (k) {
    LeakKind.ProtectionOff -> R.string.leak_off_title
    LeakKind.PrivateDnsStrict -> R.string.leak_pdns_title
    LeakKind.Ipv6NotRouted -> R.string.leak_ipv6_title
    LeakKind.AppsUsingDoh -> R.string.leak_doh_title
    LeakKind.BypassGuardOff -> R.string.leak_bypass_title
    LeakKind.AlwaysOnOff -> R.string.leak_always_title
    LeakKind.LockdownModeOff -> R.string.leak_lockdown_title
}

private fun leakBody(k: LeakKind) = when (k) {
    LeakKind.ProtectionOff -> R.string.leak_off_body
    LeakKind.PrivateDnsStrict -> R.string.leak_pdns_body
    LeakKind.Ipv6NotRouted -> R.string.leak_ipv6_body
    LeakKind.AppsUsingDoh -> R.string.leak_doh_body
    LeakKind.BypassGuardOff -> R.string.leak_bypass_body
    LeakKind.AlwaysOnOff -> R.string.leak_always_body
    LeakKind.LockdownModeOff -> R.string.leak_lockdown_body
}

/**
 * Phone-wide privacy grade over the last 7 days (free), with why (Pro): trackers and their
 * companies, how much talking happens with the screen off, how many countries, how much is blocked.
 */
@Composable
internal fun PrivacyScoreCard(vpnCountry: suspend (ip: String) -> String?, modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    val details = rememberProOpen(Feature.PrivacyDetails)
    val week = rememberWeekScore(vpnCountry)
    var open by rememberSaveable { mutableStateOf(false) }
    Tile(modifier.fillMaxWidth()) {
        if (week == null) {
            SkeletonList(rows = 1)
            return@Tile
        }
        val t = week.trackers
        val offShare = week.offShare
        val countries = week.countries
        val score = week.score
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) {
                if (details) open = !open else Pro.ask(Feature.PrivacyDetails)
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            Text(
                score.grade.name,
                style = NetSentry.type.display.copy(fontFamily = Grotesk),
                color = gradeColor(score.grade),
            )
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.score_title), style = NetSentry.type.body.copy(fontWeight = FontWeight.SemiBold))
                Text(stringResource(R.string.score_points, score.points), style = NetSentry.type.label.tabular(), color = c.muted)
                Text(stringResource(if (open) R.string.score_hide else R.string.score_why), style = NetSentry.type.label, color = c.accentInk)
            }
            if (!details) LockCorner()
        }
        if (open && details) {
            HorizontalDivider(color = c.outline)
            if (score.reasons.isEmpty()) Text(stringResource(R.string.score_clean), style = NetSentry.type.label, color = c.muted)
            score.reasons.forEach { key ->
                val line = when (key) {
                    "trackers" -> pluralStringResource(R.plurals.score_trackers, t.trackers, t.trackers)
                    "companies" -> pluralStringResource(R.plurals.score_companies, t.companies, t.companies)
                    "background" -> stringResource(R.string.score_background, (offShare * PERCENT).toInt())
                    "countries" -> pluralStringResource(R.plurals.score_countries, countries, countries)
                    "blocked" -> stringResource(R.string.score_blocked)
                    else -> key
                }
                Text("• $line", style = NetSentry.type.label, color = c.text)
            }
        }
    }
}

@Composable
private fun gradeColor(g: Grade): Color {
    val c = NetSentry.colors
    return when (g) {
        Grade.A, Grade.B -> c.accentInk
        Grade.C, Grade.D -> c.warning
        Grade.E, Grade.F -> c.blocked
    }
}

/**
 * The prepaid pack: data left (today and in total) and days left, coloured by level. When the pack
 * has a price, money saved by blocking (an estimate, and it says so). Shown only once a pack is set.
 */
@Composable
internal fun PackCard(stats: RangeStats?, modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    val pack by DataCaps.pack.collectAsState()
    val usage by DataCaps.usage.collectAsState()
    val p = pack ?: return
    var editing by rememberSaveable { mutableStateOf(false) }
    val status = remember(p, usage) { DataCaps.packStatus() } ?: return
    val hue = when (status.level) {
        CapLevel.Reached -> c.blocked
        CapLevel.Warning -> c.warning
        CapLevel.Under -> c.accentInk
    }
    Tile(modifier.fillMaxWidth(), onClick = { editing = true }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.pack_card_title), Modifier.weight(1f), style = NetSentry.type.body.copy(fontWeight = FontWeight.SemiBold))
            Text(pluralStringResource(R.plurals.pack_days_left, status.daysLeft, status.daysLeft), style = NetSentry.type.label.tabular(), color = c.muted)
        }
        status.leftToday?.let { ValueLine(stringResource(R.string.pack_left_today), formatBytes(it), valueColor = hue) }
        status.leftTotal?.let { ValueLine(stringResource(R.string.pack_left_total), formatBytes(it), valueColor = hue) }
        if (status.blockHeavy) Text(stringResource(R.string.pack_heavy_on), style = NetSentry.type.label, color = c.warning)
        val perGb = pricePerGb(p)
        val blocked = stats?.blocked
        if (perGb != null && blocked != null) {
            HorizontalDivider(color = c.outline)
            val saved = moneySaved(blocked.toLong(), perGb)
            ValueLine(stringResource(R.string.money_saved), money(saved, p.currency), valueColor = c.accentInk)
            Text(stringResource(R.string.money_saved_note), style = NetSentry.type.caption, color = c.muted)
        }
    }
    if (editing) PackDialog { editing = false }
}

private fun money(amount: Double, currency: String): String = runCatching {
    NumberFormat.getCurrencyInstance().apply { if (currency.isNotBlank()) this.currency = Currency.getInstance(currency) }.format(amount)
}.getOrDefault(String.format(java.util.Locale.getDefault(), "%.2f", amount))

/** Expert: apps that keep hammering blocked servers, which Battery guard has quietened. Hidden when none. */
@Composable
internal fun BatteryGuardCard(appLabel: (Int) -> String, modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    val now = rememberMinute()
    val impacts = remember(now) { BatteryGuard.impacts().filter { it.impact != Impact.Low }.sortedByDescending { it.attemptsPerHour }.take(BATTERY_ROWS) }
    if (impacts.isEmpty()) return
    Tile(modifier.fillMaxWidth()) {
        Text(stringResource(R.string.battery_title), style = NetSentry.type.body.copy(fontWeight = FontWeight.SemiBold))
        Text(stringResource(R.string.battery_body), style = NetSentry.type.label, color = c.muted)
        impacts.forEach { a ->
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(appLabel(a.uid), Modifier.weight(1f), style = NetSentry.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(if (a.quiet) R.string.battery_quiet else R.string.battery_rate, a.attemptsPerHour),
                    style = NetSentry.type.label.tabular(),
                    color = if (a.impact == Impact.High) c.blocked else c.warning,
                )
            }
        }
    }
}

/** A tappable notice row (same look as Home's other callouts). */
@Composable
private fun HomeCallout(@DrawableRes icon: Int, hue: Color, title: String, body: String, onClick: () -> Unit) {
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

/** The one soft Pro offer, after protection has blocked its first 50 connections (paying countries only; Pro decides). */
@Composable
internal fun OfferAfterValue(running: Boolean, stats: RangeStats?) {
    val blocked = stats?.blocked ?: 0
    LaunchedEffect(running, blocked >= VALUE_BLOCKED) {
        if (running && blocked >= VALUE_BLOCKED) Pro.offerAfterValue()
    }
}

private val FOCUS_CHOICES = listOf(25, 45, 60, 90, 120)
private const val PREVIEW_APPS = 4
private const val PERCENT = 100
private const val BATTERY_ROWS = 3
private const val VALUE_BLOCKED = 50
