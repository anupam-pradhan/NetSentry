package com.netsentry.app.apps

import com.netsentry.app.rules.Features
import com.netsentry.app.rules.FirstMinute
import com.netsentry.app.rules.Purpose
import com.netsentry.app.rules.Purposes
import com.netsentry.app.design.RollingCounter
import com.netsentry.app.design.Grotesk
import com.netsentry.app.design.BackBar
import com.netsentry.app.design.contentWidth
import com.netsentry.app.design.pressClick
import androidx.compose.foundation.border
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.netsentry.app.design.Radii
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.IconBadge
import com.netsentry.app.design.Motion
import com.netsentry.app.design.SectionLabel
import com.netsentry.app.design.BarSpacer
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.Sparkline
import com.netsentry.app.design.CountUpText
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.formatBytes
import com.netsentry.app.design.Tile
import com.netsentry.app.design.NetSentrySwitch
import com.netsentry.app.rules.AppRule
import com.netsentry.app.rules.AppRules
import com.netsentry.app.rules.TrackerSummary
import com.netsentry.app.rules.summarizeTrackers
import com.netsentry.app.design.ChoiceChips
import com.netsentry.app.rules.DomainChoice
import com.netsentry.app.rules.Rules
import androidx.compose.runtime.collectAsState
import com.netsentry.app.design.tabular
import com.netsentry.app.engine.NetEvent
import com.netsentry.app.engine.activity
import java.text.DateFormat
import java.util.Date
import com.netsentry.app.design.R as DesignR

/** One domain (or bare IP) this app reached, with every event for it, newest first. */
private class DomainGroup(val name: String, val events: List<NetEvent>) {
    val connections = events.count { it.kind != "dns" }
    val lookups = events.count { it.kind == "dns" }
    val blocked = events.count { it.blocked }
    val last = events.maxOf { it.time }
}

/**
 * Everything one app did, summary first: a plain sentence, three numbers, its activity line, then
 * the domains it reached. Each domain expands in place (one level deep) to show its connections.
 */
