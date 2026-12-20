package company.kunj.orangenotes.features.security

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Locked notes (Apple Notes "Lock Note").
 *
 * Content of locked notes is AES-256-GCM encrypted with a key in the AndroidKeyStore ([install]). Opening them is gated by
 * [authenticate]: the device's biometrics / screen lock ("Use Device Passcode"), or the custom notes password when the user
 * has set one in [NotesPasswordSettings] ("Use Custom Password", optionally with biometrics first).
 * One successful authentication unlocks every locked note until [lockNow], the screen turning off, or the app staying in
 * the background for [backgroundGraceMs].
 */
object NoteLock {
    private val _unlocked = MutableStateFlow(false)

    /** True while notes are unlocked for this session (iOS re-locks when the app backgrounds or the user taps Lock). */
    val sessionUnlocked: StateFlow<Boolean> get() = _unlocked

    /** The custom notes password (none by default). */
    val password: NotesPasswordStore by lazy { NotesPasswordStore(PrefsKeyValueStore(AppGraph.appContext)) }

    /**
     * How long the app may sit in the background before notes re-lock. Not zero, so that the camera / photo picker / share
     * sheet opened from a locked note does not throw the user out of it. Screen-off always locks immediately.
     */
    @Volatile var backgroundGraceMs: Long = 30_000L

    @Volatile internal var settings: AppSettings = AppSettings()
    private var settingsJob: Job? = null
    private var autoLockAttached = false

    /** Call once from Application.onCreate after AppGraph.init. Safe to call again (e.g. after AppGraph.init in tests). */
    fun install() {
        if (!AppGraph.isInitialised) return
        val context = AppGraph.appContext
        val keystore = AndroidKeystoreKeyProvider()
        val file = FileKeyProvider(context)
        AppGraph.repo.crypto =
            if (keystore.isAvailable()) AesGcmNoteCrypto(keystore, listOf(file)) else AesGcmNoteCrypto(file, listOf(keystore))

        settingsJob?.cancel()
        val store = AppGraph.settings
        settingsJob = AppGraph.appScope.launch { store.flow.collect { settings = it } }
        if (!autoLockAttached) (context as? Application)?.let { AutoLock.attach(it); autoLockAttached = true }
    }

    /** Re-locks all locked notes for this session. */
    fun lockNow() { _unlocked.value = false }

    internal fun markUnlocked() { _unlocked.value = true }

    /** How [authenticate] will ask, given the device and the user's choices (exposed for the settings UI and tests). */
    enum class Method { CUSTOM_PASSWORD, BIOMETRIC_THEN_PASSWORD, DEVICE, SETUP_PASSWORD }

    internal fun chooseMethod(hasPassword: Boolean, useBiometrics: Boolean, biometricsAvailable: Boolean, deviceAuthAvailable: Boolean): Method = when {
        hasPassword && useBiometrics && biometricsAvailable -> Method.BIOMETRIC_THEN_PASSWORD
        hasPassword -> Method.CUSTOM_PASSWORD
        deviceAuthAvailable -> Method.DEVICE
        // No screen lock on the device and no notes password: the first lock walks the user through creating one.
        else -> Method.SETUP_PASSWORD
    }

    /** Authenticators for the "device passcode" method. */
    internal fun deviceAuthenticators(useBiometrics: Boolean, sdk: Int = Build.VERSION.SDK_INT): Int =
        // DEVICE_CREDENTIAL on its own is only supported from Android 11.
        if (!useBiometrics && sdk >= 30) Authenticators.DEVICE_CREDENTIAL else Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL

