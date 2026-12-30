package com.hanzhi.ai

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import com.hanzhi.BuildConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_SECRET_PREFS_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
private const val PENDING_SITE_KEY_PLACEHOLDER = "recaptcha-site-key-pending-publish"
private const val DUMMY_ERROR_TOKEN_PREFIX = "eyJlcnJvciI6"

private val releaseProviderInstalled = AtomicBoolean(false)

@Volatile
internal var appCheckStatusMessage: String? = null
    private set

/**
 * Configures Firebase App Check before any Firebase SDK call runs.
 * In debug builds, writes any intent-supplied debug token synchronously using commit()
 * before installing DebugAppCheckProviderFactory. In release builds, installs reCAPTCHA Enterprise
 * once per process and starts warming up the attestation client.
 */
@SuppressLint("DiscouragedApi", "ApplySharedPref")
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
            Firebase.appCheck.installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            appCheckStatusMessage = null
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            if (!releaseProviderInstalled.compareAndSet(false, true)) {
                return
            }
            val siteKeyRes = appContext.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                appContext.packageName
            )
            val siteKey = if (siteKeyRes != 0) appContext.getString(siteKeyRes).trim() else ""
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
                    Firebase.appCheck.installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    appCheckStatusMessage = null
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                    // Warm up the reCAPTCHA Enterprise client early so the first AI tap doesn't race init.
                    Firebase.appCheck.getAppCheckToken(false)
                        .addOnFailureListener { e ->
                            Log.w(TAG, "Initial App Check token warm-up failed", e)
                        }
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
 * Requests an App Check token directly so callers can retry transient warm-up failures
 * and surface the real underlying attestation error instead of the opaque server 403.
 */
internal suspend fun fetchAppCheckToken(forceRefresh: Boolean): Result<String> =
    suspendCancellableCoroutine { cont ->
        try {
            Firebase.appCheck.getAppCheckToken(forceRefresh)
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
