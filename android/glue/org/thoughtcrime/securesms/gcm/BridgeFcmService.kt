/*
 * The one piece of the port Firebase calls into.
 *
 * Every other half of push already exists in this tree: FcmUtil gets a token, registration puts it
 * in the body (`RegistrationRepository.getFcmToken`), the bridge stores it in `bridge_push_tokens`
 * and now sends a data-only message when an envelope lands, and FcmFetchManager drains the queue.
 * What was missing was the service Firebase delivers that message to, so a closed app had nothing
 * listening at all.
 *
 * Three rules this file keeps:
 *  - It posts no notification and names nothing. The notification the user sees is built by the
 *    notification layer from the decrypted message, and by Mazen's decision it reads as a health
 *    app. A push that said "message from X" would undo that in one line.
 *  - It does not fetch by itself. It hands off to FcmFetchManager, which already caps concurrent
 *    fetches and keeps a service alive for the length of one.
 *  - It never assumes an account. Firebase calls this service the moment the app is installed, long
 *    before anyone signs in, and `SignalStore.account` throws when the store holds no account: that
 *    was a NullPointerException on the first launch of every new install. Every read here goes
 *    through `registeredAccount()`, a token that arrives early is kept on the phone, and it is sent
 *    to the bridge as soon as an account exists.
 */
package org.thoughtcrime.securesms.gcm

import android.content.Context
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.signal.core.util.concurrent.SignalExecutors
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.BuildConfig
import org.thoughtcrime.securesms.keyvalue.AccountValues
import org.thoughtcrime.securesms.keyvalue.SignalStore

class BridgeFcmService : FirebaseMessagingService() {

  override fun onMessageReceived(message: RemoteMessage) {
    com.devicehealth.app.Trace.mark("fcm.received")
    if (registeredAccount() == null) {
      Log.i(TAG, "Push arrived before this install has an account; nothing to fetch.")
      return
    }

    /* the bridge sends android.priority=high, so this is normally true; a normal-priority push is
       still worth a fetch, it just does not get the fallback notification if the drain times out */
    val highPriority = message.priority == RemoteMessage.PRIORITY_HIGH
    Log.i(TAG, "Push received (high priority: $highPriority).")

    FcmFetchManager.startForegroundService(this)
    FcmFetchManager.enqueueFetch(this, highPriority)
  }

  /**
   * A rotated token is useless to the bridge until it is told, and the next send is what would be
   * lost. The bridge's route is `POST /v1/push/token` with the same Basic credentials every other
   * request carries. It runs off Firebase's thread; a failure only costs the next push, so it is
   * logged and dropped rather than retried here.
   *
   * The token is written to the phone before anything else, because the usual case for this call is
   * an install that has not signed in yet: the account is null, the token is still the one this
   * phone will use, and `flush` sends it the moment registration has finished.
   */
  override fun onNewToken(token: String) {
    storeToken(this, token)
    val account = registeredAccount()
    if (account == null) {
      Log.i(TAG, "New token kept on the phone; there is no account to report it for yet.")
      return
    }
    reportToken(token, account)
  }

  companion object {
    private val TAG = Log.tag(BridgeFcmService::class)
    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val CLIENT = OkHttpClient()
    private const val PREFS = "ph_push"
    private const val KEY_TOKEN = "fcm_token"

    /**
     * The account, or null when this install has none yet. `SignalStore.account` throws rather than
     * answering null when the store was never initialized, which is exactly the state Firebase calls
     * us in on a fresh install, so the read itself is guarded.
     */
    private fun registeredAccount(): AccountValues? {
      val account = runCatching { SignalStore.account }.getOrNull() ?: return null
      val registered = runCatching { account.isRegistered }.getOrDefault(false)
      return if (registered) account else null
    }

    private fun storeToken(context: Context, token: String) {
      runCatching {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
          .edit().putString(KEY_TOKEN, token).apply()
      }
    }

    private fun storedToken(context: Context): String? = runCatching {
      context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(KEY_TOKEN, null)
    }.getOrNull()

    private fun reportToken(token: String, account: AccountValues) {
      SignalExecutors.UNBOUNDED.execute {
        val code = report(token, account)
        if (code != 0) {
          Log.i(TAG, "Token reported to the bridge: HTTP $code")
        }
      }
    }

    /**
     * The bridge's token route, synchronously: the refresh job needs an answer to decide whether to
     * retry. Returns the HTTP status, or 0 when the call could not be made at all (no account, no
     * password, no network).
     */
    @JvmStatic
    fun reportTokenNow(context: Context, token: String): Int {
      if (token.isEmpty()) return 0
      storeToken(context, token)
      val account = registeredAccount() ?: return 0
      return report(token, account)
    }

    private fun report(token: String, account: AccountValues): Int {
      val aci = runCatching { account.aci }.getOrNull() ?: return 0
      val password = runCatching { account.servicePassword }.getOrNull()
      if (password.isNullOrEmpty()) return 0

      val url = BuildConfig.SIGNAL_URL.trimEnd('/') + "/v1/push/token"
      val body = JSONObject().put("token", token).toString().toRequestBody(JSON)

      return try {
        val request = Request.Builder()
          .url(url)
          .header("Authorization", Credentials.basic(aci.toString(), password))
          .post(body)
          .build()

        CLIENT.newCall(request).execute().use { response -> response.code }
      } catch (e: Exception) {
        Log.w(TAG, "Could not report the token to the bridge.", e)
        0
      }
    }

    /**
     * Called after registration: a token that arrived before there was an account is sent now, so
     * the first push after signing in is not lost. Quiet when there is nothing to send.
     */
    @JvmStatic
    fun flushStoredToken(context: Context) {
      val token = storedToken(context) ?: return
      val account = registeredAccount() ?: return
      reportToken(token, account)
    }
  }
}
