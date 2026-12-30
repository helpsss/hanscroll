package com.hanzhi.ai

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import com.hanzhi.BuildConfig
import com.hanzhi.R
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_SECRET_PREFS_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val PENDING_SITE_KEY_PLACEHOLDER = "recaptcha-site-key-pending-publish"
private const val DUMMY_ERROR_TOKEN_PREFIX = "eyJlcnJvciI6"
private const val FAILURE_COOLDOWN_MS = 15_000L

private val releaseProviderInstalled = AtomicBoolean(false)
private val tokenFetchMutex = Mutex()

@Volatile
internal var appCheckStatusMessage: String? = null
    private set

@Volatile
private var lastHardFailure: Throwable? = null

@Volatile
private var lastHardFailureAtMs: Long = 0L

/**
 * Configures Firebase App Check before any Firebase SDK call runs.
 * In debug builds, writes any intent-supplied debug token synchronously using commit()
 * before installing DebugAppCheckProviderFactory. In release builds, installs reCAPTCHA Enterprise
 * once per process without eagerly firing a token exchange at startup (which would trigger
 * Firebase's internal RetryManager backoff on transient launch conditions).
 */
@SuppressLint("ApplySharedPref")
fun configureAppCheck(context: Context, intent: Intent?) {
    val appContext = context.applicationContext ?: context
    try {
        val app = FirebaseApp.getApps(appContext).firstOrNull()
            ?: FirebaseApp.initializeApp(appContext)
        if (app == null) {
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
            appCheckStatusMessage = null
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            if (!releaseProviderInstalled.compareAndSet(false, true)) {
                return
            }
            // Direct R.string reference ensures R8 / shrinkResources never strips recaptcha_site_key.
            val siteKey = runCatching { appContext.getString(R.string.recaptcha_site_key).trim() }
                .getOrDefault("")
            when {
                siteKey.isBlank() -> {
                    releaseProviderInstalled.set(false)
                    appCheckStatusMessage = "Missing recaptcha_site_key in release build."
                    Log.e(TAG, "recaptcha_site_key string resource missing or blank.")
                }
                siteKey.equals(PENDING_SITE_KEY_PLACEHOLDER, ignoreCase = true) -> {
                    releaseProviderInstalled.set(false)
                    appCheckStatusMessage = "reCAPTCHA site key is still a placeholder."
                    Log.e(TAG, "recaptcha_site_key is still set to placeholder value.")
                }
                else -> {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    appCheckStatusMessage = null
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                }
            }
        }
    } catch (e: Exception) {
        releaseProviderInstalled.set(false)
        appCheckStatusMessage = "App Check init failed: ${e.localizedMessage ?: e.javaClass.simpleName}"
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

internal fun isDummyAppCheckErrorToken(token: String): Boolean =
    token.isBlank() || token.startsWith(DUMMY_ERROR_TOKEN_PREFIX)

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
