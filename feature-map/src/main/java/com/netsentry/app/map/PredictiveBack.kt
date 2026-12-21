package com.netsentry.app.map

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.netsentry.app.design.BackProgress
import kotlin.coroutines.cancellation.CancellationException

/**
 * Same as feature-premium's PredictiveBack (this module doesn't depend on it): tracks the back
 * gesture for `Modifier.backPreview`, runs [onBack] on release, resets on cancel.
 */
@Composable
internal fun rememberPredictiveBack(enabled: Boolean, onBack: () -> Unit): BackProgress {
    val progress = remember { BackProgress() }
    PredictiveBackHandler(enabled) { events ->
        try {
            events.collect {
                progress.fromStart = it.swipeEdge == BackEventCompat.EDGE_LEFT
                progress.value = it.progress
            }
            onBack()
            progress.value = 0f
        } catch (e: CancellationException) {
            progress.value = 0f
            throw e
        }
    }
    return progress
}