@Composable
internal fun AppDetail(
    uid: Int,
    events: List<NetEvent>,
    appLabel: (Int) -> String,
    appIcon: (Int) -> ImageBitmap?,
    shared: Shared,
    onBack: () -> Unit,
    onShowOnMap: (Int) -> Unit,
) {
    val c = NetSentry.colors
    val mine = remember(events, uid) { events.filter { it.uid == uid } }
    val domains = remember(mine) {
        mine.groupBy { it.domain ?: it.target.substringBeforeLast(':').trim('[', ']') }
            .map { (name, list) -> DomainGroup(name, list.sortedByDescending { it.time }) }
            .sortedWith(compareByDescending<DomainGroup> { it.blocked > 0 }.thenByDescending { it.events.size })
    }
    val connections = mine.count { it.kind != "dns" }
    val blocked = mine.count { it.blocked }
    val time = remember { DateFormat.getTimeInstance(DateFormat.MEDIUM) }
    val name = appLabel(uid)
    val context = LocalContext.current
    val packageName = remember(uid) { runCatching { context.packageManager.getPackagesForUid(uid)?.firstOrNull() }.getOrNull() }
    val expert by Features.settings.collectAsState()
    val speedSupported = remember { speedLimitSupported(context) }
    val firstMinute by FirstMinute.reports.collectAsState()

    LazyColumn(Modifier.fillMaxSize().contentWidth()) {
        item { BackBar(stringResource(R.string.apps_title), onBack, Modifier.padding(horizontal = Spacing.l)) }
        // Header: who, when, and the grade. The grade opens the report card.
        item {
            var showReport by remember { mutableStateOf(false) }
            var showHelper by remember { mutableStateOf(false) }
            val report = rememberReport(uid)
            // The list row's surface grows into this panel (container transform), icon and name riding along.
            val panel = RoundedCornerShape(Radii.large)
            Column(
                Modifier
                    .padding(horizontal = Spacing.l, vertical = Spacing.s)
                    .fillMaxWidth()
                    .then(shared.container(uid))
                    .clip(panel)
                    .background(c.surface)
                    .border(1.dp, c.outline, panel)
                    .padding(Spacing.l),
                verticalArrangement = Arrangement.spacedBy(Spacing.l),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.l),
                ) {
                    AppIcon(uid, appIcon, 56.dp, shared.icon(uid))
                    Column(Modifier.weight(1f)) {
                        Text(name, shared.name(uid), style = NetSentry.type.headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (mine.isNotEmpty()) {
                            SectionLabel(stringResource(R.string.apps_last_seen, time.format(Date(mine.maxOf { it.time }))))
                        }
                    }
                }
                // Two quick ways out of the header: the report card, and this app's traffic on the globe.
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    ActionTile(
                        if (report.hasData) {
                            stringResource(R.string.report_tile_title, report.grade.letter)
                        } else {
                            stringResource(R.string.report_tile_none)
                        },
                        stringResource(if (report.hasData) R.string.report_row_short else R.string.report_tile_none_body),
                        Modifier.weight(1f),
                        lead = { GradeBadge(if (report.hasData) report.grade.letter else NO_GRADE, 36.dp) },
                    ) { if (report.hasData) showReport = true }
                    ActionTile(
                        stringResource(R.string.apps_see_on_map),
                        stringResource(R.string.apps_see_on_map_body),
                        Modifier.weight(1f),
                        lead = { IconBadge(DesignR.drawable.ph_globe_hemisphere_west, c.palette[4]) },
                    ) { onShowOnMap(uid) }
                }
                ActionTile(
                    stringResource(R.string.helper_title),
                    stringResource(R.string.helper_tile_body),
                    Modifier.fillMaxWidth(),
                    lead = { IconBadge(DesignR.drawable.ph_wrench, c.warning) },
                ) { showHelper = true }
            }
            if (showReport) ReportCardSheet(report, name, appIcon(uid)) { showReport = false }
            if (showHelper) HelperSheet(uid, packageName, name) { showHelper = false }
        }
        // Each part of the page is its own labelled card, with room between them.
        item {
            Section(stringResource(R.string.apps_section_overview)) {
                Tile(Modifier.fillMaxWidth()) {
                    Row {
                        Number(connections, stringResource(R.string.apps_sq_connections), c.text, Modifier.weight(1f))
                        Number(domains.size, stringResource(R.string.apps_sq_domains), c.text, Modifier.weight(1f))
                        val blockedInk = if (blocked > 0) c.blocked else c.text
                        Number(blocked, stringResource(R.string.apps_sq_blocked), blockedInk, Modifier.weight(1f))
                    }
                    LiveRateLine(uid)
                    HorizontalDivider(color = c.outline)
                    Text(stringResource(R.string.apps_activity).uppercase(), style = NetSentry.type.caption, color = c.muted)
                    val activity = remember(mine) { mine.activity() }
                    if (activity.any { it > 0 }) {
                        Sparkline(activity, c.accentInk, Modifier.fillMaxWidth().height(56.dp))
                    } else {
                        Text(stringResource(R.string.apps_activity_none), style = NetSentry.type.body, color = c.muted)
                    }
                }
            }
        }
        item { Section(stringResource(R.string.apps_section_data)) { DataUsedCard(uid) } }
        item { Section(stringResource(R.string.apps_access_label)) { AccessCard(uid, name) } }
        item { Section(stringResource(R.string.temp_title)) { TempAllowCard(uid) } }
        item { Section(stringResource(R.string.cond_title)) { ConditionsCard(uid, name) } }
        item { Section(stringResource(R.string.sched_title)) { Tile(Modifier.fillMaxWidth()) { SchedulesEditor(uid) } } }
        item { Section(stringResource(R.string.cap_title)) { Tile(Modifier.fillMaxWidth()) { DataCapEditor(uid) } } }
        if (speedSupported) {
            item { Section(stringResource(R.string.speed_title)) { Tile(Modifier.fillMaxWidth()) { SpeedLimitEditor(uid) } } }
        }
        if (expert.expertMode) {
            item { Section(stringResource(R.string.ip_title)) { Tile(Modifier.fillMaxWidth()) { IpRulesEditor(uid) } } }
            item { Section(stringResource(R.string.sim_title)) { SimCard(uid) } }
        }
        if (firstMinute.any { it.packageName == packageName }) {
            item { Section(stringResource(R.string.first_minute_title)) { FirstMinuteCard(packageName) } }
        }
        item {
            val trackers = remember(domains) { summarizeTrackers(domains.map { it.name }) }
            Section(stringResource(R.string.apps_trackers)) { TrackersCard(trackers) }
        }
        item {
            Section(stringResource(R.string.apps_domains_title, domains.size)) {
                Text(stringResource(R.string.apps_domains_hint), style = NetSentry.type.label, color = c.muted)
            }
        }
        val most = domains.maxOfOrNull { it.events.size } ?: 1
        itemsIndexed(domains, key = { _, d -> d.name }) { i, d ->
            DomainRow(uid, d, most, time, first = i == 0, last = i == domains.lastIndex)
        }
        item { BarSpacer() }
    }
}

