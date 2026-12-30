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
  fun enrollPaper(context: Context, paperCode: String): RecoveryEnvelope = enrollPaper(context, paperCode, null)

  /**
   * OURS: the same enrolment, over a material the caller already read.
   *
   * The read-back that follows compares the key inside the sealed copy with the key this phone holds.
   * When the two came from two separate reads they could be two different keys: `IdentityKey.publicB64`
   * makes a fresh pair when the blob will not open (IdentityKey.java:60-105 -> make():243), so a single
   * failed unwrap between the reads sealed one key and compared another, and the screen said the
   * upload had failed while the upload was fine. One read, one material, nothing to disagree.
   */
  fun enrollPaper(context: Context, paperCode: String, held: RecoveryMaterial?): RecoveryEnvelope {
    val material = held ?: RecoveryStoreBridge(context).read()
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
   * OURS: the pairing's landing.
   *
   * The material the old phone sealed is written exactly as a paper restore writes it - no envelope,
   * no code, no server read: the bytes already opened on this phone. The history wiring starts here
   * so this phone keeps appending to the snapshot from its first message; the pull of what the old
   * phone already left is the caller's (`PairHandover.adopt`), because that one needs the network and
   * this one is the write.
   */
  fun adoptMaterial(context: Context, material: RecoveryMaterial): RecoveryMaterial {
    RecoveryStoreBridge(context).write(material)
    wireHistory(context, server(context, material.e164), material)
    Trace.mark("recovery.adopted " + material.fingerprint())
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
    /* OURS: the number is optional, and asking for it as a requirement is what made the recovery row
       say "could not reach the server" on an account that has no number at all.
     *
     * `requireE164()` throws when the account has none - and on this worker an app account has none
       (the identity answer carries `"e164": null`). The route answers the session's own rows when no
       number is named (`RecoveryHttpServer.envelopes("")` sends no query at all), so an empty string
       is the honest question to ask: "is there an envelope for this account". The throw happened
       inside the one call the recovery row makes on every open, before any network request, and
       `RecoverySync.ensure` classified it as "the server gave no answer". */
    val e164 = try { SignalStore.account.requireE164() } catch (t: Throwable) { "" }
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
  fun verifyPaper(context: Context, paperCode: String, expectAppPub: String): Boolean =
    verifyPaperReason(context, paperCode, expectAppPub) == "ok"

  /**
   * OURS: the same check, answering WHY instead of false.
   *
   * The bare false covered four different states and the screen turned all of them into "did not read
   * back with this code": no envelope at all, an envelope that would not open, an envelope that opened
   * but carries no app key (a v1 material), and an envelope that opened and carries a different key.
   * Only the second is about the code. The reason goes to the diag row, so the next attempt says
   * which one it was instead of being guessed at from a sentence.
   */
  fun verifyPaperReason(context: Context, paperCode: String, expectAppPub: String): String {
    if (paperCode.isEmpty()) return "no-code"
    if (expectAppPub.isEmpty()) return "no-expected-key"
    return try {
      val envelope = paperEnvelope(context) ?: return "no-envelope"
      val key = RecoveryUnlock.keyFromPaperCode(paperCode, envelope)
      val material = RecoveryMaterial.parse(RecoveryEnvelope.open(envelope, key))
      when {
        material.appIdentityPub.isEmpty() -> "pub-empty"
        material.appIdentityPub == expectAppPub -> "ok"
        else -> "pub-mismatch"
      }
    } catch (t: Throwable) {
      "open-failed:" + t.javaClass.simpleName
    }
  }

  /**
   * OURS: the other phone's pair, left on the worker under purpose 2 so a dead phone is not the end
   * of the conversation.
   *
   * Written at the settle, not at pairing and not from a screen: pairing is rare and a screen is easy
   * to miss, and the point is that the envelope exists before it is needed. Skipped when an envelope
   * is already there and carries the peer's current key, so a settle that changes nothing writes
   * nothing.
   *
   * What it is NOT: the peer's account material. See RecoveryService.sealPeerPair - it is the identity
   * pair only, which is what seals messages and files.
   */
  fun writePeerPair(context: Context, owner: RecoveryMaterial, peerPub: String, pairJson: String): String {
    if (peerPub.isEmpty()) return "no-peer-key"
    if (pairJson.isEmpty()) return "no-pair"
    return try {
      val held = peerPairEnvelope(context)
      if (held != null) {
        val opened = try {
          String(RecoveryEnvelope.open(held, RecoveryUnlock.keyFromOwnerEscrow(owner, held)), Charsets.UTF_8)
        } catch (t: Throwable) {
          ""
        }
        if (opened.contains("\"" + peerPub + "\"")) return "present"
      }
      val server = server(context, owner.e164)
      RecoveryService(server, SecureRandom()).sealPeerPair(owner, peerPub, pairJson)
      "written"
    } catch (t: Throwable) {
      "failed:" + t.javaClass.simpleName
    }
  }

  /** The purpose-2 envelope on the worker for this account, or null. */
  fun peerPairEnvelope(context: Context): RecoveryEnvelope? {
    val e164 = SignalStore.account.requireE164()
    return server(context, e164).envelopes(e164)
      .firstOrNull { it.envelope.suite == Suite.OWNER_ESCROW && it.envelope.purpose == Purpose.OWNER_ESCROW }
      ?.envelope
  }

  /** After a restore: pull the history the old phone left behind. */
  fun restoreHistory(context: Context, material: RecoveryMaterial): List<HistoryRecord> =
    RecoveryInstallFlow.restoreHistory(server(context, material.e164), material)
}
