package com.netsentry.app.apps

import androidx.activity.compose.BackHandler
import com.netsentry.app.design.Art
import com.netsentry.app.design.ScreenHeader
import com.netsentry.app.design.SegmentedControl
import com.netsentry.app.design.SkeletonList
import com.netsentry.app.design.contentWidth
import com.netsentry.app.design.pressClick
import androidx.compose.foundation.border
import com.netsentry.app.design.ScreenTitle
import android.Manifest
import android.content.pm.PackageManager
import android.os.Process
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.BarSpacer
import com.netsentry.app.design.EmptyState
import com.netsentry.app.design.FilterChip
import com.netsentry.app.design.Radii
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.staggerIn
import com.netsentry.app.design.tabular
import com.netsentry.app.engine.NetEvent
import com.netsentry.app.rules.AppRule
import com.netsentry.app.rules.AppRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.netsentry.app.design.R as DesignR

/** One row: an installed app (or a UID seen in traffic), with what it did recently. */
private class AppRow(val uid: Int, val packages: List<String>, val connections: Int, val domains: Int, val blocked: Int, val events: Int) {
    // Lookups count: an app that only resolved names has still been active.
    val active get() = events > 0
}

private enum class AppsFilter { Active, All, Ruled }

/**
 * Every app that can use the internet, not only the ones that have: so an app can be blocked before
 * it ever connects. Search by name; filter to apps seen recently, all of them, or ones with a rule.
 */
@Composable
internal fun AppList(
    events: List<NetEvent>,
    appLabel: (Int) -> String,
    appIcon: (Int) -> ImageBitmap?,
    shared: Shared,
    listState: LazyListState,
    firstAppearance: Boolean,
    onOpen: (Int) -> Unit,
) {
    val c = NetSentry.colors
    val context = LocalContext.current
    // Null until the package scan finishes: the list shows skeleton rows meanwhile.
    val scanned by produceState<Map<Int, List<String>>?>(null) {
        value = withContext(Dispatchers.IO) {
            // Names are looked up here, off the main thread, so the first scroll through All apps doesn't stutter.
            internetApps(context.packageManager).also { apps -> apps.keys.forEach { appLabel(it) } }
        }
    }
    val installed = scanned.orEmpty()
    val rules by AppRules.rules.collectAsState()
    val excluded by AppRules.excluded.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(AppsFilter.Active) }
    // Back clears a search before it leaves the tab.
    BackHandler(enabled = query.isNotEmpty()) { query = "" }

    val all = remember(events, installed) {
        val seen = events.groupBy { it.uid }
        // NetSentry's own lookups are recorded too; it isn't one of "your apps".
        (installed.keys + seen.keys - Process.myUid()).map { uid ->
            val list = seen[uid].orEmpty()
            AppRow(
                uid = uid,
                packages = installed[uid].orEmpty(),
                connections = list.count { it.kind != "dns" },
                domains = list.mapNotNull { it.domain }.distinct().size,
                blocked = list.count { it.blocked },
                events = list.size,
            )
        }
    }
    val shown = remember(all, query, filter, rules, excluded) {
        all.filter { a ->
            val ruled = rules[a.uid] != null || a.packages.any { it in excluded }
            when (filter) {
                AppsFilter.Active -> a.active
                AppsFilter.All -> true
                AppsFilter.Ruled -> ruled
            } && (query.isBlank() || appLabel(a.uid).contains(query.trim(), ignoreCase = true))
        }.sortedWith(
            // All apps reads A to Z; the other views put the busiest first.
            if (filter == AppsFilter.All) {
                compareBy { appLabel(it.uid).lowercase() }
            } else {
                compareByDescending<AppRow> { it.connections + it.blocked }.thenBy { appLabel(it.uid).lowercase() }
            },
        )
    }
    val alphabetical = filter == AppsFilter.All && query.isBlank() && shown.isNotEmpty()
    val most = shown.maxOfOrNull { it.connections }?.coerceAtLeast(1) ?: 1

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().contentWidth(),
            state = listState,
            contentPadding = PaddingValues(top = Spacing.s, bottom = Spacing.l, end = if (alphabetical) INDEX_WIDTH else 0.dp),
        ) {
            item {
                ScreenHeader(
                    stringResource(R.string.apps_title),
                    Modifier.padding(horizontal = Spacing.xl),
                    eyebrow = pluralStringResource(R.plurals.apps_summary_all, all.size, all.size),
                )
            }
            item { SearchField(query) { query = it } }
            item {
                SegmentedControl(
                    AppsFilter.entries.map {
                        stringResource(
                            when (it) {
                                AppsFilter.Active -> R.string.apps_filter_active
                                AppsFilter.All -> R.string.apps_filter_all
                                AppsFilter.Ruled -> R.string.apps_filter_ruled
                            },
                        )
                    },
                    filter.ordinal,
                    { filter = AppsFilter.entries[it] },
                    Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.m),
                )
            }
            if (shown.isEmpty() && scanned == null) {
                item { SkeletonList(Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.m)) }
            } else if (shown.isEmpty()) {
                item {
                    // Nothing active yet reads as "turn NetSentry on"; a search or filter with no hits says so instead.
                    val idle = filter == AppsFilter.Active && query.isBlank()
                    EmptyState(
                        if (idle) Art.Grid else Art.Search,
                        stringResource(if (idle) R.string.apps_empty_title else R.string.apps_none_match),
                        stringResource(if (idle) R.string.apps_empty_body else R.string.apps_none_match_body),
                        Modifier.fillMaxWidth().padding(top = Spacing.xl),
                    )
                }
            }
            // One panel with thin dividers rather than a stack of separate cards.
            itemsIndexed(shown, key = { _, a -> a.uid }) { index, a ->
                AppListRow(
                    a,
                    appLabel,
                    appIcon,
                    shared,
                    rules[a.uid],
                    a.packages.any { it in excluded },
                    if (a.active) a.connections / most.toFloat() else null,
                    first = index == 0,
                    last = index == shown.lastIndex,
                    modifier = Modifier.staggerIn(index, firstAppearance),
                ) { onOpen(a.uid) }
            }
            item { BarSpacer() }
        }
        if (alphabetical) {
            // Rows start after the title, search and filter items.
            AlphabetIndex(shown.map { appLabel(it.uid) }, listState, firstRow = HEADER_ITEMS, Modifier.align(Alignment.CenterEnd))
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val c = NetSentry.colors
    BasicTextField(
        query,
        onQuery,
        Modifier
            .padding(horizontal = Spacing.xl)
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(c.surfaceVariant)
            .padding(horizontal = Spacing.xl, vertical = Spacing.m),
        singleLine = true,
        textStyle = NetSentry.type.body.copy(color = c.text),
        cursorBrush = SolidColor(c.accentInk),
        decorationBox = { field ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Icon(painterResource(DesignR.drawable.ph_magnifying_glass), null, Modifier.size(18.dp), tint = c.muted)
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(stringResource(R.string.apps_search), style = NetSentry.type.body, color = c.muted)
                    field()
                }
            }
        },
    )
}

