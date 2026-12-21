/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import com.netsentry.app.design.Art
import com.netsentry.app.design.Illustration
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.Spacing

/**
 * Says [feature] is part of NetSentry Pro and leads to the plans. Only paying countries see it: in ad
 * countries every feature is already open.
 */
@Composable
internal fun UnlockDialog(feature: Feature, onDismiss: () -> Unit, onShowPlans: () -> Unit) {
    val c = NetSentry.colors
    val name = stringResource(feature.title)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Illustration(Art.Lock, Modifier.size(88.dp)) },
        title = { Text(stringResource(R.string.unlock_title, name), style = NetSentry.type.title) },
        text = { Text(stringResource(R.string.unlock_body_plans, name), style = NetSentry.type.body, color = c.muted) },
        confirmButton = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                NetSentryButton(stringResource(R.string.unlock_plans), onShowPlans, Modifier.fillMaxWidth())
                NetSentryButton(stringResource(R.string.unlock_not_now), onDismiss, Modifier.fillMaxWidth(), kind = ButtonKind.Text)
            }
        },
        containerColor = c.surface,
    )
}

/** The Activity behind a Compose context (it may be wrapped by a theme). */
internal fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