/** A domain with its share bar; tap to expand its recent connections in place. */
@Composable
private fun DomainRow(uid: Int, d: DomainGroup, most: Int, time: DateFormat, first: Boolean, last: Boolean) {
    val c = NetSentry.colors
    var open by rememberSaveable(d.name) { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 90f else 0f, Motion.emphasized(Motion.MEDIUM), label = "caret")
    val stateText = stringResource(if (open) R.string.apps_expanded else R.string.apps_collapsed)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val r = Radii.medium
    val shape =
        RoundedCornerShape(if (first) r else 0.dp, if (first) r else 0.dp, if (last) r else 0.dp, if (last) r else 0.dp)
    Column(
        Modifier
            .padding(horizontal = Spacing.xl)
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .animateContentSize(Motion.emphasized(Motion.LONG))
            .pressClick(haptic = null) { open = !open }
            .semantics { stateDescription = stateText }
            .padding(horizontal = Spacing.l, vertical = Spacing.m),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Column(Modifier.weight(1f)) {
                Text(
                    d.name,
                    style = NetSentry.type.body,
                    color = if (d.blocked > 0) c.blocked else c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(
                        pluralStringResource(R.plurals.apps_connections, d.connections, d.connections).takeIf { d.connections > 0 },
                        pluralStringResource(R.plurals.apps_lookups, d.lookups, d.lookups).takeIf { d.lookups > 0 },
                        time.format(Date(d.last)),
                    ).joinToString(" · "),
                    style = NetSentry.type.label.tabular(),
                    color = c.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (d.blocked > 0) BlockedTag(d.blocked)
            Icon(
                painterResource(DesignR.drawable.ph_caret_right),
                null,
                // The caret is mirrored in right-to-left layouts, so it turns the other way to point down.
                Modifier.size(16.dp).graphicsLayer { rotationZ = if (rtl) -turn else turn },
                tint = c.muted,
            )
        }
        Box(Modifier.fillMaxWidth().height(3.dp).background(c.surfaceVariant, RoundedCornerShape(2.dp))) {
            Box(
                Modifier
                    .fillMaxWidth(d.events.size / most.toFloat())
                    .fillMaxHeight()
                    .background(if (d.blocked > 0) c.blocked else c.accentInk, RoundedCornerShape(2.dp)),
            )
        }
        if (open) {
            PurposeLine(d.name)
            DomainRuleChips(uid, d.name)
            d.events.take(MAX_EXPANDED).forEach { e ->
                Text(
                    listOfNotNull(
                        e.kind.uppercase(),
                        e.target,
                        time.format(Date(e.time)),
                        if (e.bytesUp + e.bytesDown > 0) "↑${formatBytes(e.bytesUp)} ↓${formatBytes(e.bytesDown)}" else null,
                        if (e.blocked) stringResource(R.string.apps_blocked_word).uppercase() else null,
                    ).joinToString("  ·  "),
                    Modifier
                        .fillMaxWidth()
                        .background(c.surfaceVariant, RoundedCornerShape(Spacing.s))
                        .padding(horizontal = Spacing.m, vertical = Spacing.s),
                    style = NetSentry.type.caption.tabular(),
                    color = if (e.blocked) c.blocked else c.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (d.events.size > MAX_EXPANDED) {
                Text(stringResource(R.string.apps_more, d.events.size - MAX_EXPANDED), style = NetSentry.type.label, color = c.muted)
            }
        }
    }
    if (!last) HorizontalDivider(Modifier.padding(horizontal = Spacing.xl).background(c.surface), color = c.outline)
}

private const val MAX_EXPANDED = 10

/** Network access for this app. Switch on = allowed. Applies to new connections. */
@Composable
private fun AccessCard(uid: Int, name: String) {
    val c = NetSentry.colors
    val rules by AppRules.rules.collectAsState()
    val rule = rules[uid] ?: AppRule()
    val lockdown by AppRules.lockdown.collectAsState()
    val lockdownAllowed by AppRules.allowed.collectAsState()
    Tile(Modifier.fillMaxWidth()) {
        if (lockdown && uid >= FIRST_APP_UID) {
            AccessRow(
                DesignR.drawable.ph_lock_simple,
                stringResource(R.string.apps_lockdown),
                allowed = uid in lockdownAllowed,
                description = stringResource(R.string.apps_lockdown_for, name),
            ) { AppRules.setAllowed(uid, it) }
            HorizontalDivider(color = c.outline)
        }
        AccessRow(
            DesignR.drawable.ph_wifi_high,
            stringResource(R.string.apps_wifi),
            allowed = !rule.blockWifi,
            description = stringResource(R.string.apps_wifi_for, name),
        ) { AppRules.set(uid, rule.copy(blockWifi = !it)) }
        HorizontalDivider(color = c.outline)
        AccessRow(
            DesignR.drawable.ph_cell_signal_full,
            stringResource(R.string.apps_cellular),
            allowed = !rule.blockCellular,
            description = stringResource(R.string.apps_cellular_for, name),
        ) { AppRules.set(uid, rule.copy(blockCellular = !it)) }
        HorizontalDivider(color = c.outline)
        // Skipping routes the app around the VPN entirely: no filtering, and nothing logged.
        val context = LocalContext.current
        val packages = remember(uid) { context.packageManager.getPackagesForUid(uid)?.toList().orEmpty() }
        val excluded by AppRules.excluded.collectAsState()
        val skipped = packages.isNotEmpty() && packages.any { it in excluded }
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(DesignR.drawable.ph_eye_slash_light),
                null,
                Modifier.size(20.dp),
                tint = if (skipped) c.warning else c.text,
            )
            Column(Modifier.weight(1f).padding(start = Spacing.m)) {
                Text(stringResource(R.string.apps_skip), style = NetSentry.type.body)
                Text(
                    stringResource(if (skipped) R.string.apps_skip_on else R.string.apps_skip_off).uppercase(),
                    style = NetSentry.type.caption,
                    color = if (skipped) c.warning else c.muted,
                )
            }
            NetSentrySwitch(
                skipped,
                { AppRules.setExcluded(packages, it) },
                contentDescription = stringResource(R.string.apps_skip_for, name),
                enabled = packages.isNotEmpty(),
            )
        }
        if (!skipped) {
            HorizontalDivider(color = c.outline)
            RouteRow(uid, name)
        }
    }
}

// Android's own UIDs stay online in lockdown (see AppRules.isCore), so they get no switch.
private const val FIRST_APP_UID = 10_000

@Composable
private fun AccessRow(icon: Int, label: String, allowed: Boolean, description: String, onChange: (Boolean) -> Unit) {
    val c = NetSentry.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = if (allowed) c.text else c.blocked)
        Column(Modifier.weight(1f).padding(start = Spacing.m)) {
            Text(label, style = NetSentry.type.body)
            Text(
                stringResource(if (allowed) R.string.apps_allowed else R.string.apps_blocked_word).uppercase(),
                style = NetSentry.type.caption,
                color = if (allowed) c.muted else c.blocked,
            )
        }
        NetSentrySwitch(allowed, onChange, contentDescription = description)
    }
}

