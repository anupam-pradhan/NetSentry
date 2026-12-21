package com.netsentry.app

import android.app.Application
import android.os.Build
import com.netsentry.app.data.CrashLog
import com.netsentry.app.data.History
import com.netsentry.app.data.UsageStore
import com.netsentry.app.premium.AdConfig
import com.netsentry.app.premium.Pro
import com.netsentry.app.premium.Growth
import com.netsentry.app.rules.CountryRules
import com.netsentry.app.map.ipCountryNow
import com.netsentry.app.engine.Engine
import com.netsentry.app.engine.GameSession
import com.netsentry.app.engine.Notifier
import com.netsentry.app.rules.Rules
import com.netsentry.app.settings.UpdateCheck
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Process-wide startup: rules and the history writer run whether the UI or only the VPN is alive. */
class NetSentryApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Built-in Tor runs in its own ":tor" process; it needs none of this (and two history writers would clash).
        if (processName().endsWith(":tor")) return
        CrashLog.install(this)
        Rules.init(this)
        History.init(this)
        UsageStore.init(this)
        UpdateCheck.setEnabled(this, false) // Play builds update only through Google Play.
        // Pro plans and, in some countries, ads. NetSentry's own traffic skips its VPN, so these reach Google directly.
        Pro.init(this, AdConfig(BuildConfig.ADMOB_BANNER_ID, BuildConfig.ADMOB_REWARDED_ID, BuildConfig.FORCE_COUNTRY))
        // In-app updates and review: Play builds installed from Google Play only.
        Growth.init(this, BuildConfig.STORE == "play")
        // Block by country: the offline GeoIP database lives in :feature-map (never looked up online).
        CountryRules.resolver = { ip -> ipCountryNow(this, ip) }
        // The weekly digest may carry one short Pro line, once a month, where a plan is needed.
        Notifier.digestExtra = { ctx -> Pro.digestHint(ctx) }
        // Game mode's auto-end watcher survives a process restart; the widget redraws when protection flips.
        GameSession.resume(this)
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            Engine.running.collect { ProtectionWidget.refresh(this@NetSentryApp) }
        }
    }

    private fun processName(): String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        getProcessName()
    } else {
        runCatching { File("/proc/self/cmdline").readText().trimEnd('\u0000') }.getOrDefault("")
    }
}
