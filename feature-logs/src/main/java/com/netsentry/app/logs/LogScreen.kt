package com.netsentry.app.logs

import com.netsentry.app.design.Art
import com.netsentry.app.design.LiveDot
import com.netsentry.app.design.ScreenHeader
import com.netsentry.app.design.SegmentedControl
import com.netsentry.app.design.contentWidth
import com.netsentry.app.design.pressClick
import com.netsentry.app.design.Radii
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.CircularProgressIndicator
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.io.File
import androidx.core.content.FileProvider
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import android.content.Intent
import android.content.Context
import kotlinx.coroutines.launch
import java.util.Locale
import java.text.SimpleDateFormat
import com.netsentry.app.data.History
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.Icon
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.widget.Toast
import com.netsentry.app.design.ScreenTitle
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.EmptyState
import com.netsentry.app.design.FilterChip
import com.netsentry.app.design.IconBadge
import com.netsentry.app.design.BarSpacer
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.formatBytes
import com.netsentry.app.design.staggerIn
import com.netsentry.app.design.tabular
import com.netsentry.app.engine.NetEvent
import androidx.compose.runtime.collectAsState
import com.netsentry.app.design.ChoiceChips
import com.netsentry.app.rules.DomainChoice
import com.netsentry.app.rules.Rules
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date
import com.netsentry.app.premium.Feature
import com.netsentry.app.premium.LockCorner
import com.netsentry.app.premium.Pro
import com.netsentry.app.premium.rememberProOpen
import com.netsentry.app.design.R as DesignR

private enum class Filter(val label: Int, val keep: (NetEvent) -> Boolean) {
    All(R.string.log_filter_all, { true }),
    Blocked(R.string.log_filter_blocked, { it.blocked }),
    Dns(R.string.log_filter_dns, { it.kind == "dns" }),
    Connections(R.string.log_filter_connections, { it.kind != "dns" }),
}

/** Live stream of DNS answers and connections. Tap-to-block arrives with per-domain rules in Milestone 6. */
@Composable
fun LogScreen(
    events: List<NetEvent>,
    running: Boolean,
    appLabel: (Int) -> String,
    appIcon: (Int) -> ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    val c = NetSentry.colors
    var filter by rememberSaveable { mutableStateOf(Filter.All) }
    val shown = remember(events, filter) { events.filter(filter.keep) }
    val blocked = events.count { it.blocked }

    // Stagger only on first appearance, never while scrolling or as new rows arrive.
    var firstAppearance by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(FIRST_APPEARANCE_MS)
        firstAppearance = false
    }
    val time = remember { DateFormat.getTimeInstance(DateFormat.MEDIUM) }

    // Title, live line and filters stay put; only the stream below scrolls.
    Column(modifier.fillMaxSize().contentWidth()) {
        ScreenHeader(
            stringResource(R.string.log_title),
            Modifier.padding(horizontal = Spacing.xl),
            eyebrow = stringResource(if (running) R.string.log_live else R.string.log_paused, events.size, blocked),
            live = running,
        ) { ExportButton(appLabel) }
        SegmentedControl(
            Filter.entries.map { stringResource(it.label) },
            filter.ordinal,
            { filter = Filter.entries[it] },
            Modifier.padding(horizontal = Spacing.xl).padding(bottom = Spacing.m),
        )
        HorizontalDivider(color = c.outline)
        LogList(shown, events.isEmpty(), firstAppearance, time, appLabel, appIcon)
    }
}

@Composable
private fun ColumnScope.LogList(
    shown: List<NetEvent>,
    noEvents: Boolean,
    firstAppearance: Boolean,
    time: DateFormat,
    appLabel: (Int) -> String,
    appIcon: (Int) -> ImageBitmap?,
) {
    val c = NetSentry.colors
    val clock = time
    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
        if (shown.isEmpty()) {
            item {
                EmptyState(
                    if (noEvents) Art.Radar else Art.Search,
                    stringResource(if (noEvents) R.string.log_empty_title else R.string.log_filtered_title),
                    stringResource(if (noEvents) R.string.log_empty_body else R.string.log_filtered_body),
                    Modifier.fillMaxWidth(),
                )
            }
        }
        itemsIndexed(shown, key = { _, e -> e.id }) { index, e ->
            var open by rememberSaveable(e.id) { mutableStateOf(false) }
            // A timeline: time on the start side, a rail with a node (vermilion when blocked), then the event.
            Row(
                Modifier
                    .staggerIn(index, firstAppearance)
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .pressClick(enabled = e.domain != null, haptic = null) { open = !open }
                    .padding(start = Spacing.l, end = Spacing.xl),
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    clock.format(Date(e.time)),
                    Modifier.width(TIME_WIDTH),
                    style = NetSentry.type.caption.tabular(),
                    color = c.muted,
                    maxLines = 2,
                )
                TimelineNode(e.blocked, first = index == 0, last = index == shown.lastIndex)
                Row(
                    Modifier.weight(1f).padding(vertical = Spacing.m + Spacing.xs / 2),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                val icon = appIcon(e.uid)
                if (icon != null) Image(icon, null, Modifier.size(36.dp)) else IconBadge(DesignR.drawable.ph_squares_four, c.muted)
                Column(Modifier.weight(1f)) {
                    Text(
                        e.domain ?: e.target,
                        style = NetSentry.type.body,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (e.blocked) c.blocked else c.text,
                    )
                    Text(
                        listOf(appLabel(e.uid), e.kind).joinToString(" · ").uppercase(),
                        style = NetSentry.type.caption.tabular(),
                        color = c.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                when {
                    // Icon-free but never colour alone: the word is the signal.
                    e.blocked -> Text(
                        stringResource(R.string.log_blocked).uppercase(),
                        Modifier
                            .border(1.dp, c.blocked.copy(alpha = 0.6f), RoundedCornerShape(Radii.small))
                            .padding(horizontal = Spacing.s, vertical = 3.dp),
                        style = NetSentry.type.caption,
                        color = c.blocked,
                    )
                    e.bytesUp + e.bytesDown > 0 -> Text(
                        "↑${formatBytes(e.bytesUp)}\n↓${formatBytes(e.bytesDown)}",
                        style = NetSentry.type.caption.tabular(),
                        color = c.muted,
                    )
                }
                }
            }
            val domain = e.domain
            if (open && domain != null) {
                DomainRuleChips(
                    e.uid,
                    domain,
                    Modifier.padding(start = Spacing.l + TIME_WIDTH + NODE_WIDTH + Spacing.m * 2, end = Spacing.xl, bottom = Spacing.m),
                )
            }
        }
        item { BarSpacer() }
    }
}

