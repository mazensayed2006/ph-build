package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.Ek
import com.devicehealth.app.IdentityKey
import com.devicehealth.app.MediaCipher
import com.devicehealth.app.Trace
import com.devicehealth.app.net.HttpWorkerApi
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.signal.core.util.logging.Log
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/*
 * OURS. One key for every phone, carried the way a passkey is.
 *
 * His decision (Telegram 250700063): the key that counts is the one this phone already has, and the
 * other phones inherit it rather than derive their own. So nothing here invents a key from a
 * password - the password only wraps the key that exists, and the wrapped copy waits on the worker
 * for the next phone to sign in with the same password.
 *
 *   this phone:  identity pair (id.priv, id.pub)  --AES-GCM-->  escrow blob  -> worker
 *   other phone: escrow blob --password--> identity pair  -> installed here, same key
 *
 * The wrapping key is PBKDF2WithHmacSHA256(password, "ph-kek-v1", 210_000, 32). The salt is fixed
 * and public because both phones have to arrive at the same wrapping key with nothing else to go on;
 * it does not add or remove strength beyond the password, which is the whole secret either way.
 *
 * What is escrowed is the identity pair itself - the same bytes the sealed blob holds under `id`.
 * Once a second phone installs it, everything else follows without a change: the conversation key is
 * ECDH between that pair and the other phone's published half, so both phones derive the same key
 * from the same material, and the messages already on the worker still open through that same path.
 *
 * SECURITY, stated where the code is, as he asked:
 *  - whoever has the password can open the escrowed blob, and with it read every sealed message and
 *    file on the worker.
 *  - the worker holds the blob and takes the password in the clear at /api/login, so the operator of
 *    the worker can do the same. Secrecy against the server is given up by this scheme on purpose;
 *    what remains is secrecy against anyone without the password or the database.
 */
object KeyEscrow {

  private val TAG = Log.tag(KeyEscrow::class.java)

  /** the field inside the wrapped blob that holds the identity pair */
  private const val ID = "id"

  private const val SALT = "ph-kek-v1"

  private const val ITERATIONS = 210_000

  private const val LENGTH_BITS = 256

  /** the version tag on the escrow blob, so a later format can be told apart */
  private const val VERSION = "1"

  /** The wrapping key. Deliberately slow: call it off the UI thread. */
  @JvmStatic
  fun kek(password: String): ByteArray? {
    if (password.isEmpty()) return null
    return try {
      val spec = PBEKeySpec(password.toCharArray(), SALT.toByteArray(Charsets.UTF_8), ITERATIONS, LENGTH_BITS)
      SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } catch (t: Throwable) {
      Trace.mark("escrow.kek.failed")
      Log.w(TAG, "The wrapping key could not be derived", t)
      null
    }
  }

  /** This phone's identity pair, wrapped with the password. Null when there is nothing to wrap. */
  @JvmStatic
  fun wrap(context: Context, password: String): String? {
    val app = context.applicationContext
    return try {
      val pair = identityPair(app) ?: return null
      val key = kek(password) ?: return null
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
      val ct = cipher.doFinal(pair.toString().toByteArray(Charsets.UTF_8))
      VERSION + ":" +
        android.util.Base64.encodeToString(cipher.iv, android.util.Base64.NO_WRAP) + ":" +
        android.util.Base64.encodeToString(ct, android.util.Base64.NO_WRAP)
    } catch (t: Throwable) {
      Trace.mark("escrow.wrap.failed")
      Log.w(TAG, "This phone's key could not be wrapped", t)
      null
    }
  }

