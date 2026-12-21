/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.NavRow
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.SegmentedControl
import com.netsentry.app.design.ThemeMode
import com.netsentry.app.design.ThemeSchedule
import com.netsentry.app.design.formatMinuteOfDay
import com.netsentry.app.design.rememberHaptics
import com.netsentry.app.design.R as DesignR

/** Settings > Appearance: System / Light / Dark / Scheduled, and the dark hours when scheduled. Free. */
@Composable
internal fun ColumnScope.AppearanceRows(themeMode: ThemeMode, onThemeMode: (ThemeMode) -> Unit) {
    val context = LocalContext.current
    val c = NetSentry.colors
    val hours by ThemeSchedule.hours(context).collectAsState()
    var editing by rememberSaveable { mutableStateOf<Boolean?>(null) } // true = start, false = end
    SegmentedControl(
        ThemeMode.entries.map {
            stringResource(
                when (it) {
                    ThemeMode.System -> R.string.settings_theme_system
                    ThemeMode.Light -> R.string.settings_theme_light
                    ThemeMode.Dark -> R.string.settings_theme_dark
                    ThemeMode.Scheduled -> R.string.settings_theme_scheduled
                },
            )
        },
        themeMode.ordinal,
        { onThemeMode(ThemeMode.entries[it]) },
    )
    AnimatedVisibility(themeMode == ThemeMode.Scheduled) {
        Column {
            Text(stringResource(R.string.settings_theme_schedule_note), style = NetSentry.type.label, color = c.muted)
            NavRow(
                stringResource(R.string.settings_theme_dark_from),
                { editing = true },
                subtitle = formatMinuteOfDay(context, hours.startMinute),
                icon = DesignR.drawable.ph_clock,
            )
            HorizontalDivider(color = c.outline)
            NavRow(
                stringResource(R.string.settings_theme_light_from),
                { editing = false },
                subtitle = formatMinuteOfDay(context, hours.endMinute),
                icon = DesignR.drawable.ph_clock,
            )
        }
    }
    editing?.let { start ->
        TimeDialog(
            title = stringResource(if (start) R.string.settings_theme_dark_from else R.string.settings_theme_light_from),
            minute = if (start) hours.startMinute else hours.endMinute,
            onDone = { m ->
                ThemeSchedule.set(context, if (start) hours.copy(startMinute = m) else hours.copy(endMinute = m))
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(title: String, minute: Int, onDone: (Int) -> Unit, onDismiss: () -> Unit) {
    val c = NetSentry.colors
    val haptics = rememberHaptics()
    val context = LocalContext.current
    val state = rememberTimePickerState(minute / 60, minute % 60, android.text.format.DateFormat.is24HourFormat(context))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = NetSentry.type.title) },
        text = {
            TimePicker(
                state,
                colors = TimePickerDefaults.colors(
                    clockDialColor = c.surfaceVariant,
                    selectorColor = c.primary,
                    timeSelectorSelectedContainerColor = c.primary.copy(alpha = 0.2f),
                    periodSelectorSelectedContainerColor = c.primary.copy(alpha = 0.2f),
                ),
            )
        },
        confirmButton = {
            NetSentryButton(stringResource(R.string.settings_theme_set), {
                haptics.confirm()
                onDone(state.hour * 60 + state.minute)
            })
        },
        dismissButton = { NetSentryButton(stringResource(R.string.settings_cancel), onDismiss, kind = ButtonKind.Text) },
        containerColor = c.surface,
    )
}
