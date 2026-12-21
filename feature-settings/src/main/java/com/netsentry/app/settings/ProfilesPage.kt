/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.Art
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.ChoiceChips
import com.netsentry.app.design.EmptyState
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.SearchField
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.SwitchRow
import com.netsentry.app.design.WindowDialog
import com.netsentry.app.design.pressClick
import com.netsentry.app.design.rememberHaptics
import com.netsentry.app.design.windowText
import com.netsentry.app.engine.Ssid
import com.netsentry.app.premium.Feature
import com.netsentry.app.premium.ProBadge
import com.netsentry.app.premium.ProSwitchRow
import com.netsentry.app.premium.proOr
import com.netsentry.app.premium.rememberProOpen
import com.netsentry.app.rules.Features
import com.netsentry.app.rules.Profile
import com.netsentry.app.rules.ProfileKind
import com.netsentry.app.rules.Profiles
import com.netsentry.app.rules.TimeWindow
import java.time.DayOfWeek
import com.netsentry.app.design.R as DesignR

/**
 * Profiles (Pro): named sets of rules (Home, Work, Travel…). Tap one to switch; the rules you had
 * are saved into the profile you leave. Optional triggers switch by Wi-Fi name, roaming or time.
 * Profiles that already exist can always be switched, edited and deleted.
 */
@Composable
internal fun ProfilesScreen(onBack: () -> Unit) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val profiles by Profiles.profiles.collectAsState()
    val active by Profiles.active.collectAsState()
    val features by Features.settings.collectAsState()
    val open = rememberProOpen(Feature.Profiles)
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var location by remember { mutableStateOf(Ssid.access(context) == Ssid.Access.Granted) }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { location = it }

    SubPage(stringResource(R.string.profiles_title), onBack, subtitle = stringResource(R.string.profiles_body)) {
        Group(stringResource(R.string.profiles_auto)) {
            ProSwitchRow(
                Feature.Profiles,
                stringResource(R.string.profiles_auto),
                features.autoProfiles,
                { on -> Features.update { it.copy(autoProfiles = on) } },
                subtitle = stringResource(R.string.profiles_auto_body),
            )
            if (features.autoProfiles && !location) {
                // Asked here, at use, with the reason first: only the Wi-Fi name needs it.
                Text(stringResource(R.string.profiles_location_why), style = NetSentry.type.label, color = c.muted)
                NetSentryButton(
                    stringResource(R.string.profiles_location_allow),
                    { askLocation.launch(Manifest.permission.ACCESS_FINE_LOCATION) },
                    Modifier.fillMaxWidth(),
                    kind = ButtonKind.Tonal,
                )
            }
        }
        Group(stringResource(R.string.profiles_list)) {
            if (profiles.isEmpty()) {
                EmptyState(Art.Grid, stringResource(R.string.profiles_empty_title), stringResource(R.string.profiles_empty_body))
            }
            profiles.forEachIndexed { i, p ->
                if (i > 0) HorizontalDivider(color = c.outline)
                ProfileRow(p, p.id == active, onActivate = {
                    haptics.confirm()
                    Profiles.activate(context, p.id)
                }, onEdit = { editing = p.id })
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                NetSentryButton(
                    stringResource(R.string.profiles_add),
                    { proOr(Feature.Profiles) { adding = true } },
                    Modifier.weight(1f),
                    kind = ButtonKind.Tonal,
                    icon = DesignR.drawable.ph_plus,
                )
                if (!open) ProBadge()
            }
        }
    }
    if (adding) AddProfileDialog { adding = false }
    editing?.let { id -> profiles.firstOrNull { it.id == id }?.let { p -> EditProfileDialog(p) { editing = null } } }
}

@Composable
private fun ProfileRow(p: Profile, active: Boolean, onActivate: () -> Unit, onEdit: () -> Unit) {
    val c = NetSentry.colors
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).pressClick(haptic = null, onClick = onActivate),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Column(Modifier.weight(1f)) {
            Text(p.name, style = NetSentry.type.body.copy(fontWeight = FontWeight.SemiBold), color = if (active) c.accentInk else c.text)
            val triggers = listOfNotNull(
                p.ssids.takeIf { it.isNotEmpty() }?.joinToString(", "),
                stringResource(R.string.profiles_roaming).takeIf { p.onRoaming },
                p.windows.firstOrNull()?.let { windowText(context, it.days, it.startMinute, it.endMinute) },
            )
            Text(
                if (active) stringResource(R.string.profiles_in_use) else triggers.joinToString(" · ").ifEmpty { stringResource(R.string.profiles_tap) },
                style = NetSentry.type.label,
                color = c.muted,
            )
        }
        NetSentryButton(stringResource(R.string.profiles_edit), onEdit, kind = ButtonKind.Text)
    }
}