  /** Opens an escrow blob and installs the pair it holds. True when this phone now uses that key. */
  @JvmStatic
  fun install(context: Context, password: String, blob: String): Boolean {
    val app = context.applicationContext
    return try {
      val parts = blob.split(":")
      if (parts.size != 3 || parts[0] != VERSION) return false
      val key = kek(password) ?: return false
      val iv = android.util.Base64.decode(parts[1], android.util.Base64.NO_WRAP)
      val ct = android.util.Base64.decode(parts[2], android.util.Base64.NO_WRAP)
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
      val pair = JSONObject(String(cipher.doFinal(ct), Charsets.UTF_8))
      val priv = pair.optString("priv", "")
      val pub = pair.optString("pub", "")
      if (priv.isEmpty() || pub.isEmpty()) return false
      installPair(app, pair)
    } catch (t: Throwable) {
      Trace.mark("escrow.install.failed")
      Log.w(TAG, "The escrowed key did not open", t)
      false
    }
  }

  /**
   * What a phone does when it signs in: inherit the key if one is waiting for this password, and
   * publish this phone's own pair as the escrowed copy so the next phone gets the same one.
   *
   * Inheriting comes first on purpose. A phone that has never had an identity of its own has nothing
   * to publish and must not invent one: the pair on the worker is the key every other phone already
   * uses, and taking it is the whole point. A phone that already has a pair keeps it - this install
   * is the source, not a follower.
   */
  @JvmStatic
  fun settle(context: Context, password: String): Boolean {
    val app = context.applicationContext
    val hadKey = hasIdentity(app)
    var inherited = false
    if (!hadKey) {
      try {
        // main-thread-ok: settle is called from the sign-in thread, never the UI
        val blob = runBlocking { HttpWorkerApi.forApp(app).escrowGet() }
        if (!blob.isNullOrEmpty()) {
          inherited = install(app, password, blob)
          if (inherited) Trace.mark("escrow.inherited")
        }
      } catch (t: Throwable) {
        Trace.mark("escrow.get.failed")
        Log.w(TAG, "The escrowed key could not be read", t)
      }
    }
    /* a pair exists now either way: publish it so the next phone inherits this one */
    val wrapped = wrap(app, password) ?: return inherited
    return try {
      // main-thread-ok: settle is called from the sign-in thread, never the UI
      runBlocking { HttpWorkerApi.forApp(app).escrowPut(wrapped) }
      Trace.mark(if (inherited) "escrow.inherited-and-kept" else "escrow.kept")
      true
    } catch (t: Throwable) {
      Trace.mark("escrow.put.failed")
      Log.w(TAG, "The wrapped key was not left on the worker", t)
      inherited
    }
  }

  /**
   * OURS: the other person's key, taken with their password typed once.
   *
   * The escrow belongs to the account that owns the key, and only that account's password opens it.
   * So the phone on the other side asks for that blob (`?peer=1`), opens it with the password typed
   * once on this screen, and installs the pair - which gives both phones the same key, because the
   * conversation key is ECDH over that pair. The typed password is used here and nowhere else: it is
   * not written to preferences, not kept in a field, and the KEK derived from it is not stored
   * either. What stays is the key it opened.
   *
   * @return true when the blob opened and this phone now uses that key.
   */
  @JvmStatic
  fun inheritFromPeer(context: Context, password: String): Boolean {
    val app = context.applicationContext
    if (password.isEmpty()) return false
    val blob = try {
      // main-thread-ok: called from the form's own thread, never the UI
      runBlocking { HttpWorkerApi.forApp(app).escrowGet(peer = true) }
    } catch (t: Throwable) {
      Trace.mark("escrow.peer-get.failed")
      Log.w(TAG, "The other account has left no key", t)
      return false
    }
    if (blob.isNullOrEmpty()) {
      Trace.mark("escrow.peer-empty")
      return false
    }
    val installed = install(app, password, blob)
    if (!installed) {
      Trace.mark("escrow.peer-wrong-password")
      return false
    }
    Trace.mark("escrow.peer-inherited")
    /* this phone's public half changed with the pair, so it is published again for this account:
       without it the other side keeps sealing to the key nobody holds any more */
    try {
      com.devicehealth.app.chat.KeyPublish.ensure(app)
    } catch (t: Throwable) {
      Trace.mark("escrow.peer-publish-failed")
    }
    return true
  }

