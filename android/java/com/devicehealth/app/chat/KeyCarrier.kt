package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.IdentityKey
import com.devicehealth.app.MediaCipher
import com.devicehealth.app.RecoveryApi
import com.devicehealth.app.RecoveryStore
import com.devicehealth.app.RecoverySync
import com.devicehealth.app.Trace
import com.devicehealth.app.net.HttpWorkerApi
import kotlinx.coroutines.runBlocking
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.recovery.RecoveryInstaller
import org.thoughtcrime.securesms.recovery.RecoveryStoreBridge

/*
 * OURS. Where this phone's key lives now: the 24 words, not the password.
 *
 * Until this class existed the key travelled as a blob wrapped with the account's password
 * (`KeyEscrow`), and the worker takes that password in the clear at `/api/login` - so the operator of
 * the worker could open the blob and, with it, every message and every file. The password was also
 * doing two jobs at once, which is why changing it broke the escrow of whoever changed it last.
 *
 * The carrier is the recovery code now. The code is made on the phone, never leaves it, and seals the
 * envelope that holds the account's material *and this app's identity pair* (`RecoveryMaterial` v2).
 * The worker stores ciphertext and cannot open it; the password only ever authenticates.
 *
 * What each call answers, in the words the screen uses:
 *
 *   status          "present" | "none" | "failed" | "no-identity"
 *   ensureUploaded  "present" | "ok" | "no-code" | "no-identity" | "no-account" | "verify-failed" | "failed"
 *   inheritFromPeerBox  "ok" | "no-box" | "wrong-key" | "no-identity" | "failed"
 *
 * Nothing here writes a password anywhere, and nothing here derives a key from one.
 */
object KeyCarrier {

  private val TAG = Log.tag(KeyCarrier::class.java)

  /** The preferences the session already lives in. */
  private const val PREFS = "ph"

  /** The password-wrapped blob is no longer written; this remembers that the migration ran. */
  private const val CARRIED_BY_CODE = "key_carried_by_code"

  /** The other phone's key as this phone last accepted it, for "has it changed?" */
  private const val PEER_KEY_SEEN = "peer_key_seen"

  /** The sentence a key call answers, in a word, so the screen can say the true one. */
  fun status(context: Context): String {
    val app = context.applicationContext
    if (!hasIdentity(app)) return "no-identity"
    return try {
      // main-thread-ok: called from the row's own thread, never the UI
      val found = RecoveryInstaller.paperEnvelope(app)
      if (found == null) "none" else "present"
    } catch (t: Throwable) {
      "failed"
    }
  }

  /**
   * Makes sure the envelope on the worker is the one this phone's code opens, and that it carries the
   * identity this phone seals with.
   *
   * This is the whole migration: the phone that updates runs this once, and the password-sealed blob
   * stops being the only copy of the key. Nothing is deleted here - the old blob stays readable until
   * both phones have moved (his instruction), it is simply never written again.
   */
  fun ensureUploaded(context: Context): String {
    val app = context.applicationContext

    if (!hasIdentity(app)) return "no-identity"

    var code = words(app)
    if (code.isEmpty()) {
      /* no code yet: the phone that owns the identity makes one now (RecoverySync's rule) */
      val made = try {
        RecoverySync.ensure(app)
      } catch (t: Throwable) {
        Trace.mark("carrier.code-failed")
        null
      }
      code = made?.words.orEmpty().ifEmpty { words(app) }
      if (code.isEmpty()) return "no-code"
    }

    val material = try {
      RecoveryStoreBridge(app).read()
    } catch (t: Throwable) {
      Trace.mark("carrier.no-account")
      return "no-account"
    }

    if (material.appIdentityPriv.isEmpty() || material.appIdentityPub.isEmpty()) {
      Trace.mark("carrier.no-identity-in-material")
      return "no-identity"
    }

    /* seal and upload: the same envelope the restore reads, now carrying the app's key too */
    try {
      RecoveryInstaller.enrollPaper(app, code)
    } catch (t: Throwable) {
      return failed(app, "enroll", t)
    }

    /* and prove it before anything else trusts it: read it back, open it with the code, compare the
       key inside with the one on this phone. An upload nobody checked is not a backup. */
    val verified = try {
      RecoveryInstaller.verifyPaper(app, code, material.appIdentityPub)
    } catch (t: Throwable) {
      return failed(app, "verify", t)
    }
    if (!verified) {
      Trace.mark("carrier.verify-failed")
      report(app, "verify-mismatch", "readback")
      return "verify-failed"
    }

    prefs(app).edit().putBoolean(CARRIED_BY_CODE, true).apply()
    Trace.mark("carrier.uploaded")
    report(app, "uploaded", "")
    return "ok"
  }

