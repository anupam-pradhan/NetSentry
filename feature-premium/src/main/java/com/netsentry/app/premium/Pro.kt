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
    private val offering = MutableStateFlow<OfferKind?>(null)

    /** The feature whose unlock dialog is showing, if any. */
    val prompt: StateFlow<Feature?> = asking.asStateFlow()

    /** True while the full Pro screen is showing (banners hide then). */
    val plansOpen: StateFlow<Boolean> = plans.asStateFlow()

    /** The soft offer showing now, if any. */
    val offer: StateFlow<OfferKind?> = offering.asStateFlow()

    val ready: Boolean get() = ::store.isInitialized

    fun init(app: Application, adConfig: AdConfig) {
        if (ready) return
        config = adConfig
        store = PremiumStore(app)
        billing = Billing(app, store, adConfig.forceCountry)
        ads = Ads(app, store, adConfig.rewardedId)
        billing.refresh()
    }

    /** True when [feature] may be used. Everything counts as open before [init] (previews). */
    fun isOpen(feature: Feature): Boolean = !ready || store.value.has(feature.key)

    /** Runs [action] when [feature] is open, otherwise offers to unlock it. */
    fun runOrAsk(feature: Feature, action: () -> Unit) {
        if (isOpen(feature)) action() else ask(feature)
    }

    /** Shows the "part of Pro" dialog for [feature], which leads to the plans. */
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
        Growth.hush() // no review ask right after a paywall
    }

    /**
     * Call at a value moment (protection on and the first 50 blocked connections). Shows one
     * dismissible offer, once ever, only where a plan is needed: never in ad countries, never before
     * Google Play has told us the country, never to Pro owners, and at most one offer a week.
     */
    fun offerAfterValue() {
        if (!ready || store.offerShown || !Growth.canOffer()) return
        val s = store.value
        if (!s.countryKnown || s.allOpen) return
        store.offerShown = true
        show(OfferKind.Value)
    }

    /**
     * Call on app start: the "remove ads" offer once after 14 days of use in ad countries, or the
     * way-back offer once after a plan lapsed. Both obey the one-a-week limit.
     */
    fun offerOnStart() {
        if (!ready || !Growth.canOffer()) return
        val s = store.value
        when {
            s.pro -> Unit
            Growth.flag(LAPSED) && Growth.once(WIN_BACK_SHOWN) -> show(OfferKind.WinBack)
            s.showAds && Growth.daysOfUse() >= REMOVE_ADS_DAYS && Growth.once(REMOVE_ADS_SHOWN) -> show(OfferKind.RemoveAds)
        }
    }

    private fun show(kind: OfferKind) {
        Growth.markOffer()
        offering.value = kind
    }

    fun dismissOffer() {
        offering.value = null
    }

    /** The weekly digest's optional Pro line (see Notifier.digestExtra). */
    fun digestHint(context: android.content.Context): String? = Notifications.digestHint(context)

    /** Google Play's own subscription page for this app (cancel, change card, see renewal). */
    fun subscriptionsUrl(sku: String?): String =
        "https://play.google.com/store/account/subscriptions?package=$PACKAGE" + (sku?.let { "&sku=$it" } ?: "")

    private const val PACKAGE = "com.netsentryfirewall.app"
    internal const val LAPSED = "plan_lapsed"
    private const val WIN_BACK_SHOWN = "win_back_shown"
    private const val REMOVE_ADS_SHOWN = "remove_ads_shown"
    private const val REMOVE_ADS_DAYS = 14
}

/** Which soft offer is showing: after a first value moment, ad removal (ad countries), or way back after a lapse. */
enum class OfferKind { Value, RemoveAds, WinBack }
