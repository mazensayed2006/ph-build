package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.MediaCipher
import com.devicehealth.app.Trace
import org.signal.core.util.logging.Log
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/*
 * OURS. The conversation key, derived from the password instead of agreed between two random keys.
 *
 * His decision (Telegram 250549022): the same password on any phone has to give the same key, so a
 * new phone signs in and can read what is already there, with no key to carry and no recovery code
 * to find. The old derivation - ECDH between this phone's random identity key and the other phone's
 * published one - is kept, but only as the way the messages already on the worker are opened. Read
 * the security note at the end of this comment before relying on it.
 *
 * What is derived:
 *
 *     K = PBKDF2WithHmacSHA256(password, "ph-conv-v2", 210_000, 32 bytes)
 *
 * The salt is a fixed, public string on purpose: both sides have to arrive at the same key without
 * anything travelling between them, and a per-account salt would have to be fetched before the
 * first message could be read. A fixed salt does not make the derivation weaker than the password
 * itself, which is the whole of the secret either way.
 *
 * Where it is kept: inside the same wrapped blob the identity lives in (`Ek`, one per install,
 * keyed by the Android Keystore), so two accounts on this phone read the same key - which is what
 * he asked for - and a phone that signs in later derives it again from the same password.
 *
 * SECURITY, stated where the code is, as he asked:
 *  - whoever knows the password can derive this key, and with it read every sealed message and file
 *    the worker holds. The password is the secret; nothing else is.
 *  - the worker is one of those who knows it: /api/login and /api/register take the password in the
 *    clear, so the operator of the worker can derive the same key. Secrecy against the server is
 *    given up by this scheme on purpose; what remains is secrecy against anyone without the
 *    password or the database.
 *  - the derived key is kept on the phone wrapped by the Keystore, so the phone's own storage is as
 *    strong as the lock on the device.
 */
object ConvKey {

  private val TAG = Log.tag(ConvKey::class.java)

  /** public and fixed: both sides must arrive at the same key with nothing travelling */
  private const val SALT = "ph-conv-v2"

  private const val ITERATIONS = 210_000

  private const val LENGTH_BITS = 256

  /** Derives the key from the password. Deliberately slow: call it off the UI thread. */
  @JvmStatic
  fun derive(password: String): ByteArray? {
    if (password.isEmpty()) return null
    return try {
      val spec = PBEKeySpec(password.toCharArray(), SALT.toByteArray(Charsets.UTF_8), ITERATIONS, LENGTH_BITS)
      SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } catch (t: Throwable) {
      Trace.mark("conv.key.failed")
      Log.w(TAG, "The conversation key could not be derived", t)
      null
    }
  }

  /** Derives and keeps the key in the wrapped blob. True when the blob now holds it. */
  @JvmStatic
  fun deriveAndStore(context: Context, password: String): Boolean {
    val app = context.applicationContext
    val key = derive(password) ?: return false
    val saved = MediaCipher.storeConvKey(app, key)
    if (saved) {
      Trace.mark("conv.key.stored")
      /* the key changed: nothing derived from the old one may be reused */
      BodySeal.forget()
    }
    return saved
  }

  /** The key this phone holds, or null when it has none (an older install, or a password never seen). */
  @JvmStatic
  fun load(context: Context): ByteArray? = MediaCipher.convKey(context.applicationContext)

  @JvmStatic
  fun has(context: Context): Boolean = load(context) != null
}
