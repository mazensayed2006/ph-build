/*
 * Where the session token lives.
 *
 * The token is not a secret this app can keep to itself: the page keeps the same one in
 * `localStorage['ph_t']`, the watch service reads it from SharedPreferences to poll the worker, and
 * `NativeLogin` writes it where the page looks for it. So the store here is the same `ph`
 * SharedPreferences with the same two keys the rest of the app uses (`MainActivity` line 1247,
 * `WatchService` line 71): `token` and `base`. A second copy under a new name would be a second
 * session, and the two would drift apart the first time one of them expired.
 *
 * `base` is written by the page when it signs in (`syncWatch`, `src/app.js`), and it is what lets the
 * app follow the worker's address if it ever moves. When it is missing, the caller's fallback wins.
 */
package com.devicehealth.app.net

import android.content.Context

interface TokenStore {

  /** The stored token, or null when nobody is signed in. */
  fun token(): String?

  /** The worker address the page last used, or null when it has never written one. */
  fun baseUrl(): String?

  /** Stores [token], and [baseUrl] with it when one is given. */
  fun save(token: String, baseUrl: String?)

  /** Forgets the token. The base stays: it is where the app talks to, not who it is. */
  fun clear()
}

/** The app's own store: `ph` / `token` and `ph` / `base`, shared with the page and the services. */
class PrefsTokenStore(
  context: Context,
  private val prefsName: String = PREFS
) : TokenStore {

  private val appContext: Context = context.applicationContext

  private fun prefs() = appContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

  override fun token(): String? = prefs().getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() }

  override fun baseUrl(): String? = prefs().getString(KEY_BASE, null)?.takeIf { it.isNotBlank() }

  override fun save(token: String, baseUrl: String?) {
    val edit = prefs().edit().putString(KEY_TOKEN, token)
    if (!baseUrl.isNullOrBlank()) edit.putString(KEY_BASE, baseUrl)
    edit.apply()
  }

  override fun clear() {
    prefs().edit().remove(KEY_TOKEN).apply()
  }

  companion object {
    const val PREFS = "ph"
    const val KEY_TOKEN = "token"
    const val KEY_BASE = "base"
  }
}

/** For tests and for a one-shot call that has a token in hand and nothing to persist. */
class MemoryTokenStore(
  private var token: String? = null,
  private var base: String? = null
) : TokenStore {

  override fun token(): String? = token

  override fun baseUrl(): String? = base

  override fun save(token: String, baseUrl: String?) {
    this.token = token
    if (!baseUrl.isNullOrBlank()) this.base = baseUrl
  }

  override fun clear() {
    token = null
  }
}
