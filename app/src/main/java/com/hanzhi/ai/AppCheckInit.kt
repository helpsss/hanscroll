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
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_SECRET_PREFS_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val PENDING_SITE_KEY_PLACEHOLDER = "recaptcha-site-key-pending-publish"

private val releaseProviderInstalled = AtomicBoolean(false)

/**
 * Configures Firebase App Check before any Firebase SDK call runs.
 * - Debug builds: writes any AI Studio launch-intent debug token synchronously using commit()
 *   and installs DebugAppCheckProviderFactory.
 * - Release builds: installs RecaptchaAppCheckProviderFactory once per process using the
 *   bundled reCAPTCHA Enterprise site key.
 */
@SuppressLint("ApplySharedPref")
fun configureAppCheck(context: Context, intent: Intent?) {
    val appContext = context.applicationContext ?: context
    try {
        val app = FirebaseApp.getApps(appContext).firstOrNull()
            ?: FirebaseApp.initializeApp(appContext)
        if (app == null) {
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
            }
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            if (!releaseProviderInstalled.compareAndSet(false, true)) {
                return
            }
            val siteKey = runCatching { appContext.getString(R.string.recaptcha_site_key).trim() }
                .getOrDefault("")
            if (siteKey.isNotBlank() && !siteKey.equals(PENDING_SITE_KEY_PLACEHOLDER, ignoreCase = true)) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                )
                Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
            } else {
                releaseProviderInstalled.set(false)
                Log.w(TAG, "recaptcha_site_key is missing or placeholder; App Check provider skipped.")
            }
        }
    } catch (e: Exception) {
        releaseProviderInstalled.set(false)
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