/** Block or allow this domain for this app, or everywhere. Takes effect for new connections. */
@Composable
internal fun DomainRuleChips(uid: Int, domain: String, modifier: Modifier = Modifier) {
    val rules by Rules.domains.collectAsState()
    val current = remember(rules, uid, domain) { Rules.choice(uid, domain) }
    ChoiceChips(
        DomainChoice.entries.map {
            stringResource(
                when (it) {
                    DomainChoice.Default -> R.string.rule_default
                    DomainChoice.AllowHere -> R.string.rule_allow_here
                    DomainChoice.BlockHere -> R.string.rule_block_here
                    DomainChoice.AllowEverywhere -> R.string.rule_allow_everywhere
                    DomainChoice.BlockEverywhere -> R.string.rule_block_everywhere
                },
            )
        },
        current.ordinal,
        { Rules.choose(uid, domain, DomainChoice.entries[it]) },
        modifier,
    )
}

/** "8 trackers from 4 companies", then one line per company with what it does. */
@Composable
private fun TrackersCard(t: TrackerSummary) {
    val c = NetSentry.colors
    Tile(Modifier.fillMaxWidth()) {
        Text(
            if (t.trackers == 0) {
                stringResource(R.string.apps_trackers_none)
            } else {
                stringResource(
                    R.string.apps_trackers_sentence,
                    pluralStringResource(R.plurals.apps_n_trackers, t.trackers, t.trackers),
                    pluralStringResource(R.plurals.apps_n_companies, t.companies, t.companies),
                )
            },
            style = NetSentry.type.body,
            color = if (t.trackers == 0) c.muted else c.text,
        )
        t.byCompany.forEach { (company, categories) ->
            HorizontalDivider(color = c.outline)
            Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(company, Modifier.weight(1f), style = NetSentry.type.body)
                Text(categories.joinToString(" · "), style = NetSentry.type.label, color = c.muted)
            }
        }
    }
}

