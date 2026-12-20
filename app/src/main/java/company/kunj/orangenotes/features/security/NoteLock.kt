package company.kunj.orangenotes.features.security

import androidx.fragment.app.FragmentActivity

/**
 * CONTRACT for locked notes. STUB: always succeeds. The security feature replaces the bodies with
 * BiometricPrompt / device credential / custom password and installs a Keystore-backed NoteCrypto into AppGraph.repo.crypto.
 */
object NoteLock {
    /** Call once from Application.onCreate after AppGraph.init. */
    fun install() {}

    /** True while notes are unlocked for this session (iOS re-locks when the app backgrounds or the user taps Lock). */
    val sessionUnlocked: kotlinx.coroutines.flow.StateFlow<Boolean> get() = _unlocked
    private val _unlocked = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** Prompts the user. Result on the main thread: true = authenticated (session becomes unlocked). */
    fun authenticate(activity: FragmentActivity, reason: String = "View locked note", onResult: (Boolean) -> Unit) { _unlocked.value = true; onResult(true) }

    /** Re-locks all locked notes for this session. */
    fun lockNow() { _unlocked.value = false }
}
