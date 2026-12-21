/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import android.content.Context

/**
 * Which store build this is. The app's "play" flavor sets the resource string netsentry_store = "play"
 * (app/build.gradle.kts, resValue); every other build counts as "github". The Play build ships no
 * ad-blocking lists (Google Play policy on interfering with other apps' ads); everything else is the same.
 */
object Store {
    @Volatile var isPlay: Boolean = false
        private set

    fun init(context: Context) {
        val res = context.applicationContext.resources
        @Suppress("DiscouragedApi") // resValue from the app module: library code can't reference it by R.
        val id = res.getIdentifier("netsentry_store", "string", context.applicationContext.packageName)
        isPlay = id != 0 && res.getString(id) == "play"
    }
}
