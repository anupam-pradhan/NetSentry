/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.design

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A setting with a switch: optional badge in its hue, title, one line of why, and [extra] under the
 * title (a Pro badge, a status). The whole row toggles; 56dp+ target; text wraps at large font scale.
 */
@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    @DrawableRes icon: Int? = null,
    hue: Color = NetSentry.colors.palette[3],
    enabled: Boolean = true,
    extra: (@Composable () -> Unit)? = null,
) {
    val c = NetSentry.colors
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        if (icon != null) IconBadge(icon, hue)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = NetSentry.type.body, color = if (enabled) c.text else c.muted)
            extra?.invoke()
            if (subtitle != null) Text(subtitle, style = NetSentry.type.label, color = c.muted)
        }
        // The row is the toggle target; the switch only shows the state (one focus stop for screen readers).
        NetSentrySwitch(checked, onCheckedChange, contentDescription = title, enabled = enabled)
    }
}

/** A row that opens something: optional badge, title, value or note, chevron. */
@Composable
fun NavRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    @DrawableRes icon: Int? = null,
    hue: Color = NetSentry.colors.palette[3],
    extra: (@Composable () -> Unit)? = null,
) {
    val c = NetSentry.colors
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(Radii.small)).pressClick(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        if (icon != null) IconBadge(icon, hue)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = NetSentry.type.body)
            extra?.invoke()
            if (subtitle != null) Text(subtitle, style = NetSentry.type.label, color = c.muted)
        }
        Icon(painterResource(R.drawable.ph_caret_right), null, Modifier.size(18.dp), tint = c.muted)
    }
}

/** UIDs of installed apps that may use the internet (user apps, plus system ones when asked). Null while loading. */
@Composable
fun rememberInternetApps(includeSystem: Boolean): List<Int>? {
    val context = LocalContext.current
    val apps by produceState<List<Int>?>(null, includeSystem) {
        value = withContext(Dispatchers.IO) { internetApps(context.applicationContext, includeSystem) }
    }
    return apps
}

@Suppress("DEPRECATION")
private fun internetApps(context: Context, includeSystem: Boolean): List<Int> {
    val pm = context.packageManager
    val own = context.applicationInfo.uid
    return runCatching { pm.getInstalledPackages(PackageManager.GET_PERMISSIONS) }.getOrDefault(emptyList())
        .asSequence()
        .filter { p -> p.requestedPermissions?.contains(Manifest.permission.INTERNET) == true }
        .mapNotNull { it.applicationInfo }
        .filter { includeSystem || it.flags and ApplicationInfo.FLAG_SYSTEM == 0 || it.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0 }
        .map { it.uid }
        .filter { it != own }
        .distinct()
        .toList()
}

/**
 * Pick any number of apps from [apps]: a search field, then one checkbox row per app (sorted by
 * name). Done hands back the picked set; dismissing changes nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPickerSheet(
    title: String,
    apps: List<Int>?,
    appLabel: (Int) -> String,
    appIcon: (Int) -> ImageBitmap?,
    selected: Set<Int>,
    onDone: (Set<Int>) -> Unit,
    onDismiss: () -> Unit,
    note: String? = null,
) {
    val c = NetSentry.colors
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var picked by remember { mutableStateOf(selected) }
    var query by rememberSaveable { mutableStateOf("") }
    val sorted = remember(apps) { apps.orEmpty().sortedBy { appLabel(it).lowercase() } }
    val shown = remember(sorted, query) { if (query.isBlank()) sorted else sorted.filter { appLabel(it).contains(query.trim(), ignoreCase = true) } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = c.background) {
        Column(Modifier.padding(horizontal = Spacing.xl).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = NetSentry.type.title)
                NetSentryButton(stringResource(R.string.kit_done), { onDone(picked) }, kind = ButtonKind.Text)
            }
            if (note != null) Text(note, style = NetSentry.type.label, color = c.muted)
            SearchField(query, { query = it }, stringResource(R.string.kit_search_apps))
            when {
                apps == null -> SkeletonList(Modifier.padding(vertical = Spacing.m), rows = 5)
                shown.isEmpty() -> Text(stringResource(R.string.kit_no_apps), Modifier.padding(vertical = Spacing.l), style = NetSentry.type.body, color = c.muted)
                else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                    items(shown, key = { it }) { uid ->
                        val on = uid in picked
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .toggleable(on, role = Role.Checkbox) { picked = if (it) picked + uid else picked - uid },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                        ) {
                            val icon = appIcon(uid)
                            if (icon != null) {
                                Image(icon, null, Modifier.size(36.dp).clip(RoundedCornerShape(Radii.small)))
                            } else {
                                Box(Modifier.size(36.dp).clip(RoundedCornerShape(Radii.small)).shimmer())
                            }
                            Text(appLabel(uid), Modifier.weight(1f), style = NetSentry.type.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Checkbox(on, null, colors = CheckboxDefaults.colors(checkedColor = c.primary, checkmarkColor = c.onPrimary, uncheckedColor = c.muted))
                        }
                    }
                }
            }
        }
    }
}

/** One-line search/text input in the app's input style. */
@Composable
fun SearchField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    BasicTextField(
        value,
        onChange,
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(Radii.small))
            .background(c.surfaceVariant)
            .padding(horizontal = Spacing.l, vertical = Spacing.m),
        singleLine = true,
        textStyle = NetSentry.type.body.copy(color = c.text),
        cursorBrush = SolidColor(c.accentInk),
        decorationBox = { field ->
            Box {
                if (value.isEmpty()) Text(hint, style = NetSentry.type.body, color = c.muted)
                field()
            }
        },
    )
}

