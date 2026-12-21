package com.netsentry.app.settings

import com.netsentry.app.premium.AppNav
import androidx.compose.runtime.LaunchedEffect
import com.netsentry.app.rules.Features
import com.netsentry.app.design.NavRow
import com.netsentry.app.design.Grotesk
import com.netsentry.app.design.RollingCounter
import com.netsentry.app.design.ScreenHeader
import com.netsentry.app.design.backPreview
import com.netsentry.app.design.contentWidth
import com.netsentry.app.design.pressClick
import com.netsentry.app.design.Radii
import com.netsentry.app.premium.PredictiveBack
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import android.net.Uri
import android.content.Intent
import android.content.Context
import com.netsentry.app.design.ScreenTitle
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.IconBadge
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.data.History
import androidx.compose.material3.AlertDialog
import com.netsentry.app.design.Motion
import com.netsentry.app.design.SectionLabel
import com.netsentry.app.design.SegmentedControl
import com.netsentry.app.design.BarSpacer
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.StatSquare
import com.netsentry.app.design.ThemeMode
import com.netsentry.app.design.Tile
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentrySwitch
import com.netsentry.app.rules.AppRules
import com.netsentry.app.rules.BlocklistSource
import com.netsentry.app.rules.BlocklistState
import com.netsentry.app.rules.Blocklists
import com.netsentry.app.rules.Rules
import java.text.NumberFormat
import com.netsentry.app.premium.Feature
import com.netsentry.app.premium.LockIcon
import com.netsentry.app.premium.Pro
import com.netsentry.app.premium.rememberPremiumState
import com.netsentry.app.premium.rememberProOpen
import com.netsentry.app.premium.R as ProR
import com.netsentry.app.design.R as DesignR

/** Settings home plus the "Your rules" page it opens. DNS and retention settings land in Milestone 7. */
@Composable
fun SettingsScreen(
    version: String,
    themeMode: ThemeMode,
    onThemeMode: (ThemeMode) -> Unit,
    onReplayIntro: () -> Unit,
    appLabel: (Int) -> String,
    appIcon: (Int) -> ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    var page by rememberSaveable { mutableStateOf(Page.Home) }
    val back = PredictiveBack(enabled = page != Page.Home) { page = Page.Home }
    // "Help & support" asked for from elsewhere (the "App not working?" helper).
    val helpWanted by AppNav.helpRequested.collectAsState()
    LaunchedEffect(helpWanted) {
        if (helpWanted) {
            page = Page.Help
            AppNav.helpShown()
        }
    }
    val reduceMotion = NetSentry.reduceMotion
    AnimatedContent(
        page,
        modifier.fillMaxSize(),
        transitionSpec = {
            val dir = if (targetState != Page.Home) 1 else -1
            if (reduceMotion) {
                fadeIn(Motion.emphasized(0)) togetherWith fadeOut(Motion.emphasized(0))
            } else {
                (slideInHorizontally(Motion.emphasized(Motion.LONG)) { dir * it / 6 } + fadeIn(Motion.emphasized(Motion.LONG)))
                    .togetherWith(
                        slideOutHorizontally(Motion.emphasized(Motion.LONG)) { -dir * it / 8 } +
                            fadeOut(Motion.emphasized(Motion.SHORT)),
                    )
            }
        },
        label = "settings",
    ) { shown ->
        val close = { page = Page.Home }
        if (shown == Page.Home) {
            SettingsHome(version, themeMode, onThemeMode, onReplayIntro, appLabel, appIcon, onOpen = { page = it })
        } else {
            Box(Modifier.fillMaxSize().backPreview(back)) {
                when (shown) {
                    Page.Rules -> RulesScreen(appLabel, appIcon, onBack = close)
                    Page.Profiles -> ProfilesScreen(onBack = close)
                    Page.Lock -> LockPage(onBack = close)
                    Page.Notifications -> NotificationsPage(onBack = close)
                    Page.Backup -> BackupPage(onBack = close)
                    Page.Advanced -> AdvancedPage(onBack = close)
                    Page.Help -> HelpPage(onBack = close)
                    Page.Home -> Unit
                }
            }
        }
    }
}

/** Settings' own drill-down pages. */
internal enum class Page { Home, Rules, Profiles, Lock, Notifications, Backup, Advanced, Help }