@Composable
private fun AppListRow(
    a: AppRow,
    appLabel: (Int) -> String,
    appIcon: (Int) -> ImageBitmap?,
    shared: Shared,
    rule: AppRule?,
    skipped: Boolean,
    share: Float?,
    first: Boolean,
    last: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val c = NetSentry.colors
    val r = Radii.large
    val shape =
        RoundedCornerShape(if (first) r else 0.dp, if (first) r else 0.dp, if (last) r else 0.dp, if (last) r else 0.dp)
    val name = appLabel(a.uid)
    val current = rule ?: AppRule()
    Column(modifier.padding(horizontal = Spacing.l)) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(shared.container(a.uid))
                .clip(shape)
                .background(c.surface)
                .pressClick(onClick = onClick)
                .heightIn(min = 76.dp)
                .padding(start = Spacing.l, end = Spacing.s, top = Spacing.m, bottom = Spacing.m),
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(a.uid, appIcon, 44.dp, shared.icon(a.uid))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    name,
                    shared.name(a.uid),
                    style = NetSentry.type.body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Text(
                        if (a.active) {
                            pluralStringResource(R.plurals.apps_connections, a.connections, a.connections)
                        } else {
                            stringResource(R.string.apps_no_traffic)
                        },
                        Modifier.weight(1f, fill = false),
                        style = NetSentry.type.label.tabular(),
                        color = c.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (skipped) RuleTag(rule, skipped, a.blocked) else if (a.blocked > 0) BlockedTag(a.blocked)
                }
                if (share != null) {
                    // How busy this app is next to the busiest one on the list.
                    Box(Modifier.fillMaxWidth().height(3.dp).background(c.surfaceVariant, RoundedCornerShape(2.dp))) {
                        Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).fillMaxHeight().background(c.accentInk, RoundedCornerShape(2.dp)))
                    }
                }
            }
            // Block or allow each network right here. An app that skips NetSentry can't be filtered, so no buttons.
            if (!skipped) {
                Row {
                    NetToggle(DesignR.drawable.ph_wifi_high, !current.blockWifi, stringResource(R.string.apps_wifi_for, name)) {
                        AppRules.set(a.uid, current.copy(blockWifi = it.not()))
                    }
                    NetToggle(DesignR.drawable.ph_cell_signal_full, !current.blockCellular, stringResource(R.string.apps_cellular_for, name)) {
                        AppRules.set(a.uid, current.copy(blockCellular = it.not()))
                    }
                }
            }
        }
        if (!last) HorizontalDivider(Modifier.background(c.surface).padding(start = 44.dp + Spacing.l + Spacing.m), color = c.outline)
    }
}

