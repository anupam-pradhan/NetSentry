/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.InetAddress

/** An IPv4 or IPv6 network, e.g. 10.0.0.0/8, 2001:db8::/32 or a single address. */
class Cidr private constructor(private val network: ByteArray, val prefix: Int, private val text: String) {
    fun contains(address: ByteArray): Boolean {
        if (address.size != network.size) return false
        var bits = prefix
        for (i in network.indices) {
            if (bits <= 0) return true
            val mask = if (bits >= BYTE) FULL else (FULL shl (BYTE - bits)) and FULL
            if ((address[i].toInt() and mask) != (network[i].toInt() and mask)) return false
            bits -= BYTE
        }
        return true
    }

    fun contains(ip: String): Boolean = parseLiteral(ip)?.let(::contains) ?: false

    override fun toString() = text
    override fun equals(other: Any?) = other is Cidr && other.text == text
    override fun hashCode() = text.hashCode()

    companion object {
        fun parse(input: String): Cidr? {
            val t = input.trim()
            val addr = parseLiteral(t.substringBefore('/')) ?: return null
            val max = addr.size * BYTE
            val prefix = if ('/' in t) {
                t.substringAfter('/').toIntOrNull() ?: return null
            } else {
                max
            }
            if (prefix !in 0..max) return null
            return Cidr(addr, prefix, if ('/' in t) t else "$t/$max")
        }

        /** Numeric literals only: never triggers a DNS lookup. */
        fun parseLiteral(ip: String): ByteArray? {
            val s = ip.trim().trim('[', ']').substringBefore('%')
            if (s.isEmpty() || !s.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }) return null
            if (':' !in s && s.count { it == '.' } != 3) return null
            return runCatching { InetAddress.getByName(s).address }.getOrNull()
        }

        private const val BYTE = 8
        private const val FULL = 0xFF
    }
}

data class PortRange(val from: Int, val to: Int = from) {
    init {
        require(from in 0..MAX && to in from..MAX) { "bad port range" }
    }

    operator fun contains(port: Int) = port in from..to

    companion object {
        const val MAX = 65535

        /** "443" or "8000-8100". */
        fun parse(text: String): PortRange? = runCatching {
            val parts = text.trim().split('-').map { it.trim().toInt() }
            PortRange(parts[0], parts.getOrElse(1) { parts[0] })
        }.getOrNull()
    }
}

/** Pro. [uid] == [ALL_APPS] for every app; [ports] null = any port. Per-app rules win over global ones. */
data class IpRule(val id: String, val uid: Int, val cidr: Cidr, val ports: PortRange? = null, val verdict: Verdict)

/** Pure: the most specific matching rule (per-app before global, then longest prefix). */
fun ipVerdict(rules: List<IpRule>, uid: Int, ip: String, port: Int): Verdict? {
    if (rules.isEmpty()) return null
    val addr = Cidr.parseLiteral(ip) ?: return null
    return rules.asSequence()
        .filter { (it.uid == uid || it.uid == ALL_APPS) && it.cidr.contains(addr) && (it.ports == null || port in it.ports) }
        .sortedWith(compareBy<IpRule> { if (it.uid == uid) 0 else 1 }.thenByDescending { it.cidr.prefix })
        .firstOrNull()?.verdict
}

object IpRules {
    internal val store = Persisted("ip_rules", emptyList<IpRule>(), ::encode, ::decode)
    val rules: StateFlow<List<IpRule>> = store.flow

    /** Throws [IllegalArgumentException] for a bad address or port text. */
    fun add(uid: Int, cidr: String, ports: String?, verdict: Verdict): IpRule {
        val c = requireNotNull(Cidr.parse(cidr)) { "bad address" }
        val p = ports?.takeIf { it.isNotBlank() }?.let { requireNotNull(PortRange.parse(it)) { "bad port" } }
        val rule = IpRule("ip-" + System.nanoTime(), uid, c, p, verdict)
        store.update { it + rule }
        Rules.reset(if (uid == ALL_APPS) "" else uid.toString())
        return rule
    }

    fun remove(id: String) {
        store.update { list -> list.filterNot { it.id == id } }
        Rules.reset("")
    }

    internal fun verdict(uid: Int, ip: String, port: Int) = ipVerdict(store.value, uid, ip, port)

    internal fun encode(list: List<IpRule>): JsonElement = JsonArray(
        list.map { r ->
            buildJsonObject {
                put("id", r.id); put("uid", r.uid); put("cidr", r.cidr.toString()); put("verdict", r.verdict.name)
                r.ports?.let { put("ports", "${it.from}-${it.to}") }
            }
        },
    )

    internal fun decode(e: JsonElement): List<IpRule> = e.list().mapNotNull { item ->
        val o: JsonObject = item.obj()
        val cidr = o.str("cidr")?.let(Cidr::parse) ?: return@mapNotNull null
        IpRule(o.str("id") ?: return@mapNotNull null, o.int("uid", ALL_APPS), cidr, o.str("ports")?.let(PortRange::parse), enumOr(o.str("verdict"), Verdict.Block))
    }
}

/**
 * Block by country (Pro). The offline GeoIP database lives in :feature-map, so the app wires
 * [resolver] at startup (ip -> ISO country code). Without a resolver nothing is blocked.
 */
object CountryRules {
    @Volatile var resolver: ((String) -> String?)? = null

    internal val store = Persisted("country_rules", emptyMap<Int, Set<String>>(), { m ->
        JsonObject(m.mapKeys { it.key.toString() }.mapValues { jsonStrs(it.value) })
    }, { e -> e.obj().mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v.strList().toSet() } }.toMap() })

    /** uid ([ALL_APPS] for every app) -> blocked ISO country codes. */
    val rules: StateFlow<Map<Int, Set<String>>> = store.flow

    fun set(uid: Int, countries: Set<String>) {
        val clean = countries.map { it.trim().uppercase() }.filter { it.length == 2 }.toSet()
        store.update { if (clean.isEmpty()) it - uid else it + (uid to clean) }
        Rules.reset(if (uid == ALL_APPS) "" else uid.toString())
    }

    private val cache = object : LinkedHashMap<String, String>(CACHE, LOAD, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > CACHE
    }

    internal fun verdict(uid: Int, ip: String): Verdict? {
        val m = store.value
        if (m.isEmpty()) return null
        val blocked = m[uid].orEmpty() + m[ALL_APPS].orEmpty()
        if (blocked.isEmpty()) return null
        val code = synchronized(cache) { cache[ip] } ?: resolver?.invoke(ip)?.uppercase()?.also { synchronized(cache) { cache[ip] = it } }
        return if (code != null && code in blocked) Verdict.Block else null
    }

    private const val CACHE = 2048
    private const val LOAD = 0.75f
}
