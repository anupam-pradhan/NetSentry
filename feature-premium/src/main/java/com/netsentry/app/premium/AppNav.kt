/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Cross-screen jumps that no single screen owns: the shell switches tab, Settings opens the page. */
object AppNav {
    private val help = MutableStateFlow(false)

    /** True while "open Help & support" waits for Settings to show it. */
    val helpRequested: StateFlow<Boolean> = help.asStateFlow()

    fun openHelp() {
        help.value = true
    }

    fun helpShown() {
        help.value = false
    }
}