@Composable
private fun SettingsHome(
    version: String,
    themeMode: ThemeMode,
    onThemeMode: (ThemeMode) -> Unit,
    onReplayIntro: () -> Unit,
    appLabel: (Int) -> String,
    appIcon: (Int) -> ImageBitmap?,
    onOpen: (Page) -> Unit,
) {
    val onOpenRules = { onOpen(Page.Rules) }
    val features by Features.settings.collectAsState()
    val c = NetSentry.colors
    val appRules by AppRules.rules.collectAsState()
    val excluded by AppRules.excluded.collectAsState()
    val domains by Rules.domains.collectAsState()
    val lists by Blocklists.states.collectAsState()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).contentWidth().padding(horizontal = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        ScreenHeader(stringResource(R.string.settings_title_sans))

        ProEntry()

        Tile(Modifier.fillMaxWidth()) {
            NavRow(
                stringResource(R.string.help_title),
                { onOpen(Page.Help) },
                subtitle = stringResource(R.string.help_row_body),
                icon = DesignR.drawable.ph_bell_simple_light,
            )
        }

        ModeSection(features.expertMode)

        // Rules overview first: it's what people come here for.
        Tile(Modifier.fillMaxWidth(), onClick = onOpenRules) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_rules), style = NetSentry.type.title)
                    Text(stringResource(R.string.settings_rules_body), style = NetSentry.type.label, color = c.muted)
                }
                Icon(painterResource(DesignR.drawable.ph_caret_right), null, Modifier.size(18.dp), tint = c.muted)
            }
            // Four rule counts in one instrument strip, split by hairlines; numbers roll when they change.
            HorizontalDivider(color = c.outline)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                RuleCount(appRules.size, stringResource(R.string.settings_sq_apps), c.blocked, Modifier.weight(1f))
                VerticalDivider(color = c.outline)
                RuleCount(domains.size, stringResource(R.string.settings_sq_domains), c.palette[4], Modifier.weight(1f))
                VerticalDivider(color = c.outline)
                RuleCount(excluded.size, stringResource(R.string.settings_sq_skipped), c.palette[2], Modifier.weight(1f))
                VerticalDivider(color = c.outline)
                RuleCount(lists.values.count { it.enabled }, stringResource(R.string.settings_sq_lists), c.palette[0], Modifier.weight(1f))
            }
        }

        // Blocklists have their own screen, from Home's tools.

        Section(stringResource(R.string.protection_title), note = stringResource(R.string.protection_note)) {
            LockdownRow() // Your VPN has its own screen, from Home's tools
            ProtectionExtras(features)
        }

        Section(stringResource(R.string.newapps_title), note = stringResource(R.string.newapps_note)) {
            NewAppRows(features)
        }

        Section(stringResource(R.string.safety_title)) {
            SafetyRows(features, onOpen)
        }

        Section(stringResource(R.string.data_title), note = stringResource(R.string.data_note)) {
            DataRows(features, appLabel, appIcon)
        }

        Section(stringResource(R.string.history_title)) {
            HistoryRows(features)
        }

        Section(stringResource(R.string.dns_title), note = stringResource(R.string.dns_note)) {
            DnsSettings()
        }

        Section(stringResource(R.string.settings_appearance)) {
            SegmentedControl(
                ThemeMode.entries.map {
                    stringResource(
                        when (it) {
                            ThemeMode.System -> R.string.settings_theme_system
                            ThemeMode.Light -> R.string.settings_theme_light
                            ThemeMode.Dark -> R.string.settings_theme_dark
                        },
                    )
                },
                themeMode.ordinal,
                { onThemeMode(ThemeMode.entries[it]) },
            )
        }

        Section(stringResource(R.string.settings_general)) {
            NavRow(stringResource(R.string.notif_title), { onOpen(Page.Notifications) }, icon = DesignR.drawable.ph_bell_simple_light)
            HorizontalDivider(color = c.outline)
            NavRow(stringResource(R.string.backup_title), { onOpen(Page.Backup) }, subtitle = stringResource(R.string.backup_row_body), icon = DesignR.drawable.ph_export)
            HorizontalDivider(color = c.outline)
            if (features.expertMode) {
                NavRow(stringResource(R.string.adv_title), { onOpen(Page.Advanced) }, subtitle = stringResource(R.string.adv_row_body), icon = DesignR.drawable.ph_wrench)
                HorizontalDivider(color = c.outline)
            }
            AddTileRow()
            HorizontalDivider(color = c.outline)
            LinkRow(DesignR.drawable.ph_device_mobile_light, stringResource(R.string.settings_replay_intro), onReplayIntro)
            HorizontalDivider(color = c.outline)
            ClearHistoryRow()
            CrashReportRow()
        }

        Section(stringResource(R.string.settings_about)) {
            Text(stringResource(R.string.settings_promise), style = NetSentry.type.body)
            HorizontalDivider(color = c.outline)
            val context = LocalContext.current
            LinkRow(DesignR.drawable.ph_eye_slash_light, stringResource(R.string.settings_privacy)) { openPage(context, PRIVACY_URL) }
            HorizontalDivider(color = c.outline)
            LinkRow(DesignR.drawable.ph_shield_check_light, stringResource(R.string.settings_terms)) { openPage(context, TERMS_URL) }
            HorizontalDivider(color = c.outline)
            LinkRow(DesignR.drawable.ph_export, stringResource(R.string.settings_source)) { openPage(context, SOURCE_URL) }
            HorizontalDivider(color = c.outline)
            Credits()
            Text(stringResource(R.string.settings_version, version).uppercase(), style = NetSentry.type.caption, color = c.muted)
        }
        BarSpacer()
    }
}

