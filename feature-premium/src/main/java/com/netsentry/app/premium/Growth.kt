/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import com.google.android.play.core.review.ReviewManagerFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Google Play glue that is not about plans: in-app updates, in-app review, and the shared limits for
 * every offer (one a week, quiet after a paywall, an error or a support mail). Play builds installed
 * from Google Play only; the GitHub build never touches Play Core.
 */
object Growth {
    private lateinit var app: Application
    private var playBuild = false
    private var updates: AppUpdateManager? = null
    private val ready = MutableStateFlow(false)

    /** A flexible update has downloaded: show "Update ready, Restart". */
    val updateReady: StateFlow<Boolean> = ready.asStateFlow()

    fun init(application: Application, isPlayBuild: Boolean) {
        app = application
        playBuild = isPlayBuild
        val p = prefs()
        if (p.getLong(FIRST_OPEN, 0L) == 0L) p.edit().putLong(FIRST_OPEN, System.currentTimeMillis()).apply()
        Notifications.scheduleTrialReminder(application)
    }

    private val started get() = ::app.isInitialized

    private fun prefs() = app.getSharedPreferences("netsentry_growth", Context.MODE_PRIVATE)

    /** Whole days since NetSentry was first opened. */
    fun daysOfUse(now: Long = System.currentTimeMillis()): Long =
        if (!started) 0 else (now - prefs().getLong(FIRST_OPEN, now)) / DAY_MS

    /** Installed by Google Play (not sideloaded), so Play Core can update and review it. */
    private fun fromPlay(context: Context): Boolean = runCatching {
        val pm = context.packageManager
        val installer = if (Build.VERSION.SDK_INT >= 30) {
            pm.getInstallSourceInfo(context.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            pm.getInstallerPackageName(context.packageName)
        }
        installer == PLAY_STORE
    }.getOrDefault(false)

    private fun playCoreAllowed(context: Context) = started && playBuild && fromPlay(context)

    // ---- Offer limits -------------------------------------------------------------------------

    /** True when no offer of any kind showed in the last 7 days and nothing asked for quiet. */
    fun canOffer(now: Long = System.currentTimeMillis()): Boolean =
        started && now - prefs().getLong(LAST_OFFER, 0L) >= WEEK_MS && now >= prefs().getLong(QUIET_UNTIL, 0L)

    fun markOffer(now: Long = System.currentTimeMillis()) {
        if (started) prefs().edit().putLong(LAST_OFFER, now).apply()
    }

    /** After a paywall, an error or a support mail: no review ask and no offer for a day. */
    fun hush(now: Long = System.currentTimeMillis()) {
        if (started) prefs().edit().putLong(QUIET_UNTIL, now + DAY_MS).apply()
    }

    fun once(key: String): Boolean {
        if (!started) return false
        val p = prefs()
        if (p.getBoolean(key, false)) return false
        p.edit().putBoolean(key, true).apply()
        return true
    }

    fun flag(key: String): Boolean = started && prefs().getBoolean(key, false)

    fun setFlag(key: String, value: Boolean) {
        if (started) prefs().edit().putBoolean(key, value).apply()
    }

    fun long(key: String): Long = if (started) prefs().getLong(key, 0L) else 0L

    fun putLong(key: String, value: Long) {
        if (started) prefs().edit().putLong(key, value).apply()
    }

    // ---- In-app review ------------------------------------------------------------------------

    /**
     * Asks Google Play for the review card at a good moment: never in the first 3 days, at most once
     * in 90 days, never right after a paywall, an error or a support mail. Play may still show nothing.
     * Returns true when the card was requested.
     */
    fun maybeReview(activity: Activity, now: Long = System.currentTimeMillis()): Boolean {
        if (!playCoreAllowed(activity)) return false
        val p = prefs()
        if (daysOfUse(now) < REVIEW_MIN_DAYS) return false
        if (now - p.getLong(LAST_REVIEW, 0L) < REVIEW_GAP_MS || now < p.getLong(QUIET_UNTIL, 0L)) return false
        p.edit().putLong(LAST_REVIEW, now).apply()
        launchReview(activity) {}
        return true
    }

    /** "Rate NetSentry" in Help: the review card when Play allows it, else the Play listing. */
    fun rateNow(context: Context) {
        val activity = context.findActivity()
        if (activity == null || !playCoreAllowed(context)) {
            openListing(context)
            return
        }
        launchReview(activity) { ok -> if (!ok) openListing(context) }
    }

    private fun launchReview(activity: Activity, done: (Boolean) -> Unit) {
        val manager = ReviewManagerFactory.create(activity)
        manager.requestReviewFlow().addOnCompleteListener { request ->
            if (request.isSuccessful) {
                manager.launchReviewFlow(activity, request.result).addOnCompleteListener { done(true) }
            } else {
                Log.w(TAG, "Review flow unavailable")
                done(false)
            }
        }
    }

    private fun openListing(context: Context) {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(market) }.onFailure { runCatching { context.startActivity(web) } }
    }