    /** Prompts the user. Result on the main thread: true = authenticated (session becomes unlocked). */
    fun authenticate(activity: FragmentActivity, reason: String = "View locked note", onResult: (Boolean) -> Unit) {
        val useBiometrics = settings.lockWithBiometrics
        val manager = BiometricManager.from(activity)
        val deviceAuth = deviceAuthenticators(useBiometrics)
        val method = chooseMethod(
            hasPassword = password.isSet,
            useBiometrics = useBiometrics,
            biometricsAvailable = manager.canAuthenticate(Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS,
            deviceAuthAvailable = manager.canAuthenticate(deviceAuth) == BiometricManager.BIOMETRIC_SUCCESS,
        )
        var delivered = false
        fun finish(ok: Boolean) {
            if (delivered) return
            delivered = true
            if (ok) markUnlocked()
            onResult(ok)
        }
        when (method) {
            Method.CUSTOM_PASSWORD -> LockDialogs.showUnlock(activity, reason, ::finish)
            Method.SETUP_PASSWORD -> LockDialogs.showCreatePassword(activity, ::finish)
            Method.BIOMETRIC_THEN_PASSWORD -> prompt(
                activity, reason, Authenticators.BIOMETRIC_WEAK, negative = "Enter Password",
                onSuccess = { finish(true) },
                onError = { code ->
                    // Deliberate cancel ends it; "Enter Password", lockout or sensor trouble falls back to the password.
                    if (code == BiometricPrompt.ERROR_USER_CANCELED || code == BiometricPrompt.ERROR_CANCELED) finish(false)
                    else LockDialogs.showUnlock(activity, reason, ::finish)
                },
            )
            Method.DEVICE -> prompt(activity, reason, deviceAuth, negative = null, onSuccess = { finish(true) }, onError = { finish(false) })
        }
    }

    /** Device-level check only (biometrics / screen lock), ignoring the custom password. Used to authorise "Reset Password". */
    internal fun authenticateWithDevice(activity: FragmentActivity, reason: String, onResult: (Boolean) -> Unit) {
        val auth = deviceAuthenticators(useBiometrics = true)
        if (BiometricManager.from(activity).canAuthenticate(auth) != BiometricManager.BIOMETRIC_SUCCESS) { onResult(false); return }
        prompt(activity, reason, auth, negative = null, onSuccess = { onResult(true) }, onError = { onResult(false) })
    }

    internal fun deviceAuthAvailable(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(deviceAuthenticators(useBiometrics = true)) == BiometricManager.BIOMETRIC_SUCCESS

    private fun prompt(activity: FragmentActivity, reason: String, authenticators: Int, negative: String?, onSuccess: () -> Unit, onError: (Int) -> Unit) {
        try {
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Orange Notes")
                .setSubtitle(reason)
                .setAllowedAuthenticators(authenticators)
                .setConfirmationRequired(false)
                .apply { if (negative != null) setNegativeButtonText(negative) }
                .build()
            BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onError(errorCode)
            }).authenticate(info)
        } catch (e: Exception) {
            // e.g. the activity already saved its state; treat as "not authenticated".
            onError(BiometricPrompt.ERROR_CANCELED)
        }
    }

    /** Re-locks when the app leaves the foreground for [backgroundGraceMs] or the screen turns off. */
    private object AutoLock : Application.ActivityLifecycleCallbacks {
        private var started = 0
        private var backgroundedAt = 0L
        private var pending: Job? = null

        fun attach(app: Application) {
            app.registerActivityLifecycleCallbacks(this)
            ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) = lockNow()
            }, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        }

        override fun onActivityStarted(activity: Activity) {
            if (started++ == 0) {
                pending?.cancel(); pending = null
                // The delayed job may not have run while the process was frozen.
                if (backgroundedAt != 0L && SystemClock.elapsedRealtime() - backgroundedAt >= backgroundGraceMs) lockNow()
                backgroundedAt = 0L
            }
        }

        override fun onActivityStopped(activity: Activity) {
            started = (started - 1).coerceAtLeast(0)
            if (started == 0 && !activity.isChangingConfigurations) {
                backgroundedAt = SystemClock.elapsedRealtime()
                pending?.cancel()
                pending = AppGraph.appScope.launch(Dispatchers.Main) { delay(backgroundGraceMs); lockNow() }
            }
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
        override fun onActivityResumed(activity: Activity) {}
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {}
    }
}