/** The rail through every row, with this event's node: hollow teal when allowed, solid vermilion when blocked. */
@Composable
private fun TimelineNode(blocked: Boolean, first: Boolean, last: Boolean) {
    val c = NetSentry.colors
    Canvas(Modifier.width(NODE_WIDTH).fillMaxHeight()) {
        val x = size.width / 2
        val y = size.height / 2
        val r = 4.dp.toPx()
        val hair = 1.dp.toPx()
        drawLine(c.outline, Offset(x, if (first) y else 0f), Offset(x, if (last) y else size.height), hair)
        if (blocked) {
            drawCircle(c.blocked, r, Offset(x, y))
        } else {
            drawCircle(c.background, r, Offset(x, y))
            drawCircle(c.accentInk, r, Offset(x, y), style = Stroke(1.5.dp.toPx()))
        }
    }
}

private val TIME_WIDTH = 64.dp
private val NODE_WIDTH = 12.dp

private const val FIRST_APPEARANCE_MS = 600L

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

/**
 * Export the whole history (up to 30 days) as CSV: share a copy with another app, or save it on the phone.
 * A PCAP isn't offered: NetSentry never records packets, only who connected where, so it would be made up.
 */
@Composable
private fun ExportButton(appLabel: (Int) -> String) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    // Writing the CSV takes a few seconds on a long history: show it's working and ignore taps until done.
    var busy by remember { mutableStateOf(false) }
    val busyText = stringResource(R.string.log_export_busy)
    val name = "netsentry-log-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".csv"
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val rows = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { History.exportCsv(it, appLabel) }
            }.getOrNull()
            busy = false
            toast(context, rows)
        }
    }
    val allowed = rememberProOpen(Feature.Export)
    Box {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(Radii.medium)).pressClick(enabled = !busy) {
                if (allowed) open = true else Pro.ask(Feature.Export)
            }
                .semantics { if (busy) stateDescription = busyText },
            contentAlignment = Alignment.Center,
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(22.dp), color = c.accentInk, strokeWidth = 2.dp)
            } else {
                Icon(painterResource(DesignR.drawable.ph_export), stringResource(R.string.log_export), Modifier.size(24.dp), tint = c.text)
            }
        }
        if (!allowed) LockCorner(Modifier.align(Alignment.BottomEnd))
        DropdownMenu(open, { open = false }, containerColor = c.surface) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.log_export_share), style = NetSentry.type.body) },
                onClick = {
                    open = false
                    busy = true
                    scope.launch {
                        val ok = shareCsv(context, name, appLabel)
                        busy = false
                        if (!ok) toast(context, null)
                    }
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.log_export_save), style = NetSentry.type.body) },
                onClick = {
                    open = false
                    save.launch(name)
                },
            )
        }
    }
}

/** Writes the CSV to a private cache folder and opens the share sheet on a copy of it. */
private suspend fun shareCsv(context: Context, name: String, appLabel: (Int) -> String): Boolean {
    val file = runCatching {
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() } // one export at a time; no history piling up in the cache
            File(dir, name).also { f -> f.outputStream().use { History.exportCsv(it, appLabel) } }
        }
    }.getOrNull() ?: return false
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.exports", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/csv")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null))
    return true
}

private fun toast(context: Context, rows: Int?) {
    val text = if (rows == null) {
        context.getString(R.string.log_export_failed)
    } else {
        context.resources.getQuantityString(R.plurals.log_exported, rows, rows)
    }
    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
}

/** Its own FileProvider subclass, since an app can declare the plain class only once (the report card has it). */
class ExportFileProvider : FileProvider()