@Composable
private fun RuleCount(value: Int, label: String, hue: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier.padding(vertical = Spacing.xs), horizontalAlignment = Alignment.CenterHorizontally) {
        RollingCounter(value.toLong(), NetSentry.type.title.copy(fontFamily = Grotesk), color = hue, compact = true)
        Text(
            label.uppercase(),
            style = NetSentry.type.caption.copy(letterSpacing = 0.4.sp),
            color = NetSentry.colors.muted,
            maxLines = 2,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Section(title: String, note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    SectionLabel(title, Modifier.padding(top = Spacing.l))
    // One short line of context sits outside the card, so the card holds only controls.
    if (note != null) Text(note, style = NetSentry.type.label, color = NetSentry.colors.muted)
    Tile(Modifier.fillMaxWidth(), content = content)
}

@Composable
internal fun LinkRow(icon: Int, label: String, onClick: () -> Unit) {
    val c = NetSentry.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(Radii.small)).pressClick(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        IconBadge(icon, c.palette[3])
        Text(label, Modifier.weight(1f), style = NetSentry.type.body)
        Icon(painterResource(DesignR.drawable.ph_caret_right), null, Modifier.size(18.dp), tint = c.muted)
    }
}

/** Open-source credits, folded away until asked for. */
@Composable
private fun Credits() {
    val c = NetSentry.colors
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 90f else 0f, Motion.emphasized(Motion.MEDIUM), label = "credits")
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(Modifier.fillMaxWidth().animateContentSize(Motion.emphasized(Motion.LONG))) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).pressClick(haptic = null) { open = !open },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.settings_credits_title), Modifier.weight(1f), style = NetSentry.type.body)
            Icon(
                painterResource(DesignR.drawable.ph_caret_right),
                null,
                Modifier.size(16.dp).graphicsLayer { rotationZ = if (rtl) -turn else turn },
                tint = c.muted,
            )
        }
        if (open) Text(stringResource(R.string.settings_credits), style = NetSentry.type.label, color = c.muted)
    }
}

/** One list: name, what state it's in, and its switch. The status line retries or refreshes on tap. */
@Composable
internal fun BlocklistRow(source: BlocklistSource, state: BlocklistState) {
    val c = NetSentry.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(source.name, style = NetSentry.type.body)
            val status = when {
                state.busy -> stringResource(R.string.settings_bl_downloading)
                state.failed -> stringResource(R.string.settings_bl_failed)
                state.enabled && state.entries > 0 -> stringResource(
                    R.string.settings_bl_entries,
                    NumberFormat.getIntegerInstance().format(state.entries),
                    DateUtils.getRelativeTimeSpanString(
                        state.updatedAt,
                        System.currentTimeMillis(),
                        DateUtils.MINUTE_IN_MILLIS,
                        DateUtils.FORMAT_ABBREV_RELATIVE,
                    ).toString(),
                )
                else -> stringResource(R.string.settings_bl_license, source.license)
            }
            Text(status, style = NetSentry.type.label, color = if (state.failed) c.blocked else c.muted)
        }
        if (state.enabled || state.failed) RefreshButton(source.name, state.busy) { Blocklists.refresh(source.id) }
        NetSentrySwitch(state.enabled, { Blocklists.setEnabled(source.id, it) }, contentDescription = source.name)
        if (source.custom) ItemMenu(source.name, onRename = null, onDelete = { Blocklists.removeCustom(source.id) })
    }
}