  /**
   * OURS: do the two phones hold the same key?
   *
   * This is the question the whole inheritance hangs on, and it is not "does this phone have an
   * identity" - a phone that has been in use for a week has one, so it never asked, and the two
   * keys stayed different while everything sealed to the other one refused to open (his report,
   * 251107551: no password was ever asked for, and the media stayed frozen, the profile picture
   * with it). The comparison is against what the other account published (`GET /api/keys` -> `pub`,
   * `idk/<peer>` on the worker), not against anything remembered here.
   *
   * @return true only when the other account has published a key and it is not this phone's. A
   *         phone with no identity of its own, an unpaired account, or a call that did not answer
   *         all answer false: there is nothing to compare, and a prompt with no key behind it is
   *         worse than no prompt.
   */
  @JvmStatic
  fun keysDiffer(context: Context): Boolean {
    val app = context.applicationContext
    val mine = try {
      MediaCipher.identityPublicB64(app)
    } catch (t: Throwable) {
      Trace.mark("escrow.mine-failed")
      ""
    }
    if (mine.isNullOrEmpty()) return false
    val peer = try {
      // main-thread-ok: called from the chat's own check thread and from the form's thread, never the UI
      runBlocking { HttpWorkerApi.forApp(app).peerPublic() }
    } catch (t: Throwable) {
      Trace.mark("escrow.peer-key-call-failed")
      return false
    }
    if (peer.isNullOrEmpty()) return false
    return peer != mine
  }

  /** true when this install already holds an identity pair of its own */
  @JvmStatic
  fun hasIdentity(context: Context): Boolean {
    return try {
      val blob = Ek.load(context.applicationContext)
      if (blob.isEmpty()) return false
      val pair = JSONObject(blob).optJSONObject(ID) ?: return false
      pair.optString("priv", "").isNotEmpty() && pair.optString("pub", "").isNotEmpty()
    } catch (t: Throwable) {
      false
    }
  }

  private fun identityPair(context: Context): JSONObject? {
    return try {
      val blob = Ek.load(context)
      if (blob.isEmpty()) {
        /* nothing yet: make the one this phone will keep, so there is something to wrap */
        val pub = IdentityKey.publicB64(context)
        if (pub.isEmpty()) return null
        val again = Ek.load(context)
        if (again.isEmpty()) return null
        JSONObject(again).optJSONObject(ID)
      } else {
        val pair = JSONObject(blob).optJSONObject(ID)
        if (pair != null && pair.optString("priv", "").isNotEmpty()) return pair
        val pub = IdentityKey.publicB64(context)
        if (pub.isEmpty()) return null
        JSONObject(Ek.load(context)).optJSONObject(ID)
      }
    } catch (t: Throwable) {
      null
    }
  }

  /** Writes the pair into the blob, keeping the recovery words and everything else as they are. */
  private fun installPair(context: Context, pair: JSONObject): Boolean {
    return try {
      val blob = Ek.load(context)
      val root = if (blob.isEmpty()) JSONObject() else JSONObject(blob)
      root.put(ID, pair)
      if (!Ek.save(context, root.toString())) {
        Trace.mark("escrow.save.failed")
        return false
      }
      /* the key changed: nothing derived from the old one may be reused */
      BodySeal.forget()
      com.devicehealth.app.attach.MediaPipeline.installCipher { com.devicehealth.app.attach.NoCipher }
      /* and derive it again now, with the pair that was just installed: the conversation key is
         ECDH over it, so the next picture that opens uses the new one instead of waiting for the
         next launch. prepare() starts its own thread and is safe to repeat. */
      try {
        com.devicehealth.app.attach.MediaPipeline.prepare(context)
      } catch (t: Throwable) {
        Trace.mark("escrow.prepare-failed")
      }
      true
    } catch (t: Throwable) {
      Trace.mark("escrow.save.failed")
      false
    }
  }

}
