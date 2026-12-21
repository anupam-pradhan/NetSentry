/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import android.content.Context
import android.os.PowerManager
import android.provider.Telephony
import android.telecom.TelecomManager
import com.netsentry.app.rules.GameMode
import com.netsentry.app.rules.GameState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Game mode (one game Free; several games and auto-end Pro, gated in the UI). Built on the same rule layer
 * as Focus and Block all: [GameMode] blocks every app except the games, the user's voice-chat picks, the
 * dialer/SMS app and Google Play services (game sign-in and push for voice apps). Shows an ongoing
 * notification with "End" and, with usage access and auto-end on, ends a little after the game leaves the screen.
 */
object GameSession {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var watcher: Job? = null

    /** Well-known voice-chat apps, preselected when installed (the user can change the list). */
    val VOICE_APPS = listOf(
        "com.discord", "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.thoughtcrime.securesms",
        "com.facebook.orca", "com.skype.raider", "com.microsoft.teams", "com.teamspeak.ts3client", "com.viber.voip",
        "jp.naver.line.android", "com.tencent.mm", "us.zoom.videomeetings", "com.google.android.apps.tachyon",
    )

    /** Start game mode; [minutes] null = until ended (or until the game closes with [autoEnd]). */
    fun start(context: Context, games: Set<Int>, voice: Set<Int>, minutes: Int?, mute: Boolean, autoEnd: Boolean) {
        val app = context.applicationContext
        GameMode.start(games, voice + baseUids(app), minutes, mute, autoEnd)
        Notifier.game(app, GameMode.state.value)
        watch(app)
    }

    fun end(context: Context) {
        GameMode.end()
        Notifier.cancelGame(context.applicationContext)
        watcher?.cancel()
        watcher = null
    }

    /** Re-attaches the watcher after a process restart (safe to call any time). */
    fun resume(context: Context) {
        if (GameMode.state.value.active(System.currentTimeMillis())) watch(context.applicationContext)
    }

    private fun watch(context: Context) {
        watcher?.cancel()
        watcher = scope.launch {
            var seen = false
            var awaySince = 0L
            while (true) {
                val now = System.currentTimeMillis()
                val s = GameMode.state.value
                if (!s.active(now)) {
                    // Timer ran out (or ended elsewhere): tidy up.
                    if (s.startedAt != 0L) GameMode.end()
                    Notifier.cancelGame(context)
                    return@launch
                }
                if (s.autoEnd) {
                    when (gameInFront(context, s, now)) {
                        true -> { seen = true; awaySince = 0 }
                        false -> if (seen) {
                            if (awaySince == 0L) awaySince = now
                            if (now - awaySince >= AWAY_MS) {
                                end(context)
                                return@launch
                            }
                        }
                        null -> Unit // no usage access or screen off: keep going on the timer
                    }
                }
                delay(CHECK_MS)
            }
        }
    }

    /** null = can't tell (no usage access, or the screen is off and nothing is in front). */
    private fun gameInFront(context: Context, s: GameState, now: Long): Boolean? {
        if (!context.getSystemService(PowerManager::class.java).isInteractive) return null
        val front = ForegroundApps.current(context, now) ?: return null
        return front.any { it in s.games }
    }

    /** Dialer, SMS app and Google Play services: calls, texts, game sign-in and push keep working. */
    private fun baseUids(context: Context): Set<Int> {
        val pm = context.packageManager
        val dialer = runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
        val sms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
        return (listOfNotNull(dialer, sms) + PLAY_SERVICES).mapNotNull { runCatching { pm.getPackageUid(it, 0) }.getOrNull() }.toSet()
    }

    private val PLAY_SERVICES = listOf("com.google.android.gms", "com.google.android.gsf")
    private const val CHECK_MS = 15_000L
    private const val AWAY_MS = 120_000L
}
