package com.netsentry.app.rules

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** A downloadable list. Nothing is bundled: lists come from their publishers when switched on. */
/** What a list blocks. Ads lists are left out of the Play build ([Store.isPlay]). */
enum class ListCategory { Ads, Trackers, Malware, Adult, Gambling, Social, Gaming, Custom }

data class BlocklistSource(
    val id: String,
    val name: String,
    val url: String,
    val license: String,
    val custom: Boolean = false,
    val category: ListCategory = if (custom) ListCategory.Custom else ListCategory.Ads,
)

data class BlocklistState(
    val enabled: Boolean = false,
    val entries: Int = 0,
    val updatedAt: Long = 0,
    val busy: Boolean = false,
    val failed: Boolean = false,
)

/**
 * Downloads, stores and matches blocklists. Shared by the VPN service (matching) and the UI
 * (switches). Both live in one process, so this is a plain object; [init] is idempotent.
 */
object Blocklists {
    /** Every built-in list. Licences checked 2026-12: GPL-3.0 (HaGeZi, OISD), MIT (StevenBlack), Unlicense (Block List Project). */
    val fullCatalog = listOf(
        BlocklistSource(
            "hagezi-light", "HaGeZi Light",
            "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/wildcard/light-onlydomains.txt", "GPL-3.0",
        ),
        BlocklistSource(
            "hagezi-normal", "HaGeZi Multi Normal",
            "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/wildcard/multi-onlydomains.txt", "GPL-3.0",
        ),
        BlocklistSource("stevenblack", "StevenBlack Unified", "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts", "MIT"),
        BlocklistSource("oisd-small", "OISD Small", "https://small.oisd.nl/domainswild", "GPL-3.0"),
        BlocklistSource(
            "blp-tracking", "Block List Project Tracking",
            "https://blocklistproject.github.io/Lists/alt-version/tracking-nl.txt", "Unlicense", category = ListCategory.Trackers,
        ),
        BlocklistSource(
            "hagezi-tif-medium", "HaGeZi Threat Intelligence (medium)",
            "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/wildcard/tif.medium-onlydomains.txt", "GPL-3.0",
            category = ListCategory.Malware,
        ),
        BlocklistSource(
            "blp-malware", "Block List Project Malware",
            "https://blocklistproject.github.io/Lists/alt-version/malware-nl.txt", "Unlicense", category = ListCategory.Malware,
        ),
        BlocklistSource(
            "blp-phishing", "Block List Project Phishing",
            "https://blocklistproject.github.io/Lists/alt-version/phishing-nl.txt", "Unlicense", category = ListCategory.Malware,
        ),
        BlocklistSource(
            "blp-scam", "Block List Project Scam",
            "https://blocklistproject.github.io/Lists/alt-version/scam-nl.txt", "Unlicense", category = ListCategory.Malware,
        ),
        BlocklistSource(
            "hagezi-nsfw", "HaGeZi NSFW",
            "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/wildcard/nsfw-onlydomains.txt", "GPL-3.0", category = ListCategory.Adult,
        ),
        BlocklistSource(
            "hagezi-gambling", "HaGeZi Gambling",
            "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/wildcard/gambling-onlydomains.txt", "GPL-3.0",
            category = ListCategory.Gambling,
        ),
        BlocklistSource(
            "hagezi-social", "HaGeZi Social Networks",
            "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/wildcard/social-onlydomains.txt", "GPL-3.0",
            category = ListCategory.Social,
        ),
        BlocklistSource(
            "blp-fortnite", "Block List Project Fortnite",
            "https://blocklistproject.github.io/Lists/alt-version/fortnite-nl.txt", "Unlicense", category = ListCategory.Gaming,
        ),
    )

    /** The lists this build offers: the Play build has no ad-blocking lists. */
    val catalog: List<BlocklistSource> get() = catalogFor(Store.isPlay)

    fun catalogFor(play: Boolean) = if (play) fullCatalog.filterNot { it.category == ListCategory.Ads } else fullCatalog

    private val _ready = MutableStateFlow(false)

    /** True once the enabled lists are loaded into the matcher (the boot shield waits for this). */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    @Volatile private var malware = DomainSet(emptySet())

    /** True when [domain] is on an enabled malware/phishing list (for the alert notification). */
    fun isMalware(domain: String): Boolean = malware.matches(domain)

    private val _sources = MutableStateFlow(fullCatalog)

    /** The built-in lists, then any the user added by URL. */
    val sources: StateFlow<List<BlocklistSource>> = _sources.asStateFlow()

    private val _states = MutableStateFlow(fullCatalog.associate { it.id to BlocklistState() })
    val states: StateFlow<Map<String, BlocklistState>> = _states.asStateFlow()

    @Volatile private var matcher = DomainSet(emptySet())
    private val started = AtomicBoolean()
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var dir: File
    private lateinit var prefs: SharedPreferences
    private lateinit var cm: ConnectivityManager

    /** True when [domain] (or a parent of it) is on an enabled list. Safe from any thread. */
    fun isBlocked(domain: String): Boolean = matcher.matches(domain)

    fun init(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val app = context.applicationContext
        dir = File(app.filesDir, "blocklists").apply { mkdirs() }
        prefs = app.getSharedPreferences("blocklists", Context.MODE_PRIVATE)
        cm = app.getSystemService(ConnectivityManager::class.java)
        _sources.value = catalog + prefs.all.keys.filter { it.startsWith(CUSTOM_URL) }.sorted().mapNotNull { key ->
            val id = key.removePrefix(CUSTOM_URL)
            val url = prefs.getString(key, null) ?: return@mapNotNull null
            BlocklistSource(id, prefs.getString(CUSTOM_NAME + id, null).orEmpty().ifEmpty { hostOf(url) }, url, hostOf(url), custom = true)
        }
        _states.value = _sources.value.associate {
            it.id to BlocklistState(
                enabled = prefs.getBoolean("on.${it.id}", false),
                entries = prefs.getInt("n.${it.id}", 0),
                updatedAt = prefs.getLong("t.${it.id}", 0),
            )
        }
        scope.launch {
            rebuild()
            refreshStale()
        }
    }

