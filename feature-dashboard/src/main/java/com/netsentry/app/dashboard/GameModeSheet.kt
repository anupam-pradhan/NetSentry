/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.netsentry.app.design.AppPickerSheet
import com.netsentry.app.design.ChoiceChips
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.SectionLabel
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.SwitchRow
import com.netsentry.app.design.Tile
import com.netsentry.app.design.UiPrefs
import com.netsentry.app.design.rememberHaptics
import com.netsentry.app.design.rememberInternetApps
import com.netsentry.app.engine.ForegroundApps
import com.netsentry.app.engine.GameSession
import com.netsentry.app.premium.Feature
import com.netsentry.app.premium.Pro
import com.netsentry.app.premium.ProBadge
import com.netsentry.app.premium.ProSwitchRow
import com.netsentry.app.premium.rememberProOpen
import com.netsentry.app.rules.Features

/**
 * Game mode setup: the game (one Free, several Pro), voice-chat apps that stay online, how long, whether
 * NetSentry keeps quiet, and (Pro, with usage access) ending by itself when the game closes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GameModeSheet(appLabel: (Int) -> String, appIcon: (Int) -> ImageBitmap?, onDismiss: () -> Unit) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val multi = rememberProOpen(Feature.GameMulti)
    val settings by Features.settings.collectAsState()
    val installed = rememberInternetApps(settings.includeSystemApps)
    var games by remember { mutableStateOf(UiPrefs.strings(context, KEY_GAMES).toUids().let { if (multi) it else it.take(1).toSet() }) }
    var voice by remember {
        mutableStateOf(
            if (UiPrefs.flag(context, KEY_VOICE_SET)) {
                UiPrefs.strings(context, KEY_VOICE).toUids()
            } else {
                GameSession.VOICE_APPS.mapNotNull { runCatching { context.packageManager.getPackageUid(it, 0) }.getOrNull() }.toSet()
            },
        )
    }
    var length by remember { mutableStateOf(1) } // index into LENGTHS; 1 hour by default
    var mute by remember { mutableStateOf(true) }
    var autoEnd by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<Picker?>(null) }
    var access by remember { mutableStateOf(ForegroundApps.hasAccess(context)) }
    // Back from Android's usage-access screen: pick up the new answer.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) access = ForegroundApps.hasAccess(context) }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = c.background) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Spacing.xl).padding(bottom = Spacing.xl).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            Text(stringResource(R.string.home_game), style = NetSentry.type.headline)
            Text(stringResource(R.string.game_body), style = NetSentry.type.body, color = c.muted)
            PickTile(
                if (games.isEmpty()) stringResource(R.string.game_pick) else pluralStringResource(R.plurals.game_games, games.size, games.size),
                games,
                appLabel,
            ) { picking = Picker.Games }
            if (!multi) ProBadge()
            PickTile(
                if (voice.isEmpty()) stringResource(R.string.game_voice_pick) else pluralStringResource(R.plurals.game_voice, voice.size, voice.size),
                voice,
                appLabel,
            ) { picking = Picker.Voice }
            SectionLabel(stringResource(R.string.focus_length))
            ChoiceChips(
                LENGTHS.map { m -> if (m == null) stringResource(R.string.game_until_end) else pluralStringResource(R.plurals.game_hours, m / 60, m / 60) },
                length,
                { length = it },
            )
            SwitchRow(stringResource(R.string.game_mute), mute, { mute = it }, subtitle = stringResource(R.string.game_mute_body))
            ProSwitchRow(
                Feature.GameMulti,
                stringResource(R.string.game_auto_end),
                autoEnd && access,
                { on ->
                    if (on && !access) runCatching { context.startActivity(ForegroundApps.accessSettingsIntent(context)) }
                    autoEnd = on
                },
                subtitle = stringResource(if (access) R.string.game_auto_end_body else R.string.game_auto_end_access),
            )
            NetSentryButton(
                stringResource(R.string.game_start),
                {
                    haptics.confirm()
                    UiPrefs.putStrings(context, KEY_GAMES, games.map(Int::toString).toSet())
                    UiPrefs.putStrings(context, KEY_VOICE, voice.map(Int::toString).toSet())
                    UiPrefs.setFlag(context, KEY_VOICE_SET)
                    GameSession.start(context, games, voice, LENGTHS[length], mute, autoEnd && access && multi)
                    onDismiss()
                },
                Modifier.fillMaxWidth(),
                enabled = games.isNotEmpty(),
            )
        }
    }
    picking?.let { which ->
        AppPickerSheet(
            stringResource(if (which == Picker.Games) R.string.game_pick else R.string.game_voice_pick),
            installed,
            appLabel,
            appIcon,
            if (which == Picker.Games) games else voice,
            onDone = { picked ->
                if (which == Picker.Voice) {
                    voice = picked
                } else if (picked.size > 1 && !multi) {
                    // One game is free; more opens the Pro offer and keeps the first pick.
                    Pro.ask(Feature.GameMulti)
                    games = picked.take(1).toSet()
                } else {
                    games = picked
                }
                picking = null
            },
            onDismiss = { picking = null },
            note = if (which == Picker.Voice) stringResource(R.string.game_voice_note) else null,
        )
    }
}

@Composable
private fun PickTile(title: String, apps: Set<Int>, appLabel: (Int) -> String, onClick: () -> Unit) {
    Tile(Modifier.fillMaxWidth(), onClick = onClick) {
        Text(title, style = NetSentry.type.body.copy(fontWeight = FontWeight.SemiBold))
        if (apps.isNotEmpty()) {
            Text(apps.take(PREVIEW).joinToString(", ") { appLabel(it) }, style = NetSentry.type.label, color = NetSentry.colors.muted, maxLines = 2)
        }
    }
}

private enum class Picker { Games, Voice }

private fun Set<String>.toUids(): Set<Int> = mapNotNull(String::toIntOrNull).toSet()

/** Minutes; null = until ended (or until the game closes with auto-end). */
private val LENGTHS = listOf(60, 120, 180, null)
private const val PREVIEW = 4
private const val KEY_GAMES = "game_apps"
private const val KEY_VOICE = "game_voice"
private const val KEY_VOICE_SET = "game_voice_set"
