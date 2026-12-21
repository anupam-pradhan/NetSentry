/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.engine

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.netsentry.app.rules.Policy
import com.netsentry.app.rules.Rules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Quick Settings "Block all" (Free): panic on/off. Calls and messaging stay online. */
class PanicTileService : TileService() {
    private var watching: Job? = null

    override fun onStartListening() {
        Rules.init(this)
        watching?.cancel()
        watching = CoroutineScope(Dispatchers.Main).launch { Policy.panic.collect { show(it.active) } }
    }

    override fun onStopListening() {
        watching?.cancel()
        watching = null
    }

    override fun onClick() {
        Rules.init(this)
        Panic.toggle(this)
        if (Policy.panic.value.active && !Engine.running.value) runCatching { NetSentryVpnService.start(this) }
    }

    private fun show(on: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}