/** Days of the week as toggle chips, in the locale's order of names (Monday first). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DayChips(days: Set<DayOfWeek>, onChange: (Set<DayOfWeek>) -> Unit, modifier: Modifier = Modifier) {
    val locale = Locale.getDefault()
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        DayOfWeek.entries.forEach { d ->
            val on = d in days
            FilterChip(d.getDisplayName(TextStyle.SHORT, locale), on, { onChange(if (on) days - d else days + d) })
        }
    }
}

/** "Mon–Fri · 22:00–07:00" for a time window. */
fun windowText(context: Context, days: Set<DayOfWeek>, startMinute: Int, endMinute: Int): String {
    val locale = Locale.getDefault()
    val dayText = when {
        days.size == DAYS_IN_WEEK -> context.getString(R.string.kit_every_day)
        else -> DayOfWeek.entries.filter { it in days }.joinToString(" ") { it.getDisplayName(TextStyle.SHORT, locale) }
    }
    return "$dayText · ${clock(context, startMinute)}–${clock(context, endMinute)}"
}

/** Minutes after midnight as the phone's own clock format. */
fun clock(context: Context, minute: Int): String {
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    return java.time.LocalTime.of((minute / 60) % 24, minute % 60).format(java.time.format.DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
}

/**
 * Edit one time window: days, from, to (an end before the start runs overnight). Save needs at
 * least one day.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WindowDialog(
    title: String,
    initialDays: Set<DayOfWeek>,
    initialStart: Int,
    initialEnd: Int,
    onSave: (days: Set<DayOfWeek>, start: Int, end: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val is24 = DateFormat.is24HourFormat(context)
    var days by remember { mutableStateOf(initialDays) }
    var editingEnd by remember { mutableStateOf(false) }
    val start = rememberTimePickerState(initialStart / 60, initialStart % 60, is24)
    val end = rememberTimePickerState(initialEnd / 60, initialEnd % 60, is24)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = NetSentry.type.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                DayChips(days, { days = it })
                SegmentedControl(
                    listOf(
                        stringResource(R.string.kit_from, clock(context, start.hour * 60 + start.minute)),
                        stringResource(R.string.kit_to, clock(context, end.hour * 60 + end.minute)),
                    ),
                    if (editingEnd) 1 else 0,
                    { editingEnd = it == 1 },
                )
                TimeInput(if (editingEnd) end else start)
                val s = start.hour * 60 + start.minute
                val e = end.hour * 60 + end.minute
                if (e <= s) Text(stringResource(R.string.kit_overnight), style = NetSentry.type.label, color = c.muted)
            }
        },
        confirmButton = {
            NetSentryButton(
                stringResource(R.string.kit_save),
                { onSave(days, start.hour * 60 + start.minute, end.hour * 60 + end.minute) },
                enabled = days.isNotEmpty(),
            )
        },
        dismissButton = { NetSentryButton(stringResource(R.string.kit_cancel), onDismiss, kind = ButtonKind.Text) },
        containerColor = c.surface,
    )
}

/** A short label + value pair inside a tile, value in the display face. */
@Composable
fun ValueLine(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = NetSentry.colors.text) {
    Row(modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = NetSentry.type.body, color = NetSentry.colors.muted)
        Text(value, style = NetSentry.type.body.copy(fontFamily = Grotesk, fontWeight = FontWeight.SemiBold).tabular(), color = valueColor)
    }
}

/** "12 min" / "1 h 5 min" left until [until]. */
fun timeLeft(context: Context, until: Long, now: Long = System.currentTimeMillis()): String {
    val minutes = ((until - now).coerceAtLeast(0) + MINUTE_MS - 1) / MINUTE_MS
    return if (minutes < MINUTES_HOUR) {
        context.getString(R.string.kit_minutes, minutes.toInt())
    } else {
        context.getString(R.string.kit_hours_minutes, (minutes / MINUTES_HOUR).toInt(), (minutes % MINUTES_HOUR).toInt())
    }
}

private const val DAYS_IN_WEEK = 7
private const val MINUTE_MS = 60_000L
private const val MINUTES_HOUR = 60
