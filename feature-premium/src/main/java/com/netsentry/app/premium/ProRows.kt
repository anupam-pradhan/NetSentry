/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.netsentry.app.design.NavRow
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.SwitchRow

/**
 * A switch for a Pro feature. Turning it off always works and a switch that is already on keeps
 * working; only turning it on while locked asks for Pro (the unlock dialog, which leads to plans).
 */
@Composable
fun ProSwitchRow(
    feature: Feature,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    @DrawableRes icon: Int? = null,
    hue: Color = NetSentry.colors.palette[3],
    enabled: Boolean = true,
) {
    val open = rememberProOpen(feature)
    SwitchRow(
        title,
        checked,
        { on -> if (on && !open) Pro.ask(feature) else onCheckedChange(on) },
        modifier,
        subtitle,
        icon,
        hue,
        enabled,
        extra = if (!open && !checked) ({ ProBadge() }) else null,
    )
}

/** A row that opens a Pro screen; while locked it shows the badge and asks for Pro instead. */
@Composable
fun ProNavRow(
    feature: Feature,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    @DrawableRes icon: Int? = null,
    hue: Color = NetSentry.colors.palette[3],
    /** True when the user already has something set up here: they can always open it to view or remove it. */
    hasContent: Boolean = false,
) {
    val open = rememberProOpen(feature)
    NavRow(
        title,
        { if (open || hasContent) onClick() else Pro.ask(feature) },
        modifier,
        subtitle,
        icon,
        hue,
        extra = if (!open) ({ ProBadge() }) else null,
    )
}

/** Runs [action] when [feature] is open, else asks for Pro. For "add" buttons on Pro screens. */
fun proOr(feature: Feature, action: () -> Unit) = Pro.runOrAsk(feature, action)
