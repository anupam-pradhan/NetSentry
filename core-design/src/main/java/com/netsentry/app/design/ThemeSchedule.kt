/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.design

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar

/**
 * Dark from [startMinute] to [endMinute] (minutes after midnight); end <= start runs overnight.
 * "Dark at sunset" is left out on purpose: sunset needs the phone's location, and NetSentry asks for none for this.
 */
data class DarkHours(val startMinute: Int = DEFAULT_START, val endMinute: Int = DEFAULT_END) {
    fun isDark(minuteOfDay: Int): Boolean = when {
        startMinute == endMinute -> false
        startMinute < endMinute -> minuteOfDay in startMinute until endMinute
        else -> minuteOfDay >= startMinute || minuteOfDay < endMinute
    }

    companion object {
        const val DEFAULT_START = 21 * 60
        const val DEFAULT_END = 7 * 60
    }
}

/** The Scheduled theme's hours, kept with the other UI-only choices. */
object ThemeSchedule {
    private const val KEY_START = "theme_dark_start"
    private const val KEY_END = "theme_dark_end"
    private val state = MutableStateFlow(DarkHours())
    @Volatile private var loaded = false

    fun hours(context: Context): StateFlow<DarkHours> {
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val p = prefs(context)
                    state.value = DarkHours(p.getInt(KEY_START, DarkHours.DEFAULT_START), p.getInt(KEY_END, DarkHours.DEFAULT_END))
                    loaded = true
                }
            }
        }
        return state.asStateFlow()
    }

    fun set(context: Context, hours: DarkHours) {
        val clean = DarkHours(hours.startMinute.coerceIn(0, DAY_MINUTES - 1), hours.endMinute.coerceIn(0, DAY_MINUTES - 1))
        state.value = clean
        loaded = true
        prefs(context).edit().putInt(KEY_START, clean.startMinute).putInt(KEY_END, clean.endMinute).apply()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("netsentry_ui", Context.MODE_PRIVATE)
}

/** True while the scheduled dark hours are on; rechecks at each minute boundary (only while in use). */
@Composable
fun rememberScheduledDark(): Boolean {
    val context = LocalContext.current
    val hours by ThemeSchedule.hours(context).collectAsState()
    val dark by produceState(hours.isDark(minuteNow()), hours) {
        while (true) {
            value = hours.isDark(minuteNow())
            delay(MINUTE_MS - System.currentTimeMillis() % MINUTE_MS)
        }
    }
    return dark
}

/** "21:00" in the phone's 12/24-hour style. */
fun formatMinuteOfDay(context: Context, minute: Int): String {
    val c = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, minute / 60)
        set(Calendar.MINUTE, minute % 60)
    }
    return android.text.format.DateFormat.getTimeFormat(context).format(c.time)
}

private fun minuteNow(): Int = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

private const val DAY_MINUTES = 24 * 60
private const val MINUTE_MS = 60_000L
