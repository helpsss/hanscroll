package com.hanzhi.ai

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.runtime.Immutable
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import com.hanzhi.BuildConfig
import com.hanzhi.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.system.exitProcess

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_SECRET_PREFS_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val APP_CHECK_TOKEN_STORE_PREFIX = "com.google.firebase.appcheck.store."
private const val SIDELOAD_PREFS_NAME = "hanzhi_appcheck_prefs"
private const val SIDELOAD_TOKEN_KEY = "sideload_debug_token"
private const val PENDING_SITE_KEY_PLACEHOLDER = "recaptcha-site-key-pending-publish"
private const val DUMMY_ERROR_TOKEN_PREFIX = "eyJlcnJvciI6"
private const val FAILURE_COOLDOWN_MS = 15_000L
private const val TEST_CONNECTION_TIMEOUT_MS = 12_000L

private val UUID_REGEX = Regex(
    "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
)

enum class AppCheckActiveMode {
    DEBUG_PREVIEW,
    SIDELOAD_DEBUG_TOKEN,
    RECAPTCHA_ENTERPRISE,
    UNCONFIGURED
}

@Immutable
data class AppCheckSideloadInfo(
    val activeMode: AppCheckActiveMode,
    val hasCiBuildToken: Boolean,
    val savedDeviceToken: String,
    val isDebugBuild: Boolean
)

private val releaseProviderInstalled = AtomicBoolean(false)
private val tokenFetchMutex = Mutex()

@Volatile
var activeAppCheckMode: AppCheckActiveMode = AppCheckActiveMode.UNCONFIGURED
    private set

@Volatile
internal var appCheckStatusMessage: String? = null
    private set

@Volatile
private var lastHardFailure: Throwable? = null

@Volatile
private var lastHardFailureAtMs: Long = 0L

fun isValidAppCheckDebugTokenUuid(raw: String): Boolean =
    UUID_REGEX.matches(raw.trim())

/**
 * Resolves the effective App Check debug token for a release build.
 * A valid device-saved token overrides a CI build-time token so users can update or rotate tokens
 * in Settings without rebuilding. Returns null when standard reCAPTCHA Enterprise should be used.
 */
fun resolveReleaseDebugToken(ciToken: String, deviceToken: String): String? {
    val cleanDevice = deviceToken.trim()
    if (cleanDevice.isNotEmpty() && isValidAppCheckDebugTokenUuid(cleanDevice)) {
        return cleanDevice
    }
    val cleanCi = ciToken.trim()
    if (cleanCi.isNotEmpty() && isValidAppCheckDebugTokenUuid(cleanCi)) {
        return cleanCi
    }
    return null
}

fun readSavedSideloadDebugToken(context: Context): String {
    val appContext = context.applicationContext ?: context
    return appContext.getSharedPreferences(SIDELOAD_PREFS_NAME, Context.MODE_PRIVATE)
        .getString(SIDELOAD_TOKEN_KEY, "")
        .orEmpty()
        .trim()
}

fun readAppCheckSideloadInfo(context: Context): AppCheckSideloadInfo {
    val savedDeviceToken = readSavedSideloadDebugToken(context)
    val ciToken = BuildConfig.SIDELOAD_APPCHECK_DEBUG_TOKEN.trim()
    return AppCheckSideloadInfo(
        activeMode = activeAppCheckMode,
        hasCiBuildToken = isValidAppCheckDebugTokenUuid(ciToken),
        savedDeviceToken = savedDeviceToken,
        isDebugBuild = BuildConfig.DEBUG
    )
}

/**
 * Persists a validated App Check debug token for sideloaded release APKs, syncs Firebase's
 * debug secret store, and clears any cached App Check token/throttle state before restart.
 */
