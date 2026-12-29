package com.hanzhi.ai

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import com.hanzhi.BuildConfig

private const val DEBUG_SECRET_PREFS_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"

/**
 * Configures Firebase App Check before any Firebase SDK call runs.
 * In debug builds, writes any intent-supplied debug token synchronously using commit()
 * before installing DebugAppCheckProviderFactory. In release builds, installs reCAPTCHA Enterprise.
 */
@SuppressLint("DiscouragedApi", "ApplySharedPref")
fun configureAppCheck(context: Context, intent: Intent?) {
    val app = FirebaseApp.getApps(context).firstOrNull()
        ?: FirebaseApp.initializeApp(context)
        ?: return

    if (BuildConfig.DEBUG) {
        intent?.getStringExtra("FIREBASE_APPCHECK_DEBUG_TOKEN")
            ?.takeIf { it.isNotBlank() }
            ?.let { token ->
                context.getSharedPreferences(
                    "$DEBUG_SECRET_PREFS_PREFIX${app.persistenceKey}",
                    Context.MODE_PRIVATE
                ).edit().putString(DEBUG_SECRET_KEY, token).commit()
            }
        Firebase.appCheck.installAppCheckProviderFactory(
            DebugAppCheckProviderFactory.getInstance()
        )
    } else {
        val siteKeyRes = context.resources.getIdentifier(
            "recaptcha_site_key",
            "string",
            context.packageName
        )
        val siteKey = if (siteKeyRes != 0) context.getString(siteKeyRes) else ""
        if (siteKey.isNotBlank()) {
            Firebase.appCheck.installAppCheckProviderFactory(
                RecaptchaAppCheckProviderFactory.getInstance(siteKey)
            )
        }
    }
}
