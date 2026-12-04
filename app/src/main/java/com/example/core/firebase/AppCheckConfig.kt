package com.example.core.firebase

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckConfig"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val EXTRA_APPCHECK_DEBUG_TOKEN = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

@Volatile private var appCheckConfigured = false

/**
 * Configures Firebase App Check before any Firebase SDK operations. Must be invoked from
 * [com.example.MainActivity.onCreate] before `setContent` or ViewModel access.
 */
fun configureAppCheck(context: Context, intent: Intent?) {
  if (appCheckConfigured) return
  try {
    if (FirebaseApp.getApps(context).isEmpty()) {
      FirebaseApp.initializeApp(context)
    }
    if (BuildConfig.DEBUG) {
      val debugToken = intent?.getStringExtra(EXTRA_APPCHECK_DEBUG_TOKEN)
      if (!debugToken.isNullOrBlank()) {
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val prefsName = "$DEBUG_STORE_PREFIX$persistenceKey"
        // Must use synchronous commit() so the provider reads the token immediately.
        context
          .getSharedPreferences(prefsName, Context.MODE_PRIVATE)
          .edit()
          .putString(DEBUG_SECRET_KEY, debugToken)
          .commit()
      }
      FirebaseAppCheck.getInstance()
        .installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
    } else {
      val siteKeyResId =
        context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
      val siteKey = if (siteKeyResId != 0) context.getString(siteKeyResId) else ""
      if (siteKey.isNotBlank()) {
        FirebaseAppCheck.getInstance()
          .installAppCheckProviderFactory(RecaptchaAppCheckProviderFactory.getInstance(siteKey))
      } else {
        Log.e(TAG, "Missing recaptcha_site_key resource; skipping release App Check provider")
      }
    }
    appCheckConfigured = true
  } catch (e: Exception) {
    // Gracefully allow local JVM Robolectric tests where Firebase may be uninitialized.
    Log.e(TAG, "Firebase App Check initialization skipped", e)
  }
}
