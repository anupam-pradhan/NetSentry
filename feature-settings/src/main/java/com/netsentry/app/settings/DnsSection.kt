package com.netsentry.app.settings

import com.netsentry.app.design.pressClick
import androidx.compose.foundation.background
import com.netsentry.app.design.R as DesignR
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.Icon
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.Radii
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.NetSentrySwitch
import com.netsentry.app.rules.Dns
import com.netsentry.app.rules.Upstream
import com.netsentry.app.rules.isValidDohUrl

/** Upstream resolver, and stopping apps' own encrypted DNS. */
@Composable
internal fun ColumnScope.DnsSettings() {
    val c = NetSentry.colors
    val config by Dns.config.collectAsState()

    Text(stringResource(R.string.dns_upstream), style = NetSentry.type.body)
    Dropdown(
        Upstream.entries.map {
            stringResource(
                when (it) {
                    Upstream.Phone -> R.string.dns_upstream_phone
                    Upstream.Cloudflare -> R.string.dns_upstream_cloudflare
                    Upstream.Quad9 -> R.string.dns_upstream_quad9
                    Upstream.Custom -> R.string.dns_upstream_custom
                },
            )
        },
        config.upstream.ordinal,
        stringResource(R.string.dns_upstream),
        // Custom without a saved URL keeps using the phone's DNS until one is saved below.
        { Dns.setUpstream(Upstream.entries[it]) },
    )
    Text(
        stringResource(
            when (config.upstream) {
                Upstream.Phone -> R.string.dns_upstream_phone_note
                Upstream.Custom -> R.string.dns_upstream_custom_note
                else -> R.string.dns_upstream_doh_note
            },
        ),
        style = NetSentry.type.label,
        color = c.muted,
    )
    if (config.upstream == Upstream.Custom) CustomUrl(config.customUrl)

    HorizontalDivider(color = c.outline)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = Spacing.m)) {
            Text(stringResource(R.string.dns_bypass), style = NetSentry.type.body)
            Text(stringResource(R.string.dns_bypass_note), style = NetSentry.type.label, color = c.muted)
        }
        NetSentrySwitch(config.stopBypass, Dns::setStopBypass, contentDescription = stringResource(R.string.dns_bypass))
    }
}

@Composable
private fun CustomUrl(saved: String) {
    val c = NetSentry.colors
    var url by rememberSaveable(saved) { mutableStateOf(saved.ifEmpty { "https://" }) }
    val valid = isValidDohUrl(url.trim())
    BasicTextField(
        url,
        { url = it },
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radii.small))
            .background(c.surfaceVariant)
            .padding(horizontal = Spacing.l, vertical = Spacing.m),
        singleLine = true,
        textStyle = NetSentry.type.body.copy(color = c.text),
        cursorBrush = SolidColor(c.accentInk),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        decorationBox = { field ->
            Box {
                if (url.isEmpty()) Text(stringResource(R.string.dns_custom_hint), style = NetSentry.type.body, color = c.muted)
                field()
            }
        },
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Text(
            stringResource(
                when {
                    saved.isNotEmpty() && saved == url.trim() -> R.string.dns_custom_in_use
                    valid -> R.string.dns_custom_ready
                    else -> R.string.dns_custom_invalid
                },
            ),
            Modifier.weight(1f),
            style = NetSentry.type.label,
            color = if (valid) c.muted else c.blocked,
        )
        NetSentryButton(
            stringResource(R.string.dns_custom_save),
            { Dns.setUpstream(Upstream.Custom, url.trim()) },
            kind = ButtonKind.Tonal,
            enabled = valid && url.trim() != saved,
        )
    }
}

/** The current choice in a field; tap to open the list of options under it. */
@Composable
private fun Dropdown(options: List<String>, selected: Int, label: String, onSelect: (Int) -> Unit) {
    val c = NetSentry.colors
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(Radii.small))
                .background(c.surfaceVariant)
                .pressClick(role = Role.DropdownList) { open = true }
                .semantics { contentDescription = label }
                .padding(horizontal = Spacing.l),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(options[selected], Modifier.weight(1f), style = NetSentry.type.body)
            Icon(
                painterResource(DesignR.drawable.ph_caret_right),
                null,
                Modifier.size(16.dp).graphicsLayer { rotationZ = if (open) 270f else 90f },
                tint = c.muted,
            )
        }
        DropdownMenu(open, { open = false }, containerColor = c.surface) {
            options.forEachIndexed { i, option ->
                DropdownMenuItem(
                    text = { Text(option, style = NetSentry.type.body, color = if (i == selected) c.accentInk else c.text) },
                    onClick = {
                        open = false
                        onSelect(i)
                    },
                )
            }
        }
    }
}
