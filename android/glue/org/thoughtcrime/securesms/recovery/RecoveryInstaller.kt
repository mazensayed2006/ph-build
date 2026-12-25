/*
 * The entry point the app calls. This is what makes the feature real instead of a library: one call at
 * the end of registration, and one from "I already have an account".
 *
 *   RecoveryInstaller.enroll(context, passkeyPrf, paperCode)
 *   RecoveryInstaller.restoreWithPasskey(context, e164, passkeyPrf)
 *   RecoveryInstaller.restoreWithPaperCode(context, e164, paperCode)
 *
 * The server is the worker (`WorkerRecoveryServer`), the material comes from the store
 * (`RecoveryStoreBridge`), and the history comes back through `HistorySync.restore`.
 */
package org.thoughtcrime.securesms.recovery

import android.content.Context
import java.security.SecureRandom
import com.devicehealth.app.Trace
import com.devicehealth.app.net.HttpWorkerApi
import org.thoughtcrime.securesms.bridge.chatstore.RecoveryHistoryWiring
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
      /* The recovery routes are served by this app's own worker, the one `/api/...` talks to, not
         by the bridge: the bridge carries the chat protocol and has neither the media store nor the
         app's sessions, so a copy sent there is refused. The base therefore comes from the same
         place every `/api/...` call gets it. */
      baseUrl = HttpWorkerApi.appBaseUrl(context),
      basicAuth = {
        val account = SignalStore.account
        account.requireAci().toString() to account.servicePassword.orEmpty()
      },
      /* Two things can stand behind the Bearer header, and which one is present depends on the phone:
         a brand new one that just verified its number has the registration session kept here, and a
         reinstalled one that signed in with username and password has the app session and nothing
         else. The worker accepts both for the account's own envelope; the registration session is
         preferred because it is the narrower one. */
      sessionId = {
        val kept = prefs.getString(e164, "").orEmpty()
        if (kept.isNotEmpty()) kept else com.devicehealth.app.net.PrefsTokenStore(context).token().orEmpty()
      }
    )
  }

  /**
   * Enrols the 24 words this phone already shows. Called where the code first exists, so the code on
   * screen and the envelope on the server are the same code - two codes would be an account nobody
   * can recover.
   */
  fun enrollPaper(context: Context, paperCode: String): RecoveryEnvelope {
    val material = RecoveryStoreBridge(context).read()
    val server = server(context, material.e164)
    val envelope = RecoveryInstallFlow.enrollPaper(material, server, paperCode, SecureRandom())
    // the words also leave the value that proves them on a phone with no session, for a reset
    enrollVerifier(material, server, paperCode)
    // the chat store keeps appending to the snapshot from here on
    wireHistory(context, server, material)
    return envelope
  }

  /**
   * OURS: leaves the value that proves the 24 words, so a forgotten password can be replaced from
   * the signed-out screen.
   *
   * A failure here is not a failed enrolment: the envelope is what a restore needs, and this only
   * opens the reset path. It is sent again on every sign-in (`KeyCarrier.settle`), so a phone that
   * was offline for the first attempt catches up on the next one.
   */
  private fun enrollVerifier(material: RecoveryMaterial, server: RecoveryServer, paperCode: String): Boolean {
    return try {
      server.putVerifier(RecoveryVerifier.of(paperCode))
      true
    } catch (t: Throwable) {
      /* a wrong-length code, or a worker that would not take it: the reset path is what is missing,
         and the screen says so if it is ever reached */
      Trace.mark("recovery.verifier-failed")
      false
    }
  }

  /**
   * OURS: the history snapshot is wired after the envelope, and its failure must not undo the
   * enrolment.
   *
   * The envelope on the worker is the thing a restore needs, and at this point it is written. The
   * snapshot only decides whether messages already on the phone travel with it, and it is wired again
   * by the next enrolment or restore. Throwing here turned a store lookup into "enrolment failed" on a
   * screen where the enrolment had in fact succeeded, so the reason is traced and the call returns.
   */
  private fun wireHistory(context: Context, server: RecoveryServer, material: RecoveryMaterial) {
    try {
      RecoveryHistoryWiring.installFor(context, server, material)
    } catch (t: Throwable) {
      Trace.mark("recovery.wiring-failed " + t.javaClass.simpleName + " " + (t.message ?: ""))
    }
  }

  /** Called once, at the end of registration, with the PRF output and the 24 words on screen. */
  fun enroll(context: Context, passkeyPrf: ByteArray, paperCode: String): RecoveryMaterial {
    val material = RecoveryStoreBridge(context).read()
    val server = server(context, material.e164)
    RecoveryInstallFlow.enroll(material, server, passkeyPrf, paperCode, SecureRandom())
    enrollVerifier(material, server, paperCode)
    // the chat store keeps appending to the snapshot from here on
    wireHistory(context, server, material)
    return material
  }

  /** A fresh install with nothing but the phone number and the PRF bytes. */
  fun restoreWithPasskey(context: Context, e164: String, passkeyPrf: ByteArray): RecoveryMaterial {
    val server = server(context, e164)
    val material = RecoveryInstallFlow.restoreWithPasskey(e164, server, passkeyPrf, SecureRandom())
    RecoveryStoreBridge(context).write(material)
    wireHistory(context, server, material)
    return material
  }

  /** The Google account is gone, the 24 words are not. */
  fun restoreWithPaperCode(context: Context, e164: String, paperCode: String): RecoveryMaterial {
    val server = server(context, e164)
    val material = RecoveryInstallFlow.restoreWithPaperCode(e164, server, paperCode, SecureRandom())
    RecoveryStoreBridge(context).write(material)
    wireHistory(context, server, material)
    return material
  }

  /**
   * The restore a reinstalled phone can actually run: it signs in with its username and password,
   * the worker resolves the account from that session, and the 24 words open the envelope. No number
   * is named here because an app account's e164 may be the identity-path placeholder - the worker
   * takes it from the session and the client may not choose the row.
   */
  fun restoreWithPaperCodeFromSession(context: Context, paperCode: String): RecoveryMaterial {
    val server = server(context, "")
    val material = RecoveryInstallFlow.restoreWithPaperCode("", server, paperCode, SecureRandom())
    RecoveryStoreBridge(context).write(material)
    wireHistory(context, server, material)
    return material
  }

  /**
   * The written-code envelope this account has on the worker, or null.
   *
   * Read only: it asks the worker and changes nothing. The account row names the number, so the call
   * does not need the whole material - a phone whose Signal store is not filled in yet still gets an
   * answer instead of an exception.
   */
  fun paperEnvelope(context: Context): RecoveryEnvelope? {
    val e164 = SignalStore.account.requireE164()
    val server = server(context, e164)
    return server.envelopes(e164)
      .firstOrNull { it.envelope.suite == Suite.PAPER_CODE && it.envelope.purpose == Purpose.SELF }
      ?.envelope
  }

  /**
   * Proves the envelope on the worker is the one this code opens, and that it carries the key this
   * phone seals with.
   *
   * The migration is allowed to trust nothing it has not read back: an upload that was refused, a
   * worker that answered 200 and stored nothing, or a code that is not the one on this phone all look
   * the same from the sending side.
   */
  fun verifyPaper(context: Context, paperCode: String, expectAppPub: String): Boolean {
    if (paperCode.isEmpty() || expectAppPub.isEmpty()) return false
    return try {
      val envelope = paperEnvelope(context) ?: return false
      val key = RecoveryUnlock.keyFromPaperCode(paperCode, envelope)
      val material = RecoveryMaterial.parse(RecoveryEnvelope.open(envelope, key))
      material.appIdentityPub.isNotEmpty() && material.appIdentityPub == expectAppPub
    } catch (t: Throwable) {
      false
    }
  }

  /** After a restore: pull the history the old phone left behind. */
  fun restoreHistory(context: Context, material: RecoveryMaterial): List<HistoryRecord> =
    RecoveryInstallFlow.restoreHistory(server(context, material.e164), material)
}
