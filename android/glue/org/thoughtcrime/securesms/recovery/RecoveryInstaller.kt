/*
 * The entry point the app calls. This is what makes the feature real instead of a library: one call at
 * the end of registration, and one from "I already have an account".
 *
 *   RecoveryInstaller.enroll(context, passkeyPrf, paperCode)
 *   RecoveryInstaller.restoreWithPasskey(context, e164, passkeyPrf)
 *   RecoveryInstaller.restoreWithPaperCode(context, e164, paperCode)
 *   RecoveryInstaller.restoreWithTempCode(context, e164, code)
 *
 * The server is the worker (`WorkerRecoveryServer`), the material comes from the store
 * (`RecoveryStoreBridge`), and the history comes back through `HistorySync.restore`.
 */
package org.thoughtcrime.securesms.recovery

import android.content.Context
import java.security.SecureRandom
import org.thoughtcrime.securesms.BuildConfig
import org.thoughtcrime.securesms.keyvalue.SignalStore

object RecoveryInstaller {

  private const val PREFS = "ph-recovery-session"

  /** Where the app keeps the session id the worker issued when this number was verified. */
  fun rememberSession(context: Context, e164: String, sessionId: String) {
    context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      .edit().putString(e164, sessionId).apply()
  }

  private fun server(context: Context, e164: String): RecoveryServer {
    val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    return WorkerRecoveryServer(
      baseUrl = BuildConfig.SIGNAL_URL,
      basicAuth = {
        val account = SignalStore.account
        account.requireAci().toString() to account.servicePassword.orEmpty()
      },
      sessionId = { prefs.getString(e164, "").orEmpty() }
    )
  }

  /** Called once, at the end of registration, with the PRF output and the 24 words on screen. */
  fun enroll(context: Context, passkeyPrf: ByteArray, paperCode: String): RecoveryMaterial {
    val material = RecoveryStoreBridge(context).read()
    RecoveryService(server(context, material.e164), SecureRandom()).enroll(material, passkeyPrf, paperCode)
    return material
  }

  /** A fresh install with nothing but the phone number and the PRF bytes. */
  fun restoreWithPasskey(context: Context, e164: String, passkeyPrf: ByteArray): RecoveryMaterial {
    val material = RecoveryService(server(context, e164), SecureRandom()).restoreWithPasskey(e164, passkeyPrf)
    RecoveryStoreBridge(context).write(material)
    return material
  }

  /** The Google account is gone, the 24 words are not. */
  fun restoreWithPaperCode(context: Context, e164: String, paperCode: String): RecoveryMaterial {
    val material = RecoveryService(server(context, e164), SecureRandom()).restoreWithPaperCode(e164, paperCode)
    RecoveryStoreBridge(context).write(material)
    return material
  }

  /** The owner's code: eight characters, one hour, one use. */
  fun restoreWithTempCode(context: Context, e164: String, code: String): RecoveryMaterial {
    val material = RecoveryService(server(context, e164), SecureRandom()).peerClaimTemp(e164, code)
    RecoveryStoreBridge(context).write(material)
    return material
  }

  /** After a restore: pull the history the old phone left behind. */
  fun restoreHistory(context: Context, material: RecoveryMaterial): List<HistoryRecord> =
    HistorySync.restore(server(context, material.e164), material)
}