@SuppressLint("ApplySharedPref")
fun saveSideloadDebugToken(context: Context, rawToken: String): Boolean {
    val clean = rawToken.trim()
    if (!isValidAppCheckDebugTokenUuid(clean)) return false
    val appContext = context.applicationContext ?: context
    appContext.getSharedPreferences(SIDELOAD_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(SIDELOAD_TOKEN_KEY, clean)
        .commit()

    val app = FirebaseApp.getApps(appContext).firstOrNull()
    if (app != null) {
        appContext.getSharedPreferences(
            "$DEBUG_SECRET_PREFS_PREFIX${app.persistenceKey}",
            Context.MODE_PRIVATE
        ).edit().putString(DEBUG_SECRET_KEY, clean).commit()

        appContext.getSharedPreferences(
            "$APP_CHECK_TOKEN_STORE_PREFIX${app.persistenceKey}",
            Context.MODE_PRIVATE
        ).edit().clear().commit()
    }
    lastHardFailure = null
    lastHardFailureAtMs = 0L
    return true
}

/**
 * Clears the device-saved sideload debug token and any cached App Check token state before restart.
 */
@SuppressLint("ApplySharedPref")
fun clearSideloadDebugToken(context: Context) {
    val appContext = context.applicationContext ?: context
    appContext.getSharedPreferences(SIDELOAD_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .remove(SIDELOAD_TOKEN_KEY)
        .commit()

    val app = FirebaseApp.getApps(appContext).firstOrNull()
    if (app != null) {
        appContext.getSharedPreferences(
            "$APP_CHECK_TOKEN_STORE_PREFIX${app.persistenceKey}",
            Context.MODE_PRIVATE
        ).edit().clear().commit()

        val ciToken = BuildConfig.SIDELOAD_APPCHECK_DEBUG_TOKEN.trim()
        val debugPrefs = appContext.getSharedPreferences(
            "$DEBUG_SECRET_PREFS_PREFIX${app.persistenceKey}",
            Context.MODE_PRIVATE
        )
        if (isValidAppCheckDebugTokenUuid(ciToken)) {
            debugPrefs.edit().putString(DEBUG_SECRET_KEY, ciToken).commit()
        } else {
            debugPrefs.edit().clear().commit()
        }
    }
    lastHardFailure = null
    lastHardFailureAtMs = 0L
}

/**
 * Cleanly relaunches the app process so Firebase App Check installs the updated provider factory
 * exactly once on fresh startup without stale RetryManager state.
 */
fun restartAppForAppCheckChange(context: Context) {
    val appContext = context.applicationContext ?: context
    val launchIntent = appContext.packageManager.getLaunchIntentForPackage(appContext.packageName)
    if (launchIntent != null) {
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        appContext.startActivity(launchIntent)
        exitProcess(0)
    }
}

/**
 * Configures Firebase App Check before any Firebase SDK call runs.
 * - Debug builds: writes any AI Studio intent-supplied debug token synchronously using commit()
 *   before installing DebugAppCheckProviderFactory.
 * - Sideloaded release builds with a configured debug token (device Settings or CI secret):
 *   writes the UUID synchronously using commit() and installs DebugAppCheckProviderFactory once.
 * - Standard Play/release builds: installs RecaptchaAppCheckProviderFactory once per process.
 */
@SuppressLint("ApplySharedPref")
fun configureAppCheck(context: Context, intent: Intent?) {
    val appContext = context.applicationContext ?: context
    try {
        val app = FirebaseApp.getApps(appContext).firstOrNull()
            ?: FirebaseApp.initializeApp(appContext)
        if (app == null) {
            activeAppCheckMode = AppCheckActiveMode.UNCONFIGURED
            appCheckStatusMessage = "FirebaseApp failed to initialize (missing google-services.json)."
            Log.e(
                TAG,
                "Default FirebaseApp could not be initialized. Ensure app/google-services.json was present when building this APK."
            )
            return
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrBlank()) {
                appContext.getSharedPreferences(
                    "$DEBUG_SECRET_PREFS_PREFIX${app.persistenceKey}",
                    Context.MODE_PRIVATE
                ).edit().putString(DEBUG_SECRET_KEY, debugToken).commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(TAG, "No debug token found in launch Intent extra.")
            }
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            activeAppCheckMode = AppCheckActiveMode.DEBUG_PREVIEW
            appCheckStatusMessage = null
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            if (!releaseProviderInstalled.compareAndSet(false, true)) {
                return
            }
            val ciToken = BuildConfig.SIDELOAD_APPCHECK_DEBUG_TOKEN.trim()
            val deviceToken = readSavedSideloadDebugToken(appContext)
            if (ciToken.isNotBlank() && !isValidAppCheckDebugTokenUuid(ciToken)) {
                Log.w(TAG, "APPCHECK_DEBUG_TOKEN build secret is not a valid UUID; ignoring.")
            }
            val sideloadDebugToken = resolveReleaseDebugToken(
                ciToken = ciToken,
                deviceToken = deviceToken
            )
            if (sideloadDebugToken != null) {
                appContext.getSharedPreferences(
                    "$DEBUG_SECRET_PREFS_PREFIX${app.persistenceKey}",
                    Context.MODE_PRIVATE
                ).edit().putString(DEBUG_SECRET_KEY, sideloadDebugToken).commit()
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                activeAppCheckMode = AppCheckActiveMode.SIDELOAD_DEBUG_TOKEN
                appCheckStatusMessage = null
                Log.d(TAG, "DebugAppCheckProviderFactory installed for sideloaded release build.")
                return
            }

            // Direct R.string reference ensures R8 / shrinkResources never strips recaptcha_site_key.
            val siteKey = runCatching { appContext.getString(R.string.recaptcha_site_key).trim() }
                .getOrDefault("")
            when {
                siteKey.isBlank() -> {
                    releaseProviderInstalled.set(false)
                    activeAppCheckMode = AppCheckActiveMode.UNCONFIGURED
                    appCheckStatusMessage = "Missing recaptcha_site_key in release build."
                    Log.e(TAG, "recaptcha_site_key string resource missing or blank.")
                }
                siteKey.equals(PENDING_SITE_KEY_PLACEHOLDER, ignoreCase = true) -> {
                    releaseProviderInstalled.set(false)
                    activeAppCheckMode = AppCheckActiveMode.UNCONFIGURED
                    appCheckStatusMessage = "reCAPTCHA site key is still a placeholder."
                    Log.e(TAG, "recaptcha_site_key is still set to placeholder value.")
                }
                else -> {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    activeAppCheckMode = AppCheckActiveMode.RECAPTCHA_ENTERPRISE
                    appCheckStatusMessage = null
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                }
            }
        }
    } catch (e: Exception) {
        releaseProviderInstalled.set(false)
        activeAppCheckMode = AppCheckActiveMode.UNCONFIGURED
        appCheckStatusMessage = "App Check init failed: ${e.localizedMessage ?: e.javaClass.simpleName}"
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

internal fun isDummyAppCheckErrorToken(token: String): Boolean =
    token.isBlank() || token.startsWith(DUMMY_ERROR_TOKEN_PREFIX)

/**
 * Formats an actionable, mode-aware App Check diagnostic message for both AI explanation sheets
 * and the Settings connection test.
 */
fun formatAppCheckDiagnosticMessage(primaryErr: Throwable, tokenErr: Throwable? = null): String {
    val initStatus = appCheckStatusMessage
    val rawDetail = tokenErr?.localizedMessage?.takeIf { it.isNotBlank() }
        ?: initStatus
        ?: primaryErr.localizedMessage?.takeIf { it.isNotBlank() }
        ?: "attestation failed"
    val lower = rawDetail.lowercase()
    val isAttestationFailure = "403" in lower ||
        "app attestation failed" in lower ||
        "too many attempts" in lower ||
        "invalid" in lower ||
        "certificate" in lower

    return when (activeAppCheckMode) {
        AppCheckActiveMode.SIDELOAD_DEBUG_TOKEN -> if (isAttestationFailure) {
            "Firebase rejected this App Check debug token ($rawDetail). " +
                "Verify the exact UUID is added in Firebase Console → App Check → Apps → com.hanzhi.app → Manage debug tokens, or update it in Settings → AI Explanations."
        } else {
            "App Check debug token check failed ($rawDetail). Check your internet connection and device clock, then retry."
        }
        AppCheckActiveMode.RECAPTCHA_ENTERPRISE -> if (isAttestationFailure) {
            "Sideloaded APKs cannot pass Google Play Integrity attestation ($rawDetail). " +
                "Open Settings → AI Explanations to configure a Firebase App Check debug token (or set APPCHECK_DEBUG_TOKEN in GitHub Secrets)."
        } else {
            "App Check verification failed ($rawDetail). Check your internet connection and device clock, then retry."
        }
        AppCheckActiveMode.DEBUG_PREVIEW ->
            "Preview App Check verification failed ($rawDetail). Check your connection and retry."
        AppCheckActiveMode.UNCONFIGURED ->
            "App Check is not configured ($rawDetail)."
    }
}

/**
 * Runs a live App Check token check for the Settings "Test Connection" button.
 */
suspend fun testAppCheckConnection(): Result<String> {
    return try {
        withTimeout(TEST_CONNECTION_TIMEOUT_MS) {
            ensureAppCheckToken(allowRetryDuringCooldown = true)
        }
    } catch (e: TimeoutCancellationException) {
        Result.failure(IllegalStateException("App Check verification timed out. Check your internet connection."))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }
}

/**
 * Obtains a cached (or freshly minted if absent/expired) App Check token using a single
 * non-forced request (`forceRefresh = false`). Serializes concurrent callers and preserves
 * the original Attempt #1 attestation error if Firebase's internal RetryManager enters backoff
 * ("Too many attempts.") so the real root cause is never masked.
 */
internal suspend fun ensureAppCheckToken(allowRetryDuringCooldown: Boolean = false): Result<String> =
    tokenFetchMutex.withLock {
        val initErr = appCheckStatusMessage
        if (!initErr.isNullOrBlank()) {
            return@withLock Result.failure(IllegalStateException(initErr))
        }

        val now = System.currentTimeMillis()
        val cachedHardFailure = lastHardFailure
        if (!allowRetryDuringCooldown &&
            cachedHardFailure != null &&
            (now - lastHardFailureAtMs) < FAILURE_COOLDOWN_MS
        ) {
            return@withLock Result.failure(cachedHardFailure)
        }

        val result = requestAppCheckTokenOnce()
        if (result.isSuccess) {
            lastHardFailure = null
            lastHardFailureAtMs = 0L
            result
        } else {
            val err = result.exceptionOrNull()
                ?: IllegalStateException("App Check attestation failed.")
            val isBackoffError = err.message.orEmpty().contains("Too many attempts", ignoreCase = true)
            if (isBackoffError && cachedHardFailure != null) {
                // Surface the real Attempt #1 failure instead of RetryManager's lockout message.
                Result.failure(cachedHardFailure)
            } else {
                if (!isBackoffError) {
                    lastHardFailure = err
                    lastHardFailureAtMs = now
                }
                Result.failure(err)
            }
        }
    }

private suspend fun requestAppCheckTokenOnce(): Result<String> =
    suspendCancellableCoroutine { cont ->
        try {
            FirebaseAppCheck.getInstance().getAppCheckToken(false)
                .addOnSuccessListener { result ->
                    if (cont.isActive) {
                        val token = result.token
                        if (isDummyAppCheckErrorToken(token)) {
                            cont.resume(
                                Result.failure(
                                    IllegalStateException("App Check provider returned an invalid attestation token.")
                                )
                            )
                        } else {
                            cont.resume(Result.success(token))
                        }
                    }
                }
                .addOnFailureListener { error ->
                    if (cont.isActive) {
                        cont.resume(Result.failure(error))
                    }
                }
        } catch (e: Exception) {
            if (cont.isActive) {
                cont.resume(Result.failure(e))
            }
        }
    }
