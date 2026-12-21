/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.settings

import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.netsentry.app.apps.PackDialog
import com.netsentry.app.data.History
import com.netsentry.app.design.AppPickerSheet
import com.netsentry.app.design.BackBar
import com.netsentry.app.design.BarSpacer
import com.netsentry.app.design.ChoiceChips
import com.netsentry.app.design.NavRow
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.ScreenHeader
import com.netsentry.app.design.SectionLabel
import com.netsentry.app.design.SegmentedControl
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.SwitchRow
import com.netsentry.app.design.Tile
import com.netsentry.app.design.UiPrefs
import com.netsentry.app.design.contentWidth
import com.netsentry.app.design.rememberInternetApps
import com.netsentry.app.engine.Guard
import com.netsentry.app.premium.Feature
import com.netsentry.app.premium.ProNavRow
import com.netsentry.app.rules.DataCaps
import com.netsentry.app.rules.FeatureSettings
import com.netsentry.app.rules.Features
import com.netsentry.app.rules.NewAppAction
import com.netsentry.app.rules.PinLock
import com.netsentry.app.rules.Profiles
import com.netsentry.app.rules.RETENTION_CHOICES
import com.netsentry.app.design.R as DesignR

/** A labelled card on Settings pages: one line of context outside, controls inside. */
@Composable
internal fun Group(title: String, note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    SectionLabel(title, Modifier.padding(top = Spacing.l))
    if (note != null) Text(note, style = NetSentry.type.label, color = NetSentry.colors.muted)
    Tile(Modifier.fillMaxWidth(), content = content)
}

/** A Settings sub-page: Back to Settings, a title, then scrolling content capped at reading width. */
@Composable
internal fun SubPage(title: String, onBack: () -> Unit, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).contentWidth().padding(horizontal = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        BackBar(stringResource(R.string.settings_title_sans), onBack)
        ScreenHeader(title, subtitle = subtitle)
        content()
        BarSpacer()
    }
}

/** Simple (default) keeps Settings short; Expert shows every switch and the Advanced page. */
@Composable
internal fun ModeSection(expert: Boolean) {
    Group(stringResource(R.string.mode_title), note = stringResource(if (expert) R.string.mode_expert_note else R.string.mode_simple_note)) {
        SegmentedControl(
            listOf(stringResource(R.string.mode_simple), stringResource(R.string.mode_expert)),
            if (expert) 1 else 0,
            { i -> Features.update { it.copy(expertMode = i == 1) } },
        )
    }
}

/** Under lockdown: start at boot, Always-on, roaming and (expert) the watchdog, battery guard and metered Wi-Fi. */
@Composable
internal fun ProtectionExtras(f: FeatureSettings) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val alwaysOn by Guard.alwaysOn.collectAsState()
    HorizontalDivider(color = c.outline)
    SwitchRow(
        stringResource(R.string.prot_boot),
        f.bootShield,
        { on -> Features.update { it.copy(bootShield = on) } },
        subtitle = stringResource(R.string.prot_boot_body),
        icon = DesignR.drawable.ph_power,
    )
    HorizontalDivider(color = c.outline)
    NavRow(
        stringResource(R.string.prot_always_on),
        { runCatching { context.startActivity(Guard.alwaysOnSettingsIntent()) } },
        subtitle = stringResource(
            when {
                !alwaysOn.known -> R.string.prot_always_on_body
                alwaysOn.alwaysOn -> R.string.prot_always_on_yes
                else -> R.string.prot_always_on_no
            },
        ),
        icon = DesignR.drawable.ph_shield_check_light,
        hue = if (alwaysOn.shouldWarn) c.warning else c.palette[3],
    )
    HorizontalDivider(color = c.outline)
    SwitchRow(
        stringResource(R.string.prot_roaming),
        f.blockRoaming,
        { on -> Features.update { it.copy(blockRoaming = on) } },
        subtitle = stringResource(R.string.prot_roaming_body),
        icon = DesignR.drawable.ph_globe_hemisphere_west,
    )
    if (!f.expertMode) return
    HorizontalDivider(color = c.outline)
    SwitchRow(
        stringResource(R.string.prot_watchdog),
        f.watchdog,
        { on -> Features.update { it.copy(watchdog = on) } },
        subtitle = stringResource(R.string.prot_watchdog_body),
        icon = DesignR.drawable.ph_arrows_clockwise,
    )
    HorizontalDivider(color = c.outline)
    SwitchRow(
        stringResource(R.string.prot_battery),
        f.batteryGuard,
        { on -> Features.update { it.copy(batteryGuard = on) } },
        subtitle = stringResource(R.string.prot_battery_body),
        icon = DesignR.drawable.ph_battery_high_light,
    )
    HorizontalDivider(color = c.outline)
    SwitchRow(
        stringResource(R.string.prot_metered),
        f.meteredAsMobile,
        { on -> Features.update { it.copy(meteredAsMobile = on) } },
        subtitle = stringResource(R.string.prot_metered_body),
        icon = DesignR.drawable.ph_wifi_high,
    )
}

