/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.netsentry.app.design.Art
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.Illustration
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.Spacing
import com.netsentry.app.design.UiPrefs
import kotlinx.coroutines.delay

/**
 * Android 13+: the first time protection comes on, say why notifications help (new apps, alerts,
 * limits) and only then ask. Shown once; "Not now" is final until Settings > Notifications.
 */
@Composable
internal fun NotificationPrimer(running: Boolean) {
    if (Build.VERSION.SDK_INT < 33) return
    val context = LocalContext.current
    var show by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { show = false }
    LaunchedEffect(running) {
        val granted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (running && !granted && !UiPrefs.flag(context, UiPrefs.NOTIF_PRIMER)) {
            delay(PRIMER_DELAY_MS) // let the shield settle first
            UiPrefs.setFlag(context, UiPrefs.NOTIF_PRIMER)
            show = true
        }
    }
    if (!show) return
    val c = NetSentry.colors
    AlertDialog(
        onDismissRequest = { show = false },
        icon = { Illustration(Art.Bell, Modifier.size(96.dp)) },
        title = { Text(stringResource(R.string.onb_notif_title), style = NetSentry.type.title, textAlign = TextAlign.Center) },
        text = { Text(stringResource(R.string.onb_notif_body), style = NetSentry.type.body, color = c.muted, textAlign = TextAlign.Center) },
        confirmButton = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                NetSentryButton(stringResource(R.string.onb_notif_action), { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }, Modifier.fillMaxWidth())
                NetSentryButton(stringResource(R.string.onb_not_now), { show = false }, Modifier.fillMaxWidth(), kind = ButtonKind.Text)
            }
        },
        containerColor = c.surface,
    )
}

private const val PRIMER_DELAY_MS = 1_200L
