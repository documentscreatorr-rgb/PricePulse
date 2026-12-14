package com.example.core

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val VERIFIED_INTENT_TOKEN_KEY = "com.example.appcheck.VERIFIED_INTENT_TOKEN"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

object AppCheckRuntimeState {
    @Volatile
    var isConfigured: Boolean = false
        internal set

    @Volatile
    var activeProvider: String = "Not configured"
        internal set
}

private fun resolveConfiguredBuildDebugToken(): String {
    if (!BuildConfig.DEBUG) return ""
    val raw = BuildConfig.APPCHECK_DEBUG_TOKEN.trim()
    return if (raw.isNotBlank() && !raw.equals("OPTIONAL_FIREBASE_APPCHECK_DEBUG_TOKEN", ignoreCase = true)) {
        raw
    } else {
        ""
    }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val app = FirebaseApp.getInstance()
        val persistenceKey = app.persistenceKey
        val debugPrefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        val intentDebugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.trim()

        if (AppCheckRuntimeState.isConfigured && intentDebugToken.isNullOrEmpty()) {
            Log.d(TAG, "App Check already configured (${AppCheckRuntimeState.activeProvider}).")
            return
        }

        val appCheck = FirebaseAppCheck.getInstance()
        val buildDebugToken = resolveConfiguredBuildDebugToken()
        val savedVerifiedToken = if (
            BuildConfig.DEBUG && debugPrefs.getBoolean(VERIFIED_INTENT_TOKEN_KEY, false)
        ) {
            debugPrefs.getString(DEBUG_SECRET_KEY, null)?.trim().orEmpty()
        } else {
            ""
        }

        when {
            BuildConfig.DEBUG && !intentDebugToken.isNullOrEmpty() -> {
                // CRITICAL: MUST use synchronous commit() before installing DebugAppCheckProviderFactory
                debugPrefs.edit()
                    .putString(DEBUG_SECRET_KEY, intentDebugToken)
                    .putBoolean(VERIFIED_INTENT_TOKEN_KEY, true)
                    .commit()
                appCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance(),
                    true
                )
                AppCheckRuntimeState.activeProvider = "Debug (Intent Token)"
                AppCheckRuntimeState.isConfigured = true
                Log.d(TAG, "DebugAppCheckProviderFactory installed with launch intent secret.")
            }

            BuildConfig.DEBUG && buildDebugToken.isNotBlank() -> {
                debugPrefs.edit()
                    .putString(DEBUG_SECRET_KEY, buildDebugToken)
                    .putBoolean(VERIFIED_INTENT_TOKEN_KEY, true)
                    .commit()
                appCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance(),
                    true
                )
                AppCheckRuntimeState.activeProvider = "Debug (Configured Token)"
                AppCheckRuntimeState.isConfigured = true
                Log.d(TAG, "DebugAppCheckProviderFactory installed with build-configured debug token.")
            }

            BuildConfig.DEBUG && savedVerifiedToken.isNotBlank() -> {
                appCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance(),
                    true
                )
                AppCheckRuntimeState.activeProvider = "Debug (Saved Token)"
                AppCheckRuntimeState.isConfigured = true
                Log.d(TAG, "DebugAppCheckProviderFactory installed from saved verified debug secret.")
            }

            else -> {
                // Clear any stale unregistered random debug secret so reCAPTCHA is used cleanly
                if (debugPrefs.contains(DEBUG_SECRET_KEY) && !debugPrefs.getBoolean(VERIFIED_INTENT_TOKEN_KEY, false)) {
                    debugPrefs.edit().remove(DEBUG_SECRET_KEY).commit()
                }

                val resId = context.resources.getIdentifier(
                    RECAPTCHA_SITE_KEY_RES,
                    "string",
                    context.packageName
                )
                val siteKey = if (resId != 0) context.getString(resId) else ""
                if (siteKey.isNotBlank()) {
                    appCheck.installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey),
                        true
                    )
                    AppCheckRuntimeState.activeProvider = "reCAPTCHA Enterprise"
                    AppCheckRuntimeState.isConfigured = true
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else if (BuildConfig.DEBUG) {
                    Log.w(TAG, "No debug token or recaptcha_site_key found; falling back to DebugAppCheckProviderFactory.")
                    appCheck.installAppCheckProviderFactory(
                        DebugAppCheckProviderFactory.getInstance(),
                        true
                    )
                    AppCheckRuntimeState.activeProvider = "Debug (Unregistered Fallback)"
                    AppCheckRuntimeState.isConfigured = true
                } else {
                    AppCheckRuntimeState.activeProvider = "Missing recaptcha_site_key"
                    Log.e(TAG, "recaptcha_site_key string resource not found or blank.")
                }
            }
        }
    } catch (e: Exception) {
        AppCheckRuntimeState.activeProvider = "Init error: ${e.localizedMessage}"
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

fun saveManualAppCheckDebugToken(context: Context, token: String): Boolean {
    val cleanToken = token.trim()
    if (!BuildConfig.DEBUG || cleanToken.length < 16) return false
    return try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val debugPrefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        debugPrefs.edit()
            .putString(DEBUG_SECRET_KEY, cleanToken)
            .putBoolean(VERIFIED_INTENT_TOKEN_KEY, true)
            .commit()
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
            DebugAppCheckProviderFactory.getInstance(),
            true
        )
        AppCheckRuntimeState.activeProvider = "Debug (Saved Token)"
        AppCheckRuntimeState.isConfigured = true
        true
    } catch (e: Exception) {
        Log.e(TAG, "Failed to save manual App Check debug token", e)
        false
    }
}

fun clearManualAppCheckDebugToken(context: Context): Boolean {
    if (!BuildConfig.DEBUG) return false
    return try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val debugPrefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        debugPrefs.edit()
            .remove(DEBUG_SECRET_KEY)
            .putBoolean(VERIFIED_INTENT_TOKEN_KEY, false)
            .commit()
        val resId = context.resources.getIdentifier(
            RECAPTCHA_SITE_KEY_RES,
            "string",
            context.packageName
        )
        val siteKey = if (resId != 0) context.getString(resId) else ""
        if (siteKey.isNotBlank()) {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                RecaptchaAppCheckProviderFactory.getInstance(siteKey),
                true
            )
            AppCheckRuntimeState.activeProvider = "reCAPTCHA Enterprise"
            AppCheckRuntimeState.isConfigured = true
        }
        true
    } catch (e: Exception) {
        Log.e(TAG, "Failed to reset App Check debug token", e)
        false
    }
}
