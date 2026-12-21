/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.Spacing
import kotlinx.coroutines.launch

/**
 * Asks to open [feature]: in ad countries with one rewarded ad for 24 hours, everywhere with a plan.
 * The dialog closes itself once the feature is open, so the user can tap the control again.
 */
@Composable
internal fun UnlockDialog(feature: Feature, onDismiss: () -> Unit, onShowPlans: () -> Unit) {
    val c = NetSentry.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = rememberPremiumState()
    var waiting by remember { mutableStateOf(false) }
    val name = stringResource(feature.title)
    val ads = state.showAds

    AlertDialog(
        onDismissRequest = { if (!waiting) onDismiss() },
        icon = { Icon(painterResource(LockIcon), null, tint = c.accentInk) },
        title = { Text(stringResource(R.string.unlock_title, name), style = NetSentry.type.title) },
        text = {
            Text(
                stringResource(if (ads) R.string.unlock_body_ads else R.string.unlock_body_plans, name),
                style = NetSentry.type.body,
                color = c.muted,
            )
        },
        confirmButton = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                if (ads) {
                    NetSentryButton(
                        stringResource(if (waiting) R.string.unlock_loading else R.string.unlock_watch),
                        {
                            val activity = context.findActivity() ?: return@NetSentryButton
                            waiting = true
                            scope.launch {
                                val result = Pro.ads.reward(activity)
                                waiting = false
                                if (result == Ads.Reward.CLOSED) {
                                    Toast.makeText(context, R.string.unlock_closed, Toast.LENGTH_LONG).show()
                                    return@launch
                                }
                                Pro.store.update { it.withUnlock(feature.key, System.currentTimeMillis()) }
                                val note = if (result == Ads.Reward.GIFT) R.string.unlock_gift else R.string.unlock_done
                                Toast.makeText(context, context.getString(note, name), Toast.LENGTH_LONG).show()
                                onDismiss()
                            }
                        },
                        Modifier.fillMaxWidth(),
                        enabled = !waiting,
                    )
                }
                NetSentryButton(
                    stringResource(R.string.unlock_plans),
                    onShowPlans,
                    Modifier.fillMaxWidth(),
                    kind = if (ads) ButtonKind.Text else ButtonKind.Primary,
                    enabled = !waiting,
                )
                if (!ads) {
                    NetSentryButton(stringResource(R.string.unlock_not_now), onDismiss, Modifier.fillMaxWidth(), kind = ButtonKind.Text)
                }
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
