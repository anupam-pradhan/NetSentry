/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.premium

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.StringRes
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.GetBillingConfigParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Google Play purchases and the ad-country rule.
 *
 * Prices are never written in the app: Google Play returns each plan's price in the buyer's own
 * currency. In [AdCountries.CODES] the app is paid for by ads instead and every feature is free;
 * a plan there only removes the ads. Elsewhere a plan opens the Pro features.
 */
class Billing(context: Context, private val store: PremiumStore, private val forceCountry: String) : PurchasesUpdatedListener {
    data class Plan(
        val id: String,
        @StringRes val nameRes: Int,
        @StringRes val noteRes: Int,
        val price: String,
        internal val details: ProductDetails,
        internal val offerToken: String?,
        /** Free-trial length from the Play offer, or null when this offer has none. */
        val trialDays: Int? = null,
        /** For the yearly plan: the regular price split over 12 months, in the same currency. */
        val perMonth: String? = null,
        val subscription: Boolean = false,
    )

    data class State(val plans: List<Plan> = emptyList(), val loaded: Boolean = false, @StringRes val message: Int? = null)

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val current = MutableStateFlow(State())
    private val client: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    val state: StateFlow<State> = current.asStateFlow()

    /** Reads the Play country, the plans and what the user owns. Safe to call on every resume. */
    fun refresh() {
        if (forceCountry.isNotEmpty()) applyCountry(forceCountry)
        connected {
            if (forceCountry.isEmpty()) loadCountry()
            loadPlans()
            loadOwned()
        }
    }

