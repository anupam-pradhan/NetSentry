/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.design

import android.content.Context

/** Small UI-only choices shared by screens (not rules): kept in the app's private preferences. */
object UiPrefs {
    /** Packages the user always lets through Data saver (banking apps and the like). */
    const val SAVER_EXTRA = "saver_extra"

    /** Packages last picked for Focus mode. */
    const val FOCUS_APPS = "focus_apps"

    /** True once the notification primer was shown after protection first came on. */
    const val NOTIF_PRIMER = "notif_primer"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("netsentry_ui", Context.MODE_PRIVATE)

    fun strings(context: Context, key: String): Set<String> = prefs(context).getStringSet(key, emptySet()).orEmpty().toSet()

    fun putStrings(context: Context, key: String, value: Set<String>) = prefs(context).edit().putStringSet(key, value.toSet()).apply()

    fun flag(context: Context, key: String): Boolean = prefs(context).getBoolean(key, false)

    fun setFlag(context: Context, key: String, value: Boolean = true) = prefs(context).edit().putBoolean(key, value).apply()
}