    // ---- In-app updates -----------------------------------------------------------------------

    private val listener = InstallStateUpdatedListener { state ->
        if (state.installStatus() == InstallStatus.DOWNLOADED) ready.value = true
    }

    /**
     * On resume: a downloaded update shows the banner; an available one starts a flexible download
     * (immediate only for update priority 4+), unless the user snoozed it in the last 3 days.
     */
    fun checkUpdate(activity: Activity, launcher: ActivityResultLauncher<IntentSenderRequest>, now: Long = System.currentTimeMillis()) {
        if (!playCoreAllowed(activity)) return
        val manager = updates ?: AppUpdateManagerFactory.create(activity.applicationContext).also {
            it.registerListener(listener)
            updates = it
        }
        manager.appUpdateInfo.addOnSuccessListener { info ->
            if (info.installStatus() == InstallStatus.DOWNLOADED) {
                ready.value = true
                return@addOnSuccessListener
            }
            val urgent = info.updatePriority() >= URGENT_PRIORITY
            when {
                info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS ->
                    start(manager, info, AppUpdateType.IMMEDIATE, launcher)
                info.updateAvailability() != UpdateAvailability.UPDATE_AVAILABLE -> Unit
                urgent && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) -> start(manager, info, AppUpdateType.IMMEDIATE, launcher)
                now < prefs().getLong(UPDATE_SNOOZE, 0L) -> Unit
                info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> start(manager, info, AppUpdateType.FLEXIBLE, launcher)
            }
        }
    }

    private fun start(manager: AppUpdateManager, info: AppUpdateInfo, type: Int, launcher: ActivityResultLauncher<IntentSenderRequest>) {
        runCatching { manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.newBuilder(type).build()) }
            .onFailure { Log.w(TAG, "Update flow: ${it.message}") }
    }

    /** "Restart": installs the downloaded update (the app restarts). */
    fun completeUpdate() {
        updates?.completeUpdate()
    }

    /** "Later" on the banner or a declined download: quiet for 3 days. */
    fun snoozeUpdate(now: Long = System.currentTimeMillis()) {
        ready.value = false
        if (started) prefs().edit().putLong(UPDATE_SNOOZE, now + UPDATE_SNOOZE_MS).apply()
    }

    private const val TAG = "NetSentryGrowth"
    private const val PLAY_STORE = "com.android.vending"
    private const val FIRST_OPEN = "first_open"
    private const val LAST_OFFER = "last_offer"
    private const val QUIET_UNTIL = "quiet_until"
    private const val LAST_REVIEW = "last_review"
    private const val UPDATE_SNOOZE = "update_snooze"
    private const val DAY_MS = 86_400_000L
    private const val WEEK_MS = 7 * DAY_MS
    private const val REVIEW_MIN_DAYS = 3
    private const val REVIEW_GAP_MS = 90 * DAY_MS
    private const val UPDATE_SNOOZE_MS = 3 * DAY_MS
    private const val URGENT_PRIORITY = 4
}
