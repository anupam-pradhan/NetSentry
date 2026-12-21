/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** [tampered] is set when protection was switched off or revoked while a PIN was set. */
data class LockState(
    val hash: String = "",
    val salt: String = "",
    val failures: Int = 0,
    val lockedUntil: Long = 0,
    val tampered: Boolean = false,
    val tamperReason: String = "",
) {
    val enabled get() = hash.isNotEmpty()
}

enum class PinResult { Ok, Wrong, LockedOut, NoPin }

/** PIN hashing (PBKDF2-SHA256, salted). Pure; used by [PinLock]. */
object PinHash {
    fun newSalt(): ByteArray = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }

    fun hash(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun matches(pin: String, state: LockState): Boolean {
        if (!state.enabled) return false
        val dec = Base64.getDecoder()
        return MessageDigest.isEqual(hash(pin, dec.decode(state.salt)), dec.decode(state.hash))
    }

    fun valid(pin: String) = pin.length in MIN_LEN..MAX_LEN && pin.all { it.isDigit() }

    /** Lock-out after [FREE_TRIES] wrong tries: 30 s, doubling, at most 1 h. */
    fun lockoutMs(failures: Int): Long =
        if (failures < FREE_TRIES) 0 else (BASE_LOCK_MS shl (failures - FREE_TRIES).coerceAtMost(MAX_SHIFT)).coerceAtMost(MAX_LOCK_MS)

    private const val SALT_BYTES = 16
    private const val ITERATIONS = 60_000
    private const val KEY_BITS = 256
    const val MIN_LEN = 4
    const val MAX_LEN = 12
    private const val FREE_TRIES = 5
    private const val BASE_LOCK_MS = 30_000L
    private const val MAX_SHIFT = 10
    private const val MAX_LOCK_MS = 3_600_000L
}

/** PIN lock (Pro): guards settings and stopping protection. The UI asks for the PIN; this checks it. */
object PinLock {
    internal val store = Persisted("pin", LockState(), { s ->
        buildJsonObject {
            put("hash", s.hash); put("salt", s.salt); put("failures", s.failures); put("lockedUntil", s.lockedUntil)
            put("tampered", s.tampered); put("reason", JsonPrimitive(s.tamperReason))
        }
    }, { e ->
        val o = e.obj()
        LockState(o.str("hash").orEmpty(), o.str("salt").orEmpty(), o.int("failures", 0), o.long("lockedUntil", 0), o.bool("tampered", false), o.str("reason").orEmpty())
    })
    val state: StateFlow<LockState> = store.flow

    /** Throws [IllegalArgumentException] unless [pin] is 4-12 digits. */
    fun setPin(pin: String) {
        require(PinHash.valid(pin)) { "PIN must be 4-12 digits" }
        val salt = PinHash.newSalt()
        val enc = Base64.getEncoder()
        store.set(LockState(enc.encodeToString(PinHash.hash(pin, salt)), enc.encodeToString(salt)))
    }

    fun verify(pin: String, now: Long = System.currentTimeMillis()): PinResult {
        val s = store.value
        if (!s.enabled) return PinResult.NoPin
        if (s.lockedUntil > now) return PinResult.LockedOut
        if (PinHash.matches(pin, s)) {
            store.update { it.copy(failures = 0, lockedUntil = 0) }
            return PinResult.Ok
        }
        store.update { val f = it.failures + 1; it.copy(failures = f, lockedUntil = now + PinHash.lockoutMs(f)) }
        return PinResult.Wrong
    }

    /** Removes the PIN; needs the current one. */
    fun clear(pin: String): Boolean = (verify(pin) == PinResult.Ok).also { if (it) store.set(LockState()) }

    /** Engine: protection stopped or revoked while a PIN is set. */
    fun markTampered(reason: String) {
        if (store.value.enabled) store.update { it.copy(tampered = true, tamperReason = reason) }
    }

    fun acknowledgeTamper() = store.update { it.copy(tampered = false, tamperReason = "") }
}