/** Add a list by URL: a hosts file or one domain per line, fetched over https like the built-in ones. */
@Composable
internal fun AddListButton() {
    val context = LocalContext.current
    val c = NetSentry.colors
    var open by rememberSaveable { mutableStateOf(false) }
    // Lists already added keep working; only adding a new one needs Pro (free in ad countries).
    val allowed = rememberProOpen(Feature.CustomLists)
    NetSentryButton(
        stringResource(R.string.settings_bl_add),
        { if (allowed) open = true else Pro.ask(Feature.CustomLists) },
        Modifier.fillMaxWidth(),
        kind = ButtonKind.Tonal,
        icon = if (allowed) null else LockIcon,
    )
    if (!open) return
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("https://") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.settings_bl_add_title), style = NetSentry.type.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Field(R.string.settings_bl_url, url, { url = it }, R.string.settings_bl_url_hint)
                Field(R.string.wg_f_name, name, { name = it }, R.string.wg_f_optional)
                error?.let { Text(it, style = NetSentry.type.label, color = c.blocked) }
            }
        },
        confirmButton = {
            NetSentryButton(stringResource(R.string.wg_manual_save), {
                error = runCatching { Blocklists.addCustom(name, url) }.exceptionOrNull()
                    ?.let { problemText(context, it, context.getString(R.string.err_not_https)) }
                if (error == null) open = false
            })
        },
        dismissButton = { NetSentryButton(stringResource(R.string.settings_cancel), { open = false }, kind = ButtonKind.Text) },
        containerColor = c.surface,
    )
}

/** Update one list now. Spins while that list downloads. */
@Composable
private fun RefreshButton(listName: String, busy: Boolean, onClick: () -> Unit) {
    val c = NetSentry.colors
    val spin = if (busy && !NetSentry.reduceMotion) {
        rememberInfiniteTransition("refresh").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), "spin")
    } else {
        null
    }
    Box(
        Modifier.size(48.dp).clip(CircleShape).pressClick(enabled = !busy, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(DesignR.drawable.ph_arrows_clockwise),
            stringResource(R.string.settings_bl_refresh, listName),
            Modifier.size(20.dp).graphicsLayer { rotationZ = spin?.value ?: 0f },
            tint = if (busy) c.accentInk else c.muted,
        )
    }
}

/** Deletes all saved connections after a confirmation. Rules and blocklists are kept. */
@Composable
private fun ClearHistoryRow() {
    val c = NetSentry.colors
    var confirm by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).pressClick { confirm = true },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        IconBadge(DesignR.drawable.ph_prohibit, c.blocked)
        Text(stringResource(R.string.settings_clear), Modifier.weight(1f), style = NetSentry.type.body, color = c.blocked)
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.settings_clear_title), style = NetSentry.type.title) },
            text = { Text(stringResource(R.string.settings_clear_body), style = NetSentry.type.body) },
            confirmButton = {
                NetSentryButton(stringResource(R.string.settings_clear_confirm), {
                    History.clear()
                    confirm = false
                }, kind = ButtonKind.Destructive)
            },
            dismissButton = { NetSentryButton(stringResource(R.string.settings_cancel), { confirm = false }, kind = ButtonKind.Text) },
            containerColor = c.surface,
        )
    }
}

/** Opens a page in the browser; does nothing if the phone has none. */
private fun openPage(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private const val PRIVACY_URL = "https://quickmediasolution.pages.dev/products/netsentry/privacy"
private const val SOURCE_URL = "https://github.com/anupam-pradhan/NetSentry"
private const val TERMS_URL = "https://quickmediasolution.pages.dev/products/netsentry/terms"

/** NetSentry Pro at the top of Settings: opens the plans screen. */
@Composable
private fun ProEntry() {
    val c = NetSentry.colors
    val state = rememberPremiumState()
    Tile(Modifier.fillMaxWidth(), onClick = Pro::openPlans) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            IconBadge(if (state.pro) DesignR.drawable.ph_check else LockIcon, c.accentInk)
            Column(Modifier.weight(1f)) {
                Text(stringResource(ProR.string.pro_settings_entry), style = NetSentry.type.title)
                val note = when {
                    state.pro -> ProR.string.pro_settings_entry_pro
                    state.showAds -> ProR.string.pro_settings_entry_ads
                    else -> ProR.string.pro_settings_entry_other
                }
                Text(stringResource(note), style = NetSentry.type.label, color = c.muted)
            }
            Icon(painterResource(DesignR.drawable.ph_caret_right), null, Modifier.size(18.dp), tint = c.muted)
        }
    }
}
