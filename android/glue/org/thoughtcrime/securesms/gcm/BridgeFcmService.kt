/*
 * The one piece of the port Firebase calls into.
 *
 * Every other half of push already exists in this tree: FcmUtil gets a token, registration puts it
 * in the body (`RegistrationRepository.getFcmToken`), the bridge stores it in `bridge_push_tokens`
 * and now sends a data-only message when an envelope lands, and FcmFetchManager drains the queue.
 * What was missing was the service Firebase delivers that message to, so a closed app had nothing
 * listening at all.
 *
 * Two rules this file keeps:
 *  - It posts no notification and names nothing. The notification the user sees is built by the
 *    notification layer from the decrypted message, and by Mazen's decision it reads as a health
 *    app. A push that said "message from X" would undo that in one line.
 *  - It does not fetch by itself. It hands off to FcmFetchManager, which already caps concurrent
 *    fetches and keeps a service alive for the length of one.
 */
package org.thoughtcrime.securesms.gcm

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
import org.thoughtcrime.securesms.keyvalue.SignalStore

class BridgeFcmService : FirebaseMessagingService() {

  override fun onMessageReceived(message: RemoteMessage) {
    if (!SignalStore.account.isRegistered) {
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
   */
  override fun onNewToken(token: String) {
    val aci = SignalStore.account.aci
    val password = SignalStore.account.servicePassword
    if (aci == null || password.isNullOrEmpty()) {
      Log.w(TAG, "New token before an account exists; the registration call will carry it.")
      return
    }

    val url = BuildConfig.SIGNAL_URL.trimEnd('/') + "/v1/push/token"
    val body = JSONObject().put("token", token).toString().toRequestBody(JSON)

    SignalExecutors.UNBOUNDED.execute {
      try {
        val request = Request.Builder()
          .url(url)
          .header("Authorization", Credentials.basic(aci.toString(), password))
          .post(body)
          .build()

        CLIENT.newCall(request).execute().use { response ->
          Log.i(TAG, "Token reported to the bridge: HTTP ${response.code}")
        }
      } catch (e: Exception) {
        Log.w(TAG, "Could not report the token to the bridge.", e)
      }
    }
  }

  companion object {
    private val TAG = Log.tag(BridgeFcmService::class)
    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val CLIENT = OkHttpClient()
  }
}
