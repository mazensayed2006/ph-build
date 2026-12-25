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

    return try {
      /* seal and upload: the same envelope the restore reads, now carrying the app's key too */
      RecoveryInstaller.enrollPaper(app, code)

      /* and prove it before anything else trusts it: read it back, open it with the code, compare the
         key inside with the one on this phone. An upload nobody checked is not a backup. */
      val verified = RecoveryInstaller.verifyPaper(app, code, material.appIdentityPub)
      if (!verified) {
        Trace.mark("carrier.verify-failed")
        return "verify-failed"
      }

      prefs(app).edit().putBoolean(CARRIED_BY_CODE, true).apply()
      Trace.mark("carrier.uploaded")
      "ok"
    } catch (t: Throwable) {
      /* the class, the message and the status when there is one: this path answered "failed" on a
         phone and nothing anywhere said which of the three calls it was */
      val why = if (t is com.devicehealth.app.net.WorkerException.Http)
        "Http " + t.status + " " + (t.serverMessage ?: "")
      else t.javaClass.simpleName + ": " + (t.message ?: "")
      Trace.mark("carrier.upload-failed " + why.trim().take(200))
      Trace.fail("carrier.upload", t)
      Log.w(TAG, "The envelope was not left on the worker", t)
      "failed"
    }
  }

  /** The sign-in path: the key is carried by the code, so signing in only has to make sure of it. */
  fun settle(context: Context): Boolean {
    val result = ensureUploaded(context)
    return result == "ok" || result == "present"
  }

  /** The account screen's row: put this phone's key where a restore can find it. */
  fun publish(context: Context): Boolean = settle(context)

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
   * OURS: do the two phones hold the same key?
   *
   * Compared against what the other account published, never against anything remembered here: a
   * phone that has been in use has an identity of its own, so "does this phone have a key" answers
   * the wrong question.
   */
  fun keysDiffer(context: Context): Boolean {
    val app = context.applicationContext
    val mine = try {
      MediaCipher.identityPublicB64(app)
    } catch (t: Throwable) {
      ""
    }
    if (mine.isNullOrEmpty()) return false

    val peer = try {
      // main-thread-ok: called from the chat's own check thread and from the form's thread, never the UI
      runBlocking { HttpWorkerApi.forApp(app).peerPublic() }
    } catch (t: Throwable) {
      return false
    }
    if (peer.isNullOrEmpty()) return false
    return peer != mine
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