    fun setEnabled(id: String, on: Boolean) {
        prefs.edit().putBoolean("on.$id", on).apply()
        set(id) { it.copy(enabled = on, failed = false) }
        scope.launch {
            if (on && !file(id).exists()) download(id)
            rebuild()
        }
    }

    /**
     * Adds a list from any https URL (hosts file or one domain per line), switches it on and downloads it.
     * Throws [IllegalArgumentException] if the URL can't be used.
     */
    fun addCustom(name: String, url: String) {
        val clean = url.trim()
        ensure(isValidListUrl(clean), Problem.NotHttps)
        ensure(_sources.value.none { it.url == clean }, Problem.AlreadyAdded)
        val id = "custom-" + System.currentTimeMillis()
        val label = name.trim().ifEmpty { hostOf(clean) }
        prefs.edit().putString(CUSTOM_URL + id, clean).putString(CUSTOM_NAME + id, name.trim()).apply()
        _sources.update { it + BlocklistSource(id, label, clean, hostOf(clean), custom = true) }
        _states.update { it + (id to BlocklistState()) }
        setEnabled(id, true)
    }

    fun removeCustom(id: String) {
        prefs.edit().remove(CUSTOM_URL + id).remove(CUSTOM_NAME + id)
            .remove("on.$id").remove("n.$id").remove("t.$id").apply()
        _sources.update { list -> list.filterNot { it.id == id } }
        _states.update { it - id }
        scope.launch {
            lock.withLock { file(id).delete() }
            rebuild()
        }
    }

    fun refresh(id: String) {
        scope.launch {
            download(id)
            rebuild()
        }
    }

    private fun file(id: String) = File(dir, "$id.txt")

    // A list deleted while it downloads simply drops the late update.
    private fun set(id: String, f: (BlocklistState) -> BlocklistState) =
        _states.update { states -> states[id]?.let { states + (id to f(it)) } ?: states }

    private suspend fun download(id: String) {
        val source = _sources.value.firstOrNull { it.id == id } ?: return
        set(id) { it.copy(busy = true, failed = false) }
        try {
            val tmp = File(dir, "$id.tmp")
            fetch(source.url, tmp)
            val entries = tmp.useLines { BlocklistParser.parse(it, HashSet()) }
            if (entries == 0) throw IOException("no domains in ${source.url}")
            lock.withLock {
                // Deleted while it downloaded: drop it rather than leave a file nothing points to.
                if (_sources.value.none { it.id == id }) {
                    tmp.delete()
                    return
                }
                tmp.renameTo(file(id)) || throw IOException("could not save $id")
            }
            val now = System.currentTimeMillis()
            prefs.edit().putInt("n.$id", entries).putLong("t.$id", now).apply()
            set(id) { it.copy(entries = entries, updatedAt = now, busy = false) }
        } catch (e: IOException) {
            Log.w(TAG, "download $id failed", e)
            set(id) { it.copy(busy = false, failed = true) }
        }
    }

    private fun fetch(url: String, to: File) {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = TIMEOUT_MS
        conn.readTimeout = TIMEOUT_MS
        conn.setRequestProperty("User-Agent", "NetSentry")
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${conn.responseCode}")
            conn.inputStream.use { input -> to.outputStream().use { input.copyTo(it) } }
        } finally {
            conn.disconnect()
        }
    }

    /** Re-reads every enabled list into one matcher; swapped in atomically when ready. */
    private suspend fun rebuild() = lock.withLock {
        val all = HashSet<String>()
        val bad = HashSet<String>()
        val malwareIds = _sources.value.filter { it.category == ListCategory.Malware }.map { it.id }.toSet()
        _states.value.filterValues { it.enabled }.keys.forEach { id ->
            file(id).takeIf { it.exists() }?.useLines { BlocklistParser.parse(it, all) }
            if (id in malwareIds) file(id).takeIf { it.exists() }?.useLines { BlocklistParser.parse(it, bad) }
        }
        matcher = DomainSet(all)
        malware = DomainSet(bad)
        _ready.value = true
        Rules.reset("") // lists affect every app
    }

    /** ponytail: weekly refresh checked on start, unmetered networks only; WorkManager scheduling comes later. */
    private suspend fun refreshStale() {
        if (cm.isActiveNetworkMetered) return
        val stale = _states.value.filter { (_, s) ->
            s.enabled && System.currentTimeMillis() - s.updatedAt > TimeUnit.DAYS.toMillis(STALE_DAYS)
        }
        if (stale.isEmpty()) return
        stale.keys.forEach { download(it) }
        rebuild()
    }

    private fun hostOf(url: String) = runCatching { URI(url).host }.getOrNull().orEmpty().ifEmpty { url }

    private const val CUSTOM_URL = "custom.url."
    private const val CUSTOM_NAME = "custom.name."
    private const val TAG = "Blocklists"
    private const val TIMEOUT_MS = 30_000
    private const val STALE_DAYS = 7L
}

/** A list address NetSentry will fetch: https with a host. Plain http could be tampered with on the way. */
fun isValidListUrl(url: String): Boolean = runCatching {
    val u = URI(url.trim())
    u.scheme == "https" && !u.host.isNullOrBlank()
}.getOrDefault(false)
