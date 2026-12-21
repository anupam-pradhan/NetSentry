package com.netsentry.app.design

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * NetSentry's one vocabulary of touch feel, so the same kind of action always feels the same.
 * Goes through [View.performHapticFeedback], which honours the system "Touch feedback" setting.
 * Never used on scroll. Newer constants fall back to the closest older one.
 */
@Stable
class Haptics internal constructor(private val view: View) {
    /** Protection on, allow, save: a firm positive. */
    fun confirm() = perform(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)

    /** Protection off, block, delete: a short double buzz. */
    fun reject() = perform(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)

    /** A switch flipping on or off. */
    fun toggle(on: Boolean) = perform(
        when {
            Build.VERSION.SDK_INT >= 34 -> if (on) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
            on -> HapticFeedbackConstants.CLOCK_TICK
            else -> HapticFeedbackConstants.KEYBOARD_TAP
        },
    )

    /** Segmented controls, tabs, sliders, pager steps. */
    fun tick() = perform(if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK)

    /** An ordinary button press. */
    fun tap() = perform(HapticFeedbackConstants.CONTEXT_CLICK)

    /** Long-press menus. */
    fun longPress() = perform(HapticFeedbackConstants.LONG_PRESS)

    private fun perform(constant: Int) {
        view.performHapticFeedback(constant)
    }
}

/** The [Haptics] for this screen. Cheap: remembered per view. */
@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    return remember(view) { Haptics(view) }
}
