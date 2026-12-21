/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Game mode: only [allow] (the chosen games, the user's voice-chat apps and the phone's essentials) may use
 * the network, so nothing else downloads or updates in the background. [endsAt] 0 = until ended
 * (or until the game closes, when [autoEnd] and usage access are on). [mute] quiets non-critical notifications.
 */
data class GameState(
    val games: Set<Int> = emptySet(),
    val allow: Set<Int> = emptySet(),
    val startedAt: Long = 0,
    val endsAt: Long = 0,
    val mute: Boolean = false,
    val autoEnd: Boolean = false,
) {
    fun active(now: Long) = games.isNotEmpty() && startedAt > 0 && (endsAt == 0L || endsAt > now)
}

/** Pure: does game mode [s] block [uid] at [now]? */
fun gameBlocks(s: GameState, uid: Int, now: Long): Boolean = s.active(now) && uid !in s.allow && uid !in s.games

object GameMode {
    internal val store = Persisted("game_mode", GameState(), ::encode, ::decode)
    val state: StateFlow<GameState> = store.flow

    /** One game Free; several games and auto-end Pro (gated in the UI). [minutes] null = until ended. */
    fun start(games: Set<Int>, allow: Set<Int>, minutes: Int?, mute: Boolean, autoEnd: Boolean, now: Long = System.currentTimeMillis()) {
        require(games.isNotEmpty()) { "pick at least one game" }
        require(minutes == null || minutes in 1..MAX_MINUTES) { "game minutes out of range" }
        store.set(GameState(games, allow, now, minutes?.let { now + it * MINUTE_MS } ?: 0, mute, autoEnd))
        Rules.reset("")
    }

    fun end() {
        if (store.value.startedAt == 0L) return
        store.set(GameState())
        Rules.reset("")
    }

    internal fun blocks(uid: Int, now: Long) = gameBlocks(store.value, uid, now)

    /** True while game mode asks NetSentry to hold back its non-critical notifications. */
    fun muting(now: Long = System.currentTimeMillis()) = store.value.let { it.mute && it.active(now) }

    const val MAX_MINUTES = 6 * 60

    private fun encode(s: GameState): JsonElement = buildJsonObject {
        put("games", jsonInts(s.games)); put("allow", jsonInts(s.allow)); put("startedAt", s.startedAt)
        put("endsAt", s.endsAt); put("mute", s.mute); put("autoEnd", s.autoEnd)
    }

    private fun decode(e: JsonElement): GameState = e.obj().let {
        GameState(
            it["games"]?.intList().orEmpty().toSet(), it["allow"]?.intList().orEmpty().toSet(),
            it.long("startedAt", 0), it.long("endsAt", 0), it.bool("mute", false), it.bool("autoEnd", false),
        )
    }
}
