/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.netsentry.app.design.ButtonKind
import com.netsentry.app.design.Motion
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryButton
import com.netsentry.app.design.Radii
import com.netsentry.app.design.Spacing

/**
 * Put once in the main shell (never on onboarding or during VPN consent): checks Google Play for an
 * update on every resume, and offers the start-of-day offers (remove ads, way back) once.
 */
@Composable
fun PlayUpdatesEffect() {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        // Declined or cancelled: leave the user alone for 3 days.
        if (result.resultCode != Activity.RESULT_OK) Growth.snoozeUpdate()
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) context.findActivity()?.let { Growth.checkUpdate(it, launcher) }
        }
        owner.lifecycle.addObserver(observer)
        Pro.offerOnStart()
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
}

/** "Update ready · Restart · Later": small, above the tab bar, never blocking anything. */
@Composable
fun UpdateBanner(modifier: Modifier = Modifier) {
    val c = NetSentry.colors
    val ready by Growth.updateReady.collectAsState()
    val reduce = NetSentry.reduceMotion
    AnimatedVisibility(
        ready,
        modifier,
        enter = if (reduce) fadeIn(Motion.emphasized(0)) else slideInVertically(Motion.emphasized(Motion.LONG)) { it } + fadeIn(Motion.emphasized(Motion.LONG)),
        exit = if (reduce) fadeOut(Motion.emphasized(0)) else slideOutVertically(Motion.emphasized(Motion.MEDIUM)) { it } + fadeOut(Motion.emphasized(Motion.MEDIUM)),
    ) {
        val shape = RoundedCornerShape(Radii.medium)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.l, vertical = Spacing.xs)
                .clip(shape)
                .background(c.surface)
                .border(1.dp, c.accentInk.copy(alpha = 0.45f), shape)
                .heightIn(min = 52.dp)
                .padding(start = Spacing.l, end = Spacing.xs)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(stringResource(R.string.update_ready), Modifier.weight(1f), style = NetSentry.type.body)
            NetSentryButton(stringResource(R.string.update_later), { Growth.snoozeUpdate() }, kind = ButtonKind.Text)
            NetSentryButton(stringResource(R.string.update_restart), Growth::completeUpdate, kind = ButtonKind.Tonal)
        }
    }
}
