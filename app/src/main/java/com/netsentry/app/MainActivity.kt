package com.netsentry.app

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import com.netsentry.app.design.Motion
import com.netsentry.app.design.ThemeMode
import com.netsentry.app.design.NetSentry
import com.netsentry.app.design.NetSentryTheme
import com.netsentry.app.design.rememberScheduledDark
import com.netsentry.app.dashboard.PrivacyCardRequest
import com.netsentry.app.data.History
import com.netsentry.app.engine.Notifier
import com.netsentry.app.premium.Growth
import com.netsentry.app.rules.Rules

class MainActivity : ComponentActivity() {

    // History's screen queries run only while NetSentry is on screen (see History.screenStarted).
    override fun onStart() {
        super.onStart()
        History.screenStarted()
    }

    override fun onStop() {
        History.screenStopped()
        ProtectionWidget.refresh(this) // today's count is fresh when the home screen shows again
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        reviewIfFromDigest(intent)
    }

    /** Opening the weekly digest is a good moment for a review ask (Growth applies every limit). */
    private fun reviewIfFromDigest(intent: Intent?) {
        if (intent?.getStringExtra(Notifier.EXTRA_FROM) != Notifier.FROM_DIGEST) return
        intent.removeExtra(Notifier.EXTRA_FROM) // once per tap, not again on rotation
        PrivacyCardRequest.open() // Home offers the shareable weekly card
        window.decorView.postDelayed({ if (!isFinishing) Growth.maybeReview(this) }, DIGEST_REVIEW_DELAY_MS)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) reviewIfFromDigest(intent)
        // Android 12+: drop the system splash at once; SplashIntro continues from the same mark.
        if (Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { it.remove() }
        val coldStart = savedInstanceState == null
        enableEdgeToEdge()
        preferHighestRefreshRate()
        Rules.init(this)
        // ponytail: one boolean in SharedPreferences; DataStore arrives with real settings in M7.
        val prefs = getSharedPreferences("netsentry", MODE_PRIVATE)

        setContent {
            var themeMode by remember {
                mutableStateOf(runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME, null).orEmpty()) }.getOrDefault(ThemeMode.System))
            }
            val dark = when (themeMode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
                ThemeMode.Scheduled -> rememberScheduledDark()
            }
            // Status/nav bar icons follow the in-app theme, not just the system one.
            LaunchedEffect(dark) {
                val bars = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(bars, bars)
            }
            NetSentryTheme(darkTheme = dark) {
                var onboarded by remember { mutableStateOf(prefs.getBoolean(KEY_ONBOARDED, false)) }
                // Intro on a cold start only (not after rotation), and never with "Remove animations" on.
                val reduceMotion = NetSentry.reduceMotion
                var intro by rememberSaveable { mutableStateOf(coldStart && !reduceMotion) }
                Box(Modifier.fillMaxSize()) {
                    AnimatedContent(
                        onboarded,
                        Modifier.fillMaxSize().background(NetSentry.colors.background),
                        transitionSpec = { fadeIn(Motion.emphasized(Motion.LONG)) togetherWith fadeOut(Motion.emphasized(Motion.SHORT)) },
                        label = "screen",
                    ) { done ->
                        if (done) {
                            Shell(
                                themeMode = themeMode,
                                onThemeMode = {
                                    themeMode = it
                                    prefs.edit().putString(KEY_THEME, it.name).apply()
                                },
                                onReplayIntro = { onboarded = false },
                            )
                        } else {
                            Onboarding(onDone = {
                                // False when the intro is only being replayed from Settings.
                                val firstRun = !prefs.getBoolean(KEY_ONBOARDED, false)
                                prefs.edit().putBoolean(KEY_ONBOARDED, true).apply()
                                onboarded = true
                                // The person just allowed the VPN to be protected: start now, don't make them tap again.
                                // Without consent (they chose "Not now") Home shows protection off, as before.
                                if (firstRun && android.net.VpnService.prepare(this@MainActivity) == null) {
                                    runCatching { com.netsentry.app.engine.NetSentryVpnService.start(this@MainActivity) }
                                }
                            })
                        }
                    }
                    if (intro) SplashIntro(startFilled = Build.VERSION.SDK_INT >= 31) { intro = false }
                }
            }
        }
    }

    /**
     * Ask for the panel's fastest mode at the current resolution (120Hz on most recent phones).
     * Only applies while this window is visible; the VPN service never renders.
     */
    private fun preferHighestRefreshRate() {
        val display = if (Build.VERSION.SDK_INT >= 30) display else
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay
        val current = display?.mode ?: return
        val best = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        window.attributes = window.attributes.apply {
            preferredDisplayModeId = best.modeId
            preferredRefreshRate = best.refreshRate
        }
    }

    private companion object {
        const val KEY_ONBOARDED = "onboarded"
        const val KEY_THEME = "theme"
        const val DIGEST_REVIEW_DELAY_MS = 2_500L
    }
}