    fun buy(activity: Activity, plan: Plan) {
        val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(plan.details)
        if (plan.offerToken != null) item.setOfferToken(plan.offerToken)
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item.build())).build()
        val result = client.launchBillingFlow(activity, params)
        if (result.responseCode != BillingResponseCode.OK) fail(result)
    }

    /** "I already bought Pro": asks Google Play again. */
    fun restore() {
        say(R.string.billing_checking)
        refresh()
    }

    fun clearMessage() = current.update { it.copy(message = null) }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingResponseCode.OK -> accept(purchases.orEmpty(), complete = false)
            BillingResponseCode.USER_CANCELED -> Unit
            BillingResponseCode.ITEM_ALREADY_OWNED -> loadOwned()
            else -> fail(result)
        }
    }

    private fun connected(then: () -> Unit) {
        if (client.isReady) {
            then()
            return
        }
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingResponseCode.OK) {
                    then()
                } else {
                    Log.w(TAG, "Billing setup: ${result.debugMessage}")
                    current.update { it.copy(loaded = true) }
                }
            }

            override fun onBillingServiceDisconnected() = Unit
        })
    }

    private fun loadCountry() {
        client.getBillingConfigAsync(GetBillingConfigParams.newBuilder().build()) { result, config ->
            if (result.responseCode == BillingResponseCode.OK && config != null) {
                applyCountry(config.countryCode)
            } else {
                Log.w(TAG, "Play country: ${result.debugMessage}")
            }
        }
    }

    private fun applyCountry(country: String) {
        val adRegion = AdCountries.isAdCountry(country)
        main.post { store.update { it.copy(adRegion = adRegion, countryKnown = true) } }
    }

    private fun loadPlans() {
        query(ProductType.INAPP, listOf(LIFETIME)) { once ->
            query(ProductType.SUBS, listOf(YEARLY, MONTHLY)) { subs ->
                val plans = (once + subs).mapNotNull(::toPlan).sortedBy { SHOW_ORDER.indexOf(it.id) }
                current.update { it.copy(plans = plans, loaded = true) }
            }
        }
    }

    private fun query(type: String, ids: List<String>, then: (List<ProductDetails>) -> Unit) {
        val products = ids.map { QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(type).build() }
        val params = QueryProductDetailsParams.newBuilder().setProductList(products).build()
        client.queryProductDetailsAsync(params) { result, found ->
            if (result.responseCode != BillingResponseCode.OK) Log.w(TAG, "Plans ($type): ${result.debugMessage}")
            then(if (result.responseCode == BillingResponseCode.OK) found.productDetailsList else emptyList())
        }
    }

    private fun toPlan(details: ProductDetails): Plan? {
        val (name, note) = PLAN_TEXT[details.productId] ?: return null
        if (details.productType == ProductType.INAPP) {
            val price = details.oneTimePurchaseOfferDetails?.formattedPrice ?: return null
            return Plan(details.productId, name, note, price, details, offerToken = null)
        }
        val offers = details.subscriptionOfferDetails.orEmpty()
        // Prefer the offer with a free trial (Play only returns offers this account may use).
        val offer = offers.firstOrNull { o -> o.pricingPhases.pricingPhaseList.any { it.priceAmountMicros == 0L } }
            ?: offers.firstOrNull() ?: return null
        val phases = offer.pricingPhases.pricingPhaseList
        // The last phase is the regular price; earlier phases are trials or intro prices.
        val regular = phases.lastOrNull() ?: return null
        val trial = phases.firstOrNull { it.priceAmountMicros == 0L }?.billingPeriod?.let(::periodDays)?.takeIf { it > 0 }
        val perMonth = if (details.productId == YEARLY) monthlyShare(regular.priceAmountMicros, regular.priceCurrencyCode) else null
        return Plan(details.productId, name, note, regular.formattedPrice, details, offer.offerToken, trial, perMonth, subscription = true)
    }

    private fun loadOwned() {
        val once = QueryPurchasesParams.newBuilder().setProductType(ProductType.INAPP).build()
        val subs = QueryPurchasesParams.newBuilder().setProductType(ProductType.SUBS).build()
        client.queryPurchasesAsync(once) { first, bought ->
            if (first.responseCode != BillingResponseCode.OK) return@queryPurchasesAsync
            client.queryPurchasesAsync(subs) { second, subscribed ->
                if (second.responseCode == BillingResponseCode.OK) accept(bought + subscribed, complete = true)
            }
        }
    }

    /**
     * [complete] is true for the full list from Google Play, which can also take Pro away
     * (a refund or an ended subscription); a fresh purchase can only add it.
     */
    private fun accept(purchases: List<Purchase>, complete: Boolean) {
        val mine = purchases.filter { purchase ->
            purchase.purchaseState == Purchase.PurchaseState.PURCHASED && purchase.products.any { it in PLAN_ORDER }
        }
        mine.filterNot { it.isAcknowledged }.forEach { purchase ->
            val params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
            client.acknowledgePurchase(params) { result ->
                if (result.responseCode != BillingResponseCode.OK) Log.w(TAG, "Acknowledge: ${result.debugMessage}")
            }
        }
        val pending = purchases.any { it.purchaseState == Purchase.PurchaseState.PENDING }
        val owned = mine.isNotEmpty()
        if (!complete) noteTrials(mine)
        if (!owned && !complete) {
            if (pending) say(R.string.billing_pending)
            return
        }
        main.post {
            // A plan that was active and is gone now (ended or refunded): offer a way back once.
            if (complete && store.value.pro && !owned) Growth.setFlag(Pro.LAPSED, true)
            if (owned) Growth.setFlag(Pro.LAPSED, false)
            store.update { it.copy(pro = owned) }
            if (owned && !complete) say(R.string.billing_thanks)
        }
    }

    /** A new subscription with a free trial: remember when the trial ends, for the reminder 2 days before. */
    private fun noteTrials(bought: List<Purchase>) {
        bought.forEach { purchase ->
            val plan = current.value.plans.firstOrNull { it.id in purchase.products } ?: return@forEach
            val days = plan.trialDays ?: return@forEach
            main.post { Notifications.trialStarted(appContext, purchase.purchaseTime + days * DAY_MS, plan.id) }
        }
    }

    private fun fail(result: BillingResult) {
        Log.w(TAG, "Billing: ${result.responseCode} ${result.debugMessage}")
        say(R.string.billing_failed)
    }

    private fun say(@StringRes message: Int) = current.update { it.copy(message = message) }

    companion object {
        private const val TAG = "NetSentryBilling"

        // Product ids to create in Play Console. Any that exist are offered; the rest are ignored.
        const val LIFETIME = "netsentry_pro_lifetime"
        const val YEARLY = "netsentry_pro_yearly"
        const val MONTHLY = "netsentry_pro_monthly"
        val PLAN_ORDER = listOf(LIFETIME, YEARLY, MONTHLY)

        /** On the plans screen Yearly leads, then Monthly, then the one-time Lifetime. */
        private val SHOW_ORDER = listOf(YEARLY, MONTHLY, LIFETIME)

        private val PLAN_TEXT = mapOf(
            LIFETIME to (R.string.plan_lifetime to R.string.plan_lifetime_note),
            YEARLY to (R.string.plan_yearly to R.string.plan_yearly_note),
            MONTHLY to (R.string.plan_monthly to R.string.plan_monthly_note),
        )
    }
}

/** Days in an ISO-8601 billing period such as P7D, P1W, P2W or P1M (a month counts as 30 days). */
internal fun periodDays(iso: String): Int {
    val m = Regex("""P(?:(\d+)Y)?(?:(\d+)M)?(?:(\d+)W)?(?:(\d+)D)?""").matchEntire(iso.trim()) ?: return 0
    fun n(i: Int) = m.groupValues[i].toIntOrNull() ?: 0
    return n(1) * DAYS_YEAR + n(2) * DAYS_MONTH + n(3) * DAYS_WEEK + n(4)
}

/** A yearly price shown per month, e.g. "≈ €2.50". Null when the currency is unknown. */
internal fun monthlyShare(yearMicros: Long, currency: String): String? = runCatching {
    java.text.NumberFormat.getCurrencyInstance().apply { this.currency = java.util.Currency.getInstance(currency) }
        .format(yearMicros / MICROS / MONTHS)
}.getOrNull()

private const val DAYS_YEAR = 365
private const val DAYS_MONTH = 30
private const val DAYS_WEEK = 7
private const val MICROS = 1_000_000.0
private const val MONTHS = 12
private const val DAY_MS = 86_400_000L