/** New installs: ask (notification), or apply a default; the first-minute report; (expert) update alerts. */
@Composable
internal fun NewAppRows(f: FeatureSettings) {
    val c = NetSentry.colors
    SwitchRow(
        stringResource(R.string.newapps_prompt),
        f.newAppPrompt,
        { on -> Features.update { it.copy(newAppPrompt = on) } },
        subtitle = stringResource(R.string.newapps_prompt_body),
        icon = DesignR.drawable.ph_bell_simple_light,
    )
    Text(stringResource(R.string.newapps_default), style = NetSentry.type.label, color = c.muted)
    ChoiceChips(
        NewAppAction.entries.map {
            stringResource(
                when (it) {
                    NewAppAction.Ask -> R.string.newapps_ask
                    NewAppAction.Allow -> R.string.newapps_allow
                    NewAppAction.Block -> R.string.newapps_block
                    NewAppAction.WifiOnly -> R.string.newapps_wifi
                },
            )
        },
        f.newAppDefault.ordinal,
        { i -> Features.update { it.copy(newAppDefault = NewAppAction.entries[i]) } },
    )
    HorizontalDivider(color = c.outline)
    SwitchRow(
        stringResource(R.string.newapps_first_minute),
        f.firstMinuteReport,
        { on -> Features.update { it.copy(firstMinuteReport = on) } },
        subtitle = stringResource(R.string.newapps_first_minute_body),
    )
    if (!f.expertMode) return
    HorizontalDivider(color = c.outline)
    SwitchRow(
        stringResource(R.string.newapps_update),
        f.updateInternetAlert,
        { on -> Features.update { it.copy(updateInternetAlert = on) } },
        subtitle = stringResource(R.string.newapps_update_body),
    )
}

/** Malware alerts, profiles and the PIN lock with category lists. */
@Composable
internal fun SafetyRows(f: FeatureSettings, onOpen: (Page) -> Unit) {
    val c = NetSentry.colors
    val profiles by Profiles.profiles.collectAsState()
    val active by Profiles.active.collectAsState()
    val lock by PinLock.state.collectAsState()
    SwitchRow(
        stringResource(R.string.safety_malware),
        f.malwareAlerts,
        { on -> Features.update { it.copy(malwareAlerts = on) } },
        subtitle = stringResource(R.string.safety_malware_body),
        icon = DesignR.drawable.ph_shield_check,
        hue = c.blocked,
    )
    HorizontalDivider(color = c.outline)
    ProNavRow(
        Feature.Profiles,
        stringResource(R.string.profiles_title),
        { onOpen(Page.Profiles) },
        subtitle = profiles.firstOrNull { it.id == active }?.name?.let { stringResource(R.string.profiles_active, it) }
            ?: stringResource(R.string.profiles_row_body),
        icon = DesignR.drawable.ph_squares_four_light,
        hasContent = profiles.isNotEmpty(),
    )
    HorizontalDivider(color = c.outline)
    ProNavRow(
        Feature.PinLock,
        stringResource(R.string.lock_title),
        { onOpen(Page.Lock) },
        subtitle = stringResource(if (lock.enabled) R.string.lock_row_on else R.string.lock_row_body),
        icon = DesignR.drawable.ph_lock_key_light,
        hasContent = lock.enabled,
    )
}

