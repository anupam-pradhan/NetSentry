/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

/**
 * Boot shield: while the tunnel starts and blocklists are still loading, every app (except Android's
 * core UIDs, see [AppRules.isCore]) is blocked, so nothing slips out before the rules are in place.
 * The engine calls [hold] on start and [release] once [Blocklists.ready] is true (or after a timeout).
 */
object Shield {
    @Volatile var holding: Boolean = false
        private set

    fun hold() {
        holding = true
    }

    fun release() {
        if (!holding) return
        holding = false
        Rules.reset("") // re-check everything that was refused while holding
    }

    internal fun holds(uid: Int) = holding && !AppRules.isCore(uid)
}
