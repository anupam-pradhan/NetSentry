package com.netsentry.app.premium

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.netsentry.app.design.BackProgress
import kotlin.coroutines.cancellation.CancellationException

/**
 * Back that follows the finger: while the system back gesture is in progress the returned
 * [BackProgress] tracks it (pair with `Modifier.backPreview`), on release [onBack] runs, on cancel it
 * springs back to 0. Lives here because core-design has no activity dependency; every screen module
 * already depends on this one.
 */
@Composable
fun PredictiveBack(enabled: Boolean = true, onBack: () -> Unit): BackProgress {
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