/**
 * One network for one app: the icon alone when allowed; struck through on a rose disc when blocked, so the
 * state never rests on colour. A 44dp target; the buzz matches block (reject) and allow (confirm).
 */
@Composable
private fun NetToggle(icon: Int, allowed: Boolean, description: String, onAllowed: (Boolean) -> Unit) {
    val c = NetSentry.colors
    val haptics = com.netsentry.app.design.rememberHaptics()
    val ink = if (allowed) c.text else c.blocked
    Box(
        Modifier
            .size(44.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .toggleable(allowed, role = androidx.compose.ui.semantics.Role.Switch) {
                if (it) haptics.confirm() else haptics.reject()
                onAllowed(it)
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .background(if (allowed) androidx.compose.ui.graphics.Color.Transparent else c.blocked.copy(alpha = 0.16f), androidx.compose.foundation.shape.CircleShape)
                .drawWithContent {
                    drawContent()
                    if (!allowed) {
                        val pad = size.minDimension * 0.24f
                        drawLine(
                            ink,
                            androidx.compose.ui.geometry.Offset(pad, pad),
                            androidx.compose.ui.geometry.Offset(size.width - pad, size.height - pad),
                            2.dp.toPx(),
                            androidx.compose.ui.graphics.StrokeCap.Round,
                        )
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), null, Modifier.size(20.dp), tint = if (allowed) ink else ink.copy(alpha = 0.7f))
        }
    }
}

/** The app's rule if it has one ("Offline", "No Wi-Fi", "Skips NetSentry"), else how much was blocked. */
@Composable
private fun RuleTag(rule: AppRule?, skipped: Boolean, blocked: Int) {
    val c = NetSentry.colors
    val text = when {
        skipped -> stringResource(R.string.apps_rule_skipped)
        rule?.blockWifi == true && rule.blockCellular -> stringResource(R.string.apps_rule_offline)
        rule?.blockWifi == true -> stringResource(R.string.apps_rule_no_wifi)
        rule?.blockCellular == true -> stringResource(R.string.apps_rule_no_mobile)
        else -> null
    }
    if (text == null) {
        if (blocked > 0) BlockedTag(blocked)
        return
    }
    val hue = if (skipped) c.warning else c.blocked
    Text(
        text,
        Modifier.clip(RoundedCornerShape(Radii.small)).background(hue.copy(alpha = 0.14f)).padding(horizontal = Spacing.s, vertical = 2.dp),
        style = NetSentry.type.caption,
        color = hue,
    )
}

/**
 * Installed apps that can use the internet, by UID (apps sharing a UID come as one). NetSentry itself excluded.
 * Any system failure here only shortens the list: an uncaught one on this coroutine would crash the app
 * (issue #1), and apps seen in traffic still show without it.
 */
private fun internetApps(pm: PackageManager): Map<Int, List<String>> =
    runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        .filter { app ->
            // System UIDs (shared by Settings and other built-ins) already show as one "Android system" row.
            app.uid >= Process.FIRST_APPLICATION_UID && app.uid != Process.myUid() && runCatching {
                pm.checkPermission(Manifest.permission.INTERNET, app.packageName) == PackageManager.PERMISSION_GRANTED &&
                    // System services without a launcher icon are noise here; they still show once they connect.
                    pm.getLaunchIntentForPackage(app.packageName) != null
            }.getOrDefault(false)
        }
        .groupBy({ it.uid }, { it.packageName })

private val INDEX_WIDTH = 24.dp
private const val HEADER_ITEMS = 3
