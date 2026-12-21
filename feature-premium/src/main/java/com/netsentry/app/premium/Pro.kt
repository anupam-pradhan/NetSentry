/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import android.app.Application
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Ad unit ids and the test country, handed over from the app's build config. */
data class AdConfig(val bannerId: String, val rewardedId: String, val forceCountry: String = "")

/**
 * The app-wide Pro pieces: purchases, ads, their saved state, and the requests to show the unlock
 * dialog or the plans. Created once in the Application; the screens only call [isOpen], [ask] and
 * [openPlans], and the shell shows [ProOverlays].
 */
object Pro {
    lateinit var store: PremiumStore
        private set
    lateinit var billing: Billing
        private set
    lateinit var ads: Ads
        private set
    lateinit var config: AdConfig
        private set

    private val asking = MutableStateFlow<Feature?>(null)
    private val plans = MutableStateFlow(false)

    /** The feature whose unlock dialog is showing, if any. */
    val prompt: StateFlow<Feature?> = asking.asStateFlow()

    /** True while the full Pro screen is showing (banners hide then). */
    val plansOpen: StateFlow<Boolean> = plans.asStateFlow()

    val ready: Boolean get() = ::store.isInitialized

    fun init(app: Application, adConfig: AdConfig) {
        if (ready) return
        config = adConfig
        store = PremiumStore(app)
        billing = Billing(app, store, adConfig.forceCountry)
        ads = Ads(app, store, adConfig.rewardedId)
        billing.refresh()
    }

    /** True when [feature] may be used right now. Everything counts as open before [init] (previews). */
    fun isOpen(feature: Feature, now: Long = System.currentTimeMillis()): Boolean =
        !ready || store.value.has(feature.key, now)

    /** Runs [action] when [feature] is open, otherwise offers to unlock it. */
    fun runOrAsk(feature: Feature, action: () -> Unit) {
        if (isOpen(feature)) action() else ask(feature)
    }

    /** Shows the unlock dialog for [feature] (an ad in ad countries, the plans everywhere). */
    fun ask(feature: Feature) {
        if (!isOpen(feature)) asking.value = feature
    }

    fun dismissPrompt() {
        asking.value = null
    }

    fun openPlans() {
        asking.value = null
        plans.value = true
    }

    fun closePlans() {
        plans.value = false
    }
}