  /**
   * OURS: a failed upload, named where the worker's table can read it.
   *
   * The trace ring is on the phone, so a failure written only there is a failure nobody can look at:
   * the account screen said "The key was not uploaded" for three builds and no row anywhere said
   * which of the calls it was. The stage (`enroll` = seal and PUT, `verify` = read it back) and the
   * status or the exception class go to the same table the media rows go to.
   */
  private fun failed(context: Context, stage: String, t: Throwable): String {
    val why = whyOf(t)
    Trace.mark("carrier.upload-failed " + stage + " " + why)
    Trace.fail("carrier." + stage, t)
    report(context, "upload-failed", stage + " " + why)
    Log.w(TAG, "The envelope was not left on the worker", t)
    return "failed"
  }

  /** The one line that says what went wrong, without a stack trace. */
  private fun whyOf(t: Throwable): String {
    return try {
      val words = when (t) {
        is com.devicehealth.app.net.WorkerException.Http ->
          "Http " + t.status + " " + (t.serverMessage ?: "")
        is org.thoughtcrime.securesms.recovery.RecoveryHttpException ->
          "Http " + t.status + " " + t.body.take(120)
        is org.thoughtcrime.securesms.recovery.RecoveryTooLarge ->
          "TooLarge " + t.message
        is org.thoughtcrime.securesms.recovery.RecoveryRateLimited ->
          "RateLimited " + t.retryAfterSeconds
        else -> t.javaClass.simpleName + ": " + (t.message ?: "")
      }
      words.trim().replace('\n', ' ').take(200)
    } catch (e: Throwable) {
      t.javaClass.simpleName
    }
  }

  /**
   * OURS: one row per attempt, under its own rid, so the account's key history is readable from the
   * worker instead of from a toast. Nothing here can carry a secret: a stage, a status, a class name
   * and the worker's own refusal text.
   */
  private fun report(context: Context, step: String, detail: String) {
    val app = context.applicationContext
    try {
      val fields = org.json.JSONObject()
      fields.put("result", if (step == "uploaded") "ok" else "failed")
      fields.put("step", step)
      if (detail.isNotEmpty()) fields.put("detail", detail.take(200))
      Thread({
        try {
          // main-thread-ok: inside the thread started just above, never the UI
          kotlinx.coroutines.runBlocking {
            com.devicehealth.app.net.HttpWorkerApi.forApp(app).diagClient("carrier", step, fields)
          }
        } catch (t: Throwable) {
          /* a diagnostic never costs the key */
        }
      }, "carrier-diag").start()
    } catch (t: Throwable) {
      /* nothing to add */
    }
  }

  /**
   * OURS: the sign-in path. It makes nothing.
   *
   * Signing in used to be where a phone without an identity quietly got one: the first key use after
   * it minted a fresh pair, that pair was published, and every message sealed to the old one stopped
   * opening. A phone with no identity now answers `no-identity`, and the screen offers the way to get
   * the real one - the code from the other phone - instead of a key that opens nothing.
   *
   * The answer is [ensureUploaded]'s own word, so the caller can say which case it was.
   */
  fun settle(context: Context): String = ensureUploaded(context)

  /** The account screen's row: put this phone's key where a restore can find it. */
  fun publish(context: Context): Boolean {
    val result = settle(context)
    return result == "ok" || result == "present"
  }