/** Prepaid pack and Data saver's always-allowed apps. */
@Composable
internal fun DataRows(f: FeatureSettings, appLabel: (Int) -> String, appIcon: (Int) -> ImageBitmap?) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val pack by DataCaps.pack.collectAsState()
    var packOpen by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    NavRow(
        stringResource(R.string.data_pack),
        { packOpen = true },
        subtitle = stringResource(if (pack == null) R.string.data_pack_body else R.string.data_pack_set),
        icon = DesignR.drawable.ph_cell_signal_full,
    )
    HorizontalDivider(color = c.outline)
    var extras by remember { mutableStateOf(UiPrefs.strings(context, UiPrefs.SAVER_EXTRA)) }
    NavRow(
        stringResource(R.string.data_saver_allow),
        { picking = true },
        subtitle = if (extras.isEmpty()) stringResource(R.string.data_saver_allow_body) else stringResource(R.string.data_saver_allow_n, extras.size),
        icon = DesignR.drawable.ph_leaf,
    )
    if (packOpen) PackDialog { packOpen = false }
    if (picking) {
        val pm = context.packageManager
        val installed = rememberInternetApps(f.includeSystemApps)
        val selected = remember(extras) {
            extras.mapNotNull { pkg -> runCatching { pm.getPackageUid(pkg, PackageManager.GET_META_DATA) }.getOrNull() }.toSet()
        }
        AppPickerSheet(
            stringResource(R.string.data_saver_allow),
            installed,
            appLabel,
            appIcon,
            selected,
            onDone = { uids ->
                val pkgs = uids.mapNotNull { pm.getPackagesForUid(it)?.firstOrNull() }.toSet()
                UiPrefs.putStrings(context, UiPrefs.SAVER_EXTRA, pkgs)
                extras = pkgs
                picking = false
            },
            onDismiss = { picking = false },
            note = stringResource(R.string.data_saver_allow_note),
        )
    }
}

/** How long the log is kept, system apps in lists, and Lite mode (suggested on low-RAM phones). */
@Composable
internal fun HistoryRows(f: FeatureSettings) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val lowRam = remember { Features.liteSuggested(context) }
    Text(stringResource(R.string.history_keep), style = NetSentry.type.label, color = c.muted)
    SegmentedControl(
        RETENTION_CHOICES.map { days -> if (days == 1) stringResource(R.string.history_one_day) else stringResource(R.string.history_days, days) },
        RETENTION_CHOICES.indexOf(f.logRetentionDays).coerceAtLeast(0),
        { i ->
            Features.update { it.copy(logRetentionDays = RETENTION_CHOICES[i]) }
            History.applyRetention()
        },
    )
    HorizontalDivider(color = c.outline)
    SwitchRow(
        stringResource(R.string.history_system),
        f.includeSystemApps,
        { on -> Features.update { it.copy(includeSystemApps = on) } },
        subtitle = stringResource(R.string.history_system_body),
    )
    HorizontalDivider(color = c.outline)
    val suggest = lowRam && !f.liteMode
    SwitchRow(
        stringResource(R.string.history_lite),
        f.liteMode,
        { on -> Features.update { it.copy(liteMode = on) } },
        subtitle = stringResource(if (suggest) R.string.history_lite_suggest else R.string.history_lite_body),
        icon = DesignR.drawable.ph_battery_high_light,
        hue = if (suggest) c.warning else c.palette[3],
    )
}