/** A labelled block of the page with space above it. */
@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.padding(horizontal = Spacing.xl).padding(top = Spacing.xl, bottom = Spacing.s),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        SectionLabel(title)
        content()
    }
}

/** A half-width tappable card with a badge, a title and a short line: reads as something to tap. */
@Composable
private fun ActionTile(title: String, body: String, modifier: Modifier, lead: @Composable () -> Unit, onClick: () -> Unit) {
    val c = NetSentry.colors
    val shape = RoundedCornerShape(Radii.medium)
    Row(
        modifier
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.outline, shape)
            .pressClick(onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        lead()
        Column(Modifier.weight(1f)) {
            Text(title, style = NetSentry.type.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(body, style = NetSentry.type.label, color = c.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Number(value: Int, label: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier) {
        RollingCounter(value.toLong(), NetSentry.type.headline.copy(fontFamily = Grotesk), color = color)
        Text(label.uppercase(), style = NetSentry.type.caption, color = NetSentry.colors.muted)
    }
}

/** What this domain is for, from NetSentry's own dictionary. Nothing when unknown. */
@Composable
private fun PurposeLine(domain: String) {
    val p = remember(domain) { Purposes.explain(domain) }
    if (p.purpose == Purpose.Unknown && p.company == null) return
    val what = stringResource(purposeName(p.purpose))
    Text(
        p.company?.let { stringResource(R.string.purpose_company, it, what) } ?: what,
        style = NetSentry.type.label,
        color = NetSentry.colors.accentInk,
    )
}

internal fun purposeName(p: Purpose) = when (p) {
    Purpose.Advertising -> R.string.purpose_ads
    Purpose.Analytics -> R.string.purpose_analytics
    Purpose.Attribution -> R.string.purpose_attribution
    Purpose.CrashReporting -> R.string.purpose_crash
    Purpose.Fingerprinting -> R.string.purpose_fingerprinting
    Purpose.Social -> R.string.purpose_social
    Purpose.Messaging -> R.string.purpose_messaging
    Purpose.Push -> R.string.purpose_push
    Purpose.Cdn -> R.string.purpose_cdn
    Purpose.AppStore -> R.string.purpose_app_store
    Purpose.Maps -> R.string.purpose_maps
    Purpose.Payments -> R.string.purpose_payments
    Purpose.Cloud -> R.string.purpose_cloud
    Purpose.OsServices -> R.string.purpose_os
    Purpose.Unknown -> R.string.purpose_unknown
}
