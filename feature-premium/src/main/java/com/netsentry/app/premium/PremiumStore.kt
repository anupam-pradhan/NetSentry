/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Keeps [PremiumState] in the app's private preferences. Call [update] from the main thread. */
class PremiumStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("netsentry_pro", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(read())

    val flow: StateFlow<PremiumState> = current.asStateFlow()
    val value: PremiumState get() = current.value

    fun update(change: (PremiumState) -> PremiumState) {
        current.update(change)
        write(current.value)
    }

    private fun read() = PremiumState(
        pro = prefs.getBoolean("pro", false),
        adRegion = prefs.getBoolean("ad_region", false),
        adFreeUntil = prefs.getLong("ad_free_until", 0L),
        adPassCount = prefs.getInt("ad_pass_count", 0).coerceIn(0, PremiumState.AD_PASS_ADS),
        adPassDay = prefs.getLong("ad_pass_day", 0L),
        countryKnown = prefs.getBoolean("country_known", false),
    )

    /** The one soft Pro offer after the first value moment; never shown twice. */
    var offerShown: Boolean
        get() = prefs.getBoolean("offer_shown", false)
        set(value) = prefs.edit().putBoolean("offer_shown", value).apply()

    private fun write(state: PremiumState) {
        prefs.edit()
            .putBoolean("pro", state.pro)
            .putBoolean("ad_region", state.adRegion)
            .putLong("ad_free_until", state.adFreeUntil)
            .putInt("ad_pass_count", state.adPassCount)
            .putLong("ad_pass_day", state.adPassDay)
            .putBoolean("country_known", state.countryKnown)
            .apply()
    }
}
