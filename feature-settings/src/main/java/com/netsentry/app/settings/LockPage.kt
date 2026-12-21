/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.Radii
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.rememberHaptics
import com.netsentry.app.premium.Feature
import com.netsentry.app.premium.ProSwitchRow
import com.netsentry.app.premium.proOr
import com.netsentry.app.rules.Blocklists
import com.netsentry.app.rules.ListCategory
import com.netsentry.app.rules.PinLock

/**
 * PIN lock and category lists (Pro): with a PIN, Stop in the notification and the tile open the
 * app instead of stopping protection. Category lists block adult, gambling, social or gaming sites.
 * Removing the PIN needs the PIN; turning a list off always works.
 */
@Composable
internal fun LockPage(onBack: () -> Unit) {
    val c = NetSentry.colors
    val lock by PinLock.state.collectAsState()
    val lists by Blocklists.states.collectAsState()
    var setting by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf(false) }
    val categories = remember {
        Blocklists.catalog.filter { it.category in setOf(ListCategory.Adult, ListCategory.Gambling, ListCategory.Social, ListCategory.Gaming) }
    }
    SubPage(stringResource(R.string.lock_title), onBack, subtitle = stringResource(R.string.lock_body)) {
        Group(stringResource(R.string.lock_pin)) {
            Text(
                stringResource(if (lock.enabled) R.string.lock_pin_on else R.string.lock_pin_off),
                style = NetSentry.type.body,
                color = if (lock.enabled) c.accentInk else c.muted,
            )
            if (lock.enabled) {
                NetSentryButton(stringResource(R.string.lock_remove), { removing = true }, Modifier.fillMaxWidth(), kind = ButtonKind.Tonal)
            } else {
                NetSentryButton(stringResource(R.string.lock_set), { proOr(Feature.PinLock) { setting = true } }, Modifier.fillMaxWidth())
            }
        }
        Group(stringResource(R.string.lock_categories), note = stringResource(R.string.lock_categories_note)) {
            if (categories.isEmpty()) Text(stringResource(R.string.lock_categories_none), style = NetSentry.type.body, color = c.muted)
            categories.forEachIndexed { i, src ->
                if (i > 0) HorizontalDivider(color = c.outline)
                ProSwitchRow(
                    Feature.PinLock,
                    src.name,
                    lists[src.id]?.enabled == true,
                    { Blocklists.setEnabled(src.id, it) },
                    subtitle = stringResource(R.string.settings_bl_license, src.license),
                )
            }
        }
    }
    if (setting) PinDialog(stringResource(R.string.lock_set), confirmTwice = true, onDismiss = { setting = false }) { pin ->
        runCatching { PinLock.setPin(pin) }.isSuccess.also { if (it) setting = false }
    }
    if (removing) PinDialog(stringResource(R.string.lock_remove), confirmTwice = false, onDismiss = { removing = false }) { pin ->
        PinLock.clear(pin).also { if (it) removing = false }
    }
}

/** Enter a 4-12 digit PIN (twice when setting). [onPin] returns false for a wrong or refused PIN. */
@Composable
private fun PinDialog(title: String, confirmTwice: Boolean, onDismiss: () -> Unit, onPin: (String) -> Boolean) {
    val c = NetSentry.colors
    val haptics = rememberHaptics()
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<Int?>(null) }
    val valid = pin.length in PIN_MIN..PIN_MAX && (!confirmTwice || pin == again)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = NetSentry.type.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                PinField(pin, { pin = it; error = null }, stringResource(R.string.lock_pin_hint))
                if (confirmTwice) PinField(again, { again = it; error = null }, stringResource(R.string.lock_pin_again))
                error?.let { Text(stringResource(it), style = NetSentry.type.label, color = c.blocked) }
            }
        },
        confirmButton = {
            NetSentryButton(stringResource(R.string.wg_manual_save), {
                if (onPin(pin)) {
                    haptics.confirm()
                } else {
                    haptics.reject()
                    error = if (confirmTwice) R.string.lock_pin_bad else lockError()
                    pin = ""
                }
            }, enabled = valid)
        },
        dismissButton = { NetSentryButton(stringResource(R.string.settings_cancel), onDismiss, kind = ButtonKind.Text) },
        containerColor = c.surface,
    )
}

private fun lockError(): Int =
    if (PinLock.state.value.lockedUntil > System.currentTimeMillis()) R.string.lock_locked_out else R.string.lock_wrong

@Composable
private fun PinField(value: String, onChange: (String) -> Unit, hint: String) {
    val c = NetSentry.colors
    BasicTextField(
        value,
        { onChange(it.filter(Char::isDigit).take(PIN_MAX)) },
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(Radii.small))
            .background(c.surfaceVariant)
            .padding(horizontal = Spacing.l, vertical = Spacing.m),
        singleLine = true,
        textStyle = NetSentry.type.title.copy(color = c.text),
        cursorBrush = SolidColor(c.accentInk),
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        decorationBox = { field ->
            androidx.compose.foundation.layout.Box {
                if (value.isEmpty()) Text(hint, style = NetSentry.type.body, color = c.muted)
                field()
            }
        },
    )
}

private const val PIN_MIN = 4
private const val PIN_MAX = 12
