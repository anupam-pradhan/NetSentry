/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

// Small helpers over kotlinx-serialization's element API (no compiler plugin needed).

internal fun JsonElement?.obj(): JsonObject = this as? JsonObject ?: JsonObject(emptyMap())
internal fun JsonElement?.list(): List<JsonElement> = (this as? JsonArray).orEmpty()
internal fun JsonObject.bool(k: String, d: Boolean) = (this[k] as? JsonPrimitive)?.booleanOrNull ?: d
internal fun JsonObject.int(k: String, d: Int) = (this[k] as? JsonPrimitive)?.intOrNull ?: d
internal fun JsonObject.long(k: String, d: Long) = (this[k] as? JsonPrimitive)?.longOrNull ?: d
internal fun JsonObject.double(k: String, d: Double) = (this[k] as? JsonPrimitive)?.doubleOrNull ?: d
internal fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
internal fun JsonElement.intList(): List<Int> = list().mapNotNull { (it as? JsonPrimitive)?.intOrNull }
internal fun JsonElement.strList(): List<String> = list().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
internal fun jsonInts(v: Collection<Int>) = JsonArray(v.map { JsonPrimitive(it) })
internal fun jsonStrs(v: Collection<String>) = JsonArray(v.map { JsonPrimitive(it) })
internal inline fun <reified E : Enum<E>> enumOr(name: String?, d: E): E = enumValues<E>().firstOrNull { it.name == name } ?: d

/**
 * One feature's state: a StateFlow mirrored to SharedPreferences as JSON. [load] is idempotent;
 * before it runs (or in unit tests) the state lives in memory only.
 */
internal class Persisted<T>(
    private val key: String,
    default: T,
    private val encode: (T) -> JsonElement,
    private val decode: (JsonElement) -> T,
) {
    private val state = MutableStateFlow(default)
    val flow: StateFlow<T> = state.asStateFlow()
    val value: T get() = state.value

    @Volatile private var prefs: SharedPreferences? = null

    @Synchronized
    fun load(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        p.getString(key, null)?.let { raw ->
            runCatching { decode(Json.parseToJsonElement(raw)) }.onSuccess { state.value = it }
        }
        prefs = p
    }

    /** Applies [f]; [persist] = false keeps hot counters in memory until [flush]. */
    fun update(persist: Boolean = true, f: (T) -> T): T {
        val next = state.updateAndGet(f)
        if (persist) save(next)
        return next
    }

    fun set(v: T) = update { v }

    fun flush() = save(state.value)

    private fun save(v: T) {
        prefs?.edit()?.putString(key, encode(v).toString())?.apply()
    }

    companion object {
        const val FILE = "features_v1"
    }
}