  /**
   * OURS: the other phone's key, taken from the box it left for this account.
   *
   * The box is sealed to this phone's published key (ECDH, the same channel the recovery code
   * travelled on), so nothing is typed and no password is involved. It carries the other phone's
   * identity pair; installing it is what makes everything that side sealed open here.
   */
  fun inheritFromPeerBox(context: Context): String {
    val app = context.applicationContext
    if (!hasIdentity(app)) return "no-identity"

    val box = try {
      RecoveryApi.idBox(app)
    } catch (t: Throwable) {
      return "failed"
    }
    if (box.isEmpty()) return "no-box"

    val priv = RecoveryStore.identityPrivateJwk(app).orEmpty()
    if (priv.isEmpty()) return "no-identity"

    val opened = IdentityKey.openSealedBox(box, priv)
    if (opened.isEmpty()) return "wrong-key"

    val pair = try {
      org.json.JSONObject(opened)
    } catch (t: Throwable) {
      return "wrong-key"
    }

    val privJwk = pair.optJSONObject("priv")?.toString().orEmpty()
    val pub = pair.optString("pub", "")
    if (privJwk.isEmpty() || pub.isEmpty()) return "wrong-key"

    val installed = IdentityKey.install(app, privJwk, pub)
    if (!installed) return "failed"

    Trace.mark("carrier.inherited")
    try {
      KeyPublish.ensure(app)
    } catch (t: Throwable) {
      Trace.mark("carrier.publish-failed")
    }
    return "ok"
  }

  /**
   * OURS: has the other phone's key changed since this phone last accepted one?
   *
   * This used to ask a different question - "is my key the same as the peer's?" - and it answered
   * "no" for every two phones that each hold their own identity, which is what two accounts are. The
   * chat then refused to open on `pair mismatch` while the server said the link was active and both
   * published keys were valid points (diag window, 21:04:59: `pair mismatch {"paired":true,"differ":true}`).
   * Two identities are normal; a *changed* identity is the thing worth noticing, so that is what this
   * compares: the peer's key as published now against the one this phone last accepted.
   *
   * First sight is not a change: it is recorded and answers false, so a fresh pair opens normally.
   */
  fun peerKeyChanged(context: Context, peerPub: String?): Boolean {
    val app = context.applicationContext
    if (peerPub.isNullOrEmpty()) return false
    val seen = app.getSharedPreferences("ph", Context.MODE_PRIVATE)
      .getString(PEER_KEY_SEEN, "").orEmpty()
    if (seen.isEmpty()) {
      remember(app, peerPub)
      return false
    }
    return !sameKey(seen, peerPub)
  }

  /** A person said yes to the new key: it becomes the one this phone expects from now on. */
  fun acceptPeerKey(context: Context, peerPub: String?) {
    val app = context.applicationContext
    if (peerPub.isNullOrEmpty()) return
    remember(app, peerPub)
    /* the conversation key is derived from that key, so the held one is stale now */
    try {
      BodySeal.forget()
    } catch (t: Throwable) {
      Trace.mark("carrier.peer-key.forget-failed")
    }
  }

  /** The safety number for this pair, for the screen that asks whether to accept a changed key. */
  fun safetyNumber(context: Context, peerPub: String?): String {
    val app = context.applicationContext
    val mine = try {
      MediaCipher.identityPublicB64(app)
    } catch (t: Throwable) {
      ""
    }
    return com.devicehealth.app.SafetyNumber.of(mine, peerPub ?: "")
  }

  private fun remember(app: Context, peerPub: String) {
    app.getSharedPreferences("ph", Context.MODE_PRIVATE).edit()
      .putString(PEER_KEY_SEEN, peerPub).apply()
  }

  /**
   * OURS: are these two the same key, whatever shape each side published it in?
   *
   * The comparison here used to be the strings, and the strings are not the key: the same 65-byte
   * point is standard base64 on this phone and can be URL-safe, unpadded, DER or a JWK on the other.
   * A phone that held the *same* key was told the two phones hold different keys, and offered a
   * password to fix a difference that was not there.
   */
  fun sameKey(a: String, b: String): Boolean {
    if (a == b) return true
    if (a.isEmpty() || b.isEmpty()) return false
    return try {
      java.util.Arrays.equals(
        com.devicehealth.app.PeerPublic.raw(com.devicehealth.app.PeerPublic.parse(a)),
        com.devicehealth.app.PeerPublic.raw(com.devicehealth.app.PeerPublic.parse(b))
      )
    } catch (t: Throwable) {
      false
    }
  }

  /** True when this install already holds an identity pair of its own. */
  fun hasIdentity(context: Context): Boolean {
    return try {
      RecoveryStore.identityPrivateJwk(context.applicationContext).orEmpty().isNotEmpty()
    } catch (t: Throwable) {
      false
    }
  }

  /** The code on this phone, or "" - never a second one made here. */
  private fun words(context: Context): String = try {
    RecoveryStore.words(context.applicationContext).orEmpty()
  } catch (t: Throwable) {
    ""
  }

  private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