@Composable
private fun AddProfileDialog(onDone: () -> Unit) {
    val c = NetSentry.colors
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(ProfileKind.Home) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.profiles_add), style = NetSentry.type.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Text(stringResource(R.string.profiles_add_body), style = NetSentry.type.label, color = c.muted)
                SearchField(name, { name = it.take(MAX_NAME) }, stringResource(R.string.profiles_name))
                ChoiceChips(ProfileKind.entries.map { stringResource(kindName(it)) }, kind.ordinal, { kind = ProfileKind.entries[it] })
            }
        },
        confirmButton = {
            NetSentryButton(stringResource(R.string.wg_manual_save), {
                Profiles.saveCurrent(context, name.ifBlank { context.getString(kindName(kind)) }, kind)
                onDone()
            })
        },
        dismissButton = { NetSentryButton(stringResource(R.string.settings_cancel), onDone, kind = ButtonKind.Text) },
        containerColor = c.surface,
    )
}

/** Triggers (Wi-Fi names, roaming, one time window), "save current rules here" and delete. */
@Composable
private fun EditProfileDialog(p: Profile, onDone: () -> Unit) {
    val c = NetSentry.colors
    val context = LocalContext.current
    var ssids by remember { mutableStateOf(p.ssids.joinToString(", ")) }
    var roaming by remember { mutableStateOf(p.onRoaming) }
    var window by remember { mutableStateOf(p.windows.firstOrNull()) }
    var pickTime by remember { mutableStateOf(false) }
    val currentWifi = remember { Ssid.current(context) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(p.name, style = NetSentry.type.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Text(stringResource(R.string.profiles_wifi), style = NetSentry.type.label, color = c.muted)
                SearchField(ssids, { ssids = it }, stringResource(R.string.profiles_wifi_hint))
                currentWifi?.let { now ->
                    NetSentryButton(stringResource(R.string.profiles_wifi_current, now), {
                        ssids = (ssids.split(',').map(String::trim).filter(String::isNotEmpty) + now).distinct().joinToString(", ")
                    }, kind = ButtonKind.Text)
                }
                SwitchRow(stringResource(R.string.profiles_roaming), roaming, { roaming = it })
                NetSentryButton(
                    window?.let { windowText(context, it.days, it.startMinute, it.endMinute) } ?: stringResource(R.string.profiles_time),
                    { pickTime = true },
                    Modifier.fillMaxWidth(),
                    kind = ButtonKind.Tonal,
                )
                if (window != null) NetSentryButton(stringResource(R.string.profiles_time_clear), { window = null }, kind = ButtonKind.Text)
                HorizontalDivider(color = c.outline)
                NetSentryButton(stringResource(R.string.profiles_save_rules), {
                    Profiles.saveCurrent(context, p.name, p.kind, p.id)
                    onDone()
                }, Modifier.fillMaxWidth(), kind = ButtonKind.Tonal)
                NetSentryButton(stringResource(R.string.profiles_delete), {
                    Profiles.remove(p.id)
                    onDone()
                }, Modifier.fillMaxWidth(), kind = ButtonKind.Destructive)
            }
        },
        confirmButton = {
            NetSentryButton(stringResource(R.string.wg_manual_save), {
                val names = ssids.split(',').map(String::trim).filter(String::isNotEmpty).toSet()
                Profiles.setTriggers(p.id, names, listOfNotNull(window), roaming)
                onDone()
            })
        },
        dismissButton = { NetSentryButton(stringResource(R.string.settings_cancel), onDone, kind = ButtonKind.Text) },
        containerColor = c.surface,
    )
    if (pickTime) {
        val w = window
        WindowDialog(
            stringResource(R.string.profiles_time),
            w?.days ?: DayOfWeek.entries.toSet(),
            w?.startMinute ?: WORK_START,
            w?.endMinute ?: WORK_END,
            onSave = { days, start, end ->
                window = TimeWindow(days, start, end)
                pickTime = false
            },
            onDismiss = { pickTime = false },
        )
    }
}

private fun kindName(k: ProfileKind) = when (k) {
    ProfileKind.Home -> R.string.profiles_home
    ProfileKind.Work -> R.string.profiles_work
    ProfileKind.Travel -> R.string.profiles_travel
    ProfileKind.Custom -> R.string.profiles_custom
}

private const val MAX_NAME = 40
private const val WORK_START = 9 * 60
private const val WORK_END = 18 * 60
