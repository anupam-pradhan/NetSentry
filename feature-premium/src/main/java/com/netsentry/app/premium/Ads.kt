/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.premium

import android.app.Activity
import android.app.Application
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.netsentry.app.design.NetSentry
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Starts the ad SDK only for people who actually see ads (ad countries, no paid plan).
 * Banners appear on the main tabs only: never on onboarding, the VPN permission step or the Pro screen. Nothing loads until Google's
 * consent step says ads may be requested. Call everything here from the main thread.
 */
class Ads(private val app: Application, private val store: PremiumStore, private val rewardedId: String) {
    /** How a rewarded ad ended. [GIFT] means none could be shown, so the user gets the reward anyway. */
    enum class Reward { EARNED, GIFT, CLOSED }

    private val started = MutableStateFlow(false)
    private val choices = MutableStateFlow(false)
    private val rewardedLoaded = MutableStateFlow(false)
    private var starting = false
    private var loadingRewarded = false
    private var rewarded: RewardedAd? = null

    /** True once banners may be shown. */
    val ready: StateFlow<Boolean> = started.asStateFlow()

    /** True when the user must be able to reopen the ad privacy choices (for example in Europe). */
    val privacyChoices: StateFlow<Boolean> = choices.asStateFlow()

    fun prepare(activity: Activity) {
        if (!store.value.showAds || starting) return
        starting = true
        val consent = UserMessagingPlatform.getConsentInformation(activity)
        consent.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error ->
                    if (error != null) Log.w(TAG, "Consent form: ${error.message}")
                    onConsent(consent)
                }
            },
            { error ->
                Log.w(TAG, "Consent update: ${error.message}")
                onConsent(consent)
            },
        )
    }

    fun showPrivacyChoices(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
            if (error != null) Log.w(TAG, "Privacy choices: ${error.message}")
        }
    }

    /** Gets the next rewarded ad ready in the background. */
    fun loadRewarded() {
        if (!started.value || loadingRewarded || rewarded != null) return
        loadingRewarded = true
        RewardedAd.load(
            app,
            rewardedId,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    loadingRewarded = false
                    rewarded = ad
                    rewardedLoaded.value = true
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    loadingRewarded = false
                    Log.w(TAG, "No rewarded ad available: ${error.message}")
                }
            },
        )
    }

    /**
     * Waits a short while for a rewarded ad and plays it. Nobody is left stuck: when no ad is on
     * offer, or it cannot play, the answer is [Reward.GIFT].
     */
    suspend fun reward(activity: Activity): Reward {
        withTimeoutOrNull(WAIT_MS) {
            started.first { it }
            loadRewarded()
            rewardedLoaded.first { it }
        }
        val ad = rewarded ?: return Reward.GIFT
        rewarded = null
        rewardedLoaded.value = false
        return suspendCancellableCoroutine { waiting ->
            var result = Reward.CLOSED
            fun finish() {
                if (waiting.isActive) waiting.resume(result)
                loadRewarded()
            }
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() = finish()

                override fun onAdFailedToShowFullScreenContent(error: AdError) {
                    Log.w(TAG, "The rewarded ad could not play: ${error.message}")
                    result = Reward.GIFT
                    finish()
                }
            }
            ad.show(activity) { result = Reward.EARNED }
        }
    }

    private fun onConsent(consent: ConsentInformation) {
        choices.value = consent.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        if (!consent.canRequestAds() || started.value) return
        // The owner's own phones always get test ads, so a release build can't earn invalid clicks.
        MobileAds.setRequestConfiguration(RequestConfiguration.Builder().setTestDeviceIds(OWNER_TEST_DEVICES).build())
        MobileAds.initialize(app) {
            started.value = true
            loadRewarded()
        }
    }

    private companion object {
        /** Hashed AdMob device ids (from logcat) of the owner's test phones. */
        val OWNER_TEST_DEVICES = listOf(
            "319141DCA4494FE90984B0A763D182FF", // owner phone, debug key
            "163802218049064A600F50056BA6DEB6", // owner phone, upload key
            "8D922F343F363B56C15DAB445CDE3C20", // owner phone, upload key (second id seen)
        )
        const val TAG = "NetSentryAds"

        /** How long to wait for an ad before giving the reward anyway. */
        const val WAIT_MS = 8_000L
    }
}

/** One standard banner; [unitId] comes from the build. */
@Composable
fun AdBanner(unitId: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val banner = remember {
        AdView(context).apply {
            setAdSize(AdSize.BANNER)
            adUnitId = unitId
            loadAd(AdRequest.Builder().build())
        }
    }
    DisposableEffect(banner) {
        onDispose { banner.destroy() }
    }
    Box(modifier.fillMaxWidth().height(52.dp).background(NetSentry.colors.surface), contentAlignment = Alignment.Center) {
        AndroidView(factory = { banner })
    }
}
