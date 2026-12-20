package company.kunj.orangenotes.features.security

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Salted PBKDF2-HMAC-SHA256 password records. The password itself is never stored.
 * Record: `pbkdf2-sha256$<iterations>$<salt b64>$<hash b64>`.
 */
object PasswordHasher {
    const val DEFAULT_ITERATIONS = 210_000
    private const val SCHEME = "pbkdf2-sha256"
    private const val SALT_BYTES = 16
    private const val HASH_BITS = 256

    fun hash(password: String, iterations: Int = DEFAULT_ITERATIONS, salt: ByteArray = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }): String {
        require(iterations > 0)
        val enc = Base64.getEncoder().withoutPadding()
        return listOf(SCHEME, iterations.toString(), enc.encodeToString(salt), enc.encodeToString(derive(password, salt, iterations, HASH_BITS))).joinToString("$")
    }

    /** Constant-time check of [password] against a record made by [hash]. Malformed records never verify. */
    fun verify(password: String, record: String?): Boolean {
        val parts = record?.split('$') ?: return false
        if (parts.size != 4 || parts[0] != SCHEME) return false
        val iterations = parts[1].toIntOrNull()?.takeIf { it > 0 } ?: return false
        val salt = runCatching { Base64.getDecoder().decode(parts[2]) }.getOrNull() ?: return false
        val expected = runCatching { Base64.getDecoder().decode(parts[3]) }.getOrNull() ?: return false
        if (expected.isEmpty()) return false
        return MessageDigest.isEqual(expected, derive(password, salt, iterations, expected.size * 8))
    }

    private fun derive(password: String, salt: ByteArray, iterations: Int, bits: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, bits)
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
    }
}

/** Tiny string store so the password logic can be tested without Android. */
interface KeyValueStore {
    fun get(key: String): String?
    fun put(key: String, value: String?)
}

class MapKeyValueStore(private val map: MutableMap<String, String> = HashMap()) : KeyValueStore {
    override fun get(key: String) = map[key]
    override fun put(key: String, value: String?) { if (value == null) map.remove(key) else map[key] = value }
}

class PrefsKeyValueStore(context: Context, name: String = "notes_lock") : KeyValueStore {
    private val prefs = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
    override fun get(key: String): String? = prefs.getString(key, null)
    override fun put(key: String, value: String?) { prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply() }
}

/** Why a new password was rejected. */
enum class PasswordProblem(val message: String) {
    EMPTY("Enter a password."),
    MISMATCH("The passwords do not match."),
    WRONG_CURRENT("The current password is incorrect."),
}

/**
 * The custom notes password ("Use Custom Password" in iOS Settings → Notes → Password): a salted hash plus an optional hint.
 * When none is set, locked notes are opened with the device's biometrics / screen lock instead.
 */
class NotesPasswordStore(private val store: KeyValueStore, private val iterations: Int = PasswordHasher.DEFAULT_ITERATIONS) {
    private val _isSet = MutableStateFlow(store.get(KEY_RECORD) != null)

    /** True while a custom password exists. */
    val isSetFlow: StateFlow<Boolean> get() = _isSet
    val isSet: Boolean get() = _isSet.value
    val hint: String get() = store.get(KEY_HINT).orEmpty()

    /** Validates a new password + its confirmation. Null = fine. */
    fun validate(password: String, verify: String): PasswordProblem? = when {
        password.isEmpty() -> PasswordProblem.EMPTY
        password != verify -> PasswordProblem.MISMATCH
        else -> null
    }

    /** Sets (or replaces) the password. Slow (PBKDF2) — call off the main thread. */
    fun set(password: String, hint: String = "") {
        require(password.isNotEmpty())
        store.put(KEY_RECORD, PasswordHasher.hash(password, iterations))
        store.put(KEY_HINT, hint.trim().takeIf { it.isNotEmpty() && it != password })
        _isSet.value = true
    }

    /** Slow (PBKDF2) — call off the main thread. */
    fun verify(password: String): Boolean = PasswordHasher.verify(password, store.get(KEY_RECORD))

    /** Change = verify the current password, then replace it. */
    fun change(current: String, new: String, verifyNew: String, hint: String = ""): PasswordProblem? {
        if (!verify(current)) return PasswordProblem.WRONG_CURRENT
        validate(new, verifyNew)?.let { return it }
        set(new, hint)
        return null
    }

    /** Removes the custom password (back to device biometrics / screen lock). The caller authenticates first. */
    fun clear() {
        store.put(KEY_RECORD, null); store.put(KEY_HINT, null)
        _isSet.value = false
    }

    private companion object { const val KEY_RECORD = "password_record"; const val KEY_HINT = "password_hint" }
}
