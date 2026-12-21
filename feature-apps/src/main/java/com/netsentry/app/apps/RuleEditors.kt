/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.NetSentrySwitch
import com.netsentry.app.design.SearchField
import com.netsentry.app.design.SegmentedControl
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.SwitchRow
import com.netsentry.app.design.WindowDialog
import com.netsentry.app.design.formatBytes
import com.netsentry.app.design.pressClick
import com.netsentry.app.design.windowText
import com.netsentry.app.premium.Feature
import com.netsentry.app.premium.Pro
import com.netsentry.app.premium.ProBadge
import com.netsentry.app.premium.proOr
import com.netsentry.app.premium.rememberProOpen
import com.netsentry.app.rules.CapNetwork
import com.netsentry.app.rules.CapPeriod
import com.netsentry.app.rules.DataCap
import com.netsentry.app.rules.DataCaps
import com.netsentry.app.rules.IpRules
import com.netsentry.app.rules.ScheduleRule
import com.netsentry.app.rules.Schedules
import com.netsentry.app.rules.TimeWindow
import com.netsentry.app.rules.Verdict
import java.time.DayOfWeek
import java.time.LocalDate
import com.netsentry.app.design.R as DesignR

/*
 * Editors for the Pro rules, shared by an app's page (one uid) and Settings (ALL_APPS = every app).
 * Adding needs Pro; rules already set keep working and can always be switched off or removed.
 */

/** Block windows for [uid]: one row per schedule with its switch and delete, then Add. */
@Composable
fun SchedulesEditor(uid: Int, modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val all by Schedules.rules.collectAsState()
    val mine = all.filter { it.uid == uid }
    val open = rememberProOpen(Feature.Schedules)
    var adding by rememberSaveable { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        if (mine.isEmpty()) Text(stringResource(R.string.sched_none), style = NetSentry.type.label, color = c.muted)
        mine.forEach { rule ->
            val w = rule.windows.firstOrNull()
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    w?.let { windowText(context, it.days, it.startMinute, it.endMinute) }.orEmpty(),
                    Modifier.weight(1f),
                    style = NetSentry.type.body,
                    color = if (rule.enabled) c.text else c.muted,
                )
                NetSentrySwitch(
                    rule.enabled,
                    { on -> if (on && !open) Pro.ask(Feature.Schedules) else Schedules.put(rule.copy(enabled = on)) },
                    contentDescription = stringResource(R.string.sched_toggle),
                )
                DeleteButton(stringResource(R.string.sched_delete)) { Schedules.remove(rule.id) }
            }
        }
        AddButton(stringResource(R.string.sched_add), open) { proOr(Feature.Schedules) { adding = true } }
    }
    if (adding) {
        WindowDialog(
            stringResource(R.string.sched_add),
            DayOfWeek.entries.toSet(),
            DEFAULT_START,
            DEFAULT_END,
            onSave = { days, start, end ->
                Schedules.put(ScheduleRule("s-" + System.currentTimeMillis(), uid, listOf(TimeWindow(days, start, end))))
                adding = false
            },
            onDismiss = { adding = false },
        )
    }
}

/** Data limits for [uid]: usage against each limit, auto-block switch, delete, then Add. */
@Composable
fun DataCapEditor(uid: Int, modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    val caps by DataCaps.caps.collectAsState()
    val usage by DataCaps.usage.collectAsState()
    val mine = caps.filter { it.uid == uid }
    val open = rememberProOpen(Feature.DataCaps)
    var adding by rememberSaveable { mutableStateOf(false) }
    val today = remember { LocalDate.now() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        if (mine.isEmpty()) Text(stringResource(R.string.cap_none), style = NetSentry.type.label, color = c.muted)
        mine.forEachIndexed { i, cap ->
            if (i > 0) HorizontalDivider(color = c.outline)
            val used = usage.used(cap.uid, cap.network, cap.period, today)
            val share = (used.toFloat() / cap.limitBytes.coerceAtLeast(1)).coerceIn(0f, 1f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.cap_line, stringResource(netName(cap.network)), stringResource(periodName(cap.period))),
                        style = NetSentry.type.body,
                    )
                    Text(
                        stringResource(R.string.cap_used, formatBytes(used), formatBytes(cap.limitBytes)),
                        style = NetSentry.type.label,
                        color = if (share >= 1f) c.blocked else c.muted,
                    )
                }
                DeleteButton(stringResource(R.string.cap_delete)) { DataCaps.removeCap(cap.id) }
            }
            Box(Modifier.fillMaxWidth().height(4.dp).background(c.surfaceVariant, RoundedCornerShape(2.dp))) {
                Box(
                    Modifier.fillMaxWidth(share).fillMaxHeight()
                        .background(if (share >= WARN_SHARE) c.blocked else c.accentInk, RoundedCornerShape(2.dp)),
                )
            }
            SwitchRow(
                stringResource(R.string.cap_auto_block),
                cap.autoBlock,
                { DataCaps.putCap(cap.copy(autoBlock = it)) },
                subtitle = stringResource(R.string.cap_auto_block_body),
            )
        }
        AddButton(stringResource(R.string.cap_add), open) { proOr(Feature.DataCaps) { adding = true } }
    }
    if (adding) CapDialog(uid, onDone = { adding = false })
}

@Composable
private fun CapDialog(uid: Int, onDone: () -> Unit) {
    val c = NetSentry.colors
    var network by remember { mutableStateOf(CapNetwork.Mobile) }
    var period by remember { mutableStateOf(CapPeriod.Day) }
    var amount by remember { mutableStateOf("500") }
    var gb by remember { mutableStateOf(false) }
    val bytes = amount.trim().toDoubleOrNull()?.takeIf { it > 0 }?.let { (it * if (gb) GB else MB).toLong() }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.cap_add), style = NetSentry.type.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                SegmentedControl(CapNetwork.entries.map { stringResource(netName(it)) }, network.ordinal, { network = CapNetwork.entries[it] })
                SegmentedControl(CapPeriod.entries.map { stringResource(periodName(it)) }, period.ordinal, { period = CapPeriod.entries[it] })
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                    SearchField(
                        amount,
                        { amount = it.filter { ch -> ch.isDigit() || ch == '.' }.take(MAX_DIGITS) },
                        stringResource(R.string.cap_amount),
                        Modifier.weight(1f),
                    )
                    SegmentedControl(listOf("MB", "GB"), if (gb) 1 else 0, { gb = it == 1 }, Modifier.weight(1f))
                }
                if (bytes == null) Text(stringResource(R.string.cap_amount_bad), style = NetSentry.type.label, color = c.blocked)
            }
        },
        confirmButton = {
            NetSentryButton(stringResource(R.string.rules_save), {
                bytes?.let { DataCaps.putCap(DataCap(uid, network, period, it)) }
                onDone()
            }, enabled = bytes != null)
        },
        dismissButton = { NetSentryButton(stringResource(R.string.rules_cancel), onDone, kind = ButtonKind.Text) },
        containerColor = c.surface,
    )
}

/** IP, range and port rules for [uid]: each rule with its verdict and delete, then Add. */
@Composable
fun IpRulesEditor(uid: Int, modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    val all by IpRules.rules.collectAsState()
    val mine = all.filter { it.uid == uid }
    val open = rememberProOpen(Feature.IpRules)
    var adding by rememberSaveable { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        if (mine.isEmpty()) Text(stringResource(R.string.ip_none), style = NetSentry.type.label, color = c.muted)
        mine.forEach { r ->
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.cidr.toString(), style = NetSentry.type.body)
                    val ports = r.ports?.let { if (it.from == it.to) "${it.from}" else "${it.from}-${it.to}" }
                    Text(
                        listOfNotNull(
                            stringResource(if (r.verdict == Verdict.Block) R.string.ip_block else R.string.ip_allow),
                            ports?.let { stringResource(R.string.ip_ports, it) },
                        ).joinToString(" · "),
                        style = NetSentry.type.label,
                        color = if (r.verdict == Verdict.Block) c.blocked else c.accentInk,
                    )
                }
                DeleteButton(stringResource(R.string.ip_delete)) { IpRules.remove(r.id) }
            }
        }
        AddButton(stringResource(R.string.ip_add), open) { proOr(Feature.IpRules) { adding = true } }
    }
    if (adding) IpDialog(uid, onDone = { adding = false })
}

@Composable
private fun IpDialog(uid: Int, onDone: () -> Unit) {
    val c = NetSentry.colors
    var address by remember { mutableStateOf("") }
    var ports by remember { mutableStateOf("") }
    var block by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.ip_add), style = NetSentry.type.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                SearchField(address, { address = it.trim(); error = false }, stringResource(R.string.ip_address_hint))
                SearchField(ports, { ports = it.filter { ch -> ch.isDigit() || ch == '-' }; error = false }, stringResource(R.string.ip_ports_hint))
                SegmentedControl(
                    listOf(stringResource(R.string.ip_block), stringResource(R.string.ip_allow)),
                    if (block) 0 else 1,
                    { block = it == 0 },
                )
                if (error) Text(stringResource(R.string.ip_bad), style = NetSentry.type.label, color = c.blocked)
            }
        },
        confirmButton = {
            NetSentryButton(stringResource(R.string.rules_save), {
                val ok = runCatching { IpRules.add(uid, address, ports.ifBlank { null }, if (block) Verdict.Block else Verdict.Allow) }.isSuccess
                if (ok) onDone() else error = true
            }, enabled = address.isNotBlank())
        },
        dismissButton = { NetSentryButton(stringResource(R.string.rules_cancel), onDone, kind = ButtonKind.Text) },
        containerColor = c.surface,
    )
}

@Composable
internal fun DeleteButton(description: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).pressClick(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(DesignR.drawable.ph_x), description, Modifier.size(18.dp), tint = NetSentry.colors.muted)
    }
}

/** "+ Add …" as a tonal button; a Pro badge sits beside it while locked. */
@Composable
internal fun AddButton(label: String, open: Boolean, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        NetSentryButton(label, onClick, Modifier.weight(1f), kind = ButtonKind.Tonal, icon = DesignR.drawable.ph_plus)
        if (!open) ProBadge()
    }
}

internal fun netName(n: CapNetwork) = if (n == CapNetwork.Mobile) R.string.net_mobile_data else R.string.net_wifi_only
internal fun periodName(p: CapPeriod) = if (p == CapPeriod.Day) R.string.period_per_day else R.string.period_per_month

private const val DEFAULT_START = 22 * 60
private const val DEFAULT_END = 7 * 60
private const val MB = 1_048_576.0
private const val GB = 1_073_741_824.0
private const val MAX_DIGITS = 7
private const val WARN_SHARE = 0.8f
