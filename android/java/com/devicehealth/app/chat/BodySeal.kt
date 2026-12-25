package com.devicehealth.app.chat

import android.content.Context
import android.util.Base64
import com.devicehealth.app.MediaCipher
import com.devicehealth.app.Trace
import com.devicehealth.app.attach.AttachmentSeal
import com.devicehealth.app.net.HttpWorkerApi
import kotlinx.coroutines.runBlocking
import java.nio.charset.StandardCharsets

/*
 * OURS. The words of a message, sealed before they leave the phone.
 *
 * The page used to do this in `ratchetSeal` (`src/app.js`, the version deleted in 1ac97121): a
 * Double Ratchet over the two identity keys, written as `E2:` + the ratchet message as JSON. That
 * code lived in the page and went with it, and nothing native replaced it, which is why the native
 * chat had no sealed body at all.
 *
 * Until the ratchet is ported (a separate piece of work, not this one) the body is sealed with the
 * key the app already derives for media: ECDH P-256 between this phone's identity key and the other
 * phone's, HKDF-SHA-256 with info `ph-conv-media-v1`. `MediaCipher` owns that derivation and the
 * envelope; this class only decides what a sealed body looks like on the wire:
 *
 *     "E3:" + base64url( 'E' 0x32 IV(12) AES-GCM(ciphertext||tag) )
 *
 * The bytes after the tag are the envelope `MediaCipher` already writes and reads, so the same code
 * opens a message and a file, and there is no second crypto implementation to keep in step.
 *
 * The three states a body can be in, and what the conversation does with each:
 *
 *  - ours (`E3:`): opened here. A body that will not open is shown as "cannot be opened", never as
 *    base64 noise - a wrong key and a tampered body look the same, and neither is a message.
 *  - the page's (`E2:`, `E1:`): the ratchet session and the passphrase key lived in the page, so
 *    these cannot be opened here at all. They are shown as "cannot be opened", which is the truth.
 *  - anything else: not sealed (an older row, or another kind's JSON), shown exactly as it is.
 *
 * The key costs one `/api/keys` call, so it is kept for [TTL_MS] rather than fetched per message: a
 * sync pass writes a page of rows and must not ask the worker for the same key once per row.
 */
object BodySeal {

  /** The tag on a body this build wrote. Distinct from the page's `E2:` on purpose: the two are
   *  different formats, and when the ratchet is ported it takes `E2:` back without a migration. */
  const val TAG = "E3:"

  /** The page's ratchet body: JSON for a Double Ratchet session this phone never had. */
  private const val LEGACY_RATCHET = "E2:"

  /** The page's passphrase-key body (0x31 inside): the key lived in the page's storage. */
  private const val LEGACY_PASSPHRASE = "E1:"

  private const val TTL_MS = 10 * 60 * 1000L

  private var cipher: MediaCipher? = null
  private var cipherAt = 0L

  /** True for a body this build sealed. */
  fun isOurs(body: String?): Boolean = body != null && body.startsWith(TAG)

  /** True for a body the page sealed, which this build cannot open. */
  fun isForeignSealed(body: String?): Boolean =
    body != null && (body.startsWith(LEGACY_RATCHET) || body.startsWith(LEGACY_PASSPHRASE))

  /** True for any body that is an envelope rather than words. */
  fun isSealed(body: String?): Boolean = isOurs(body) || isForeignSealed(body)

  /**
   * The body as it goes on the wire, or null when this phone cannot seal - no identity blob yet, or
   * the worker did not hand back the other phone's key. Null is a send that must not happen: the
   * alternative is the words sitting in the worker's database in the clear.
   */
  fun seal(context: Context, plain: String): String? {
    if (plain.isEmpty()) return null
    /* the password-derived key is what a phone signing in later can reproduce, so it seals */
    val device = MediaCipher.forDevice(context.applicationContext)
    val c = device ?: cipher(context.applicationContext) ?: return null
    val sealed = c.seal(plain.toByteArray(StandardCharsets.UTF_8)) ?: return null
    return TAG + Base64.encodeToString(sealed.bytes, Base64.URL_SAFE or Base64.NO_WRAP)
  }

  /**
   * The words inside [body], or null when they cannot be read on this phone.
   *
   * A body that is not an envelope is returned unchanged: that is the page's own rule, and it is
   * what keeps an old plain row readable instead of blank.
   */
  fun open(context: Context, body: String?): String? {
    if (body == null) return null
    if (!isOurs(body)) return if (isForeignSealed(body)) null else body

    val bytes = try {
      Base64.decode(body.substring(TAG.length), Base64.URL_SAFE or Base64.NO_WRAP)
    } catch (e: IllegalArgumentException) {
      Trace.mark("body.open.base64")
      return null
    }

    val envelope = AttachmentSeal.fromEnvelope(bytes)
    /* not the conversation envelope: nothing here can open it, and returning the bytes would put
       ciphertext on the screen */
    if (envelope.algorithm != AttachmentSeal.ALG_CONVERSATION) {
      Trace.mark("body.open.foreign")
      return null
    }

    val plain = openCipher(context.applicationContext, envelope, bytes) ?: run {
      Trace.mark("body.open.failed")
      return null
    }
    return String(plain, StandardCharsets.UTF_8)
  }

  /** A different conversation, or a fresh pairing: the key belongs to the old one. */
  fun forget() {
    synchronized(this) {
      cipher = null
      cipherAt = 0L
    }
  }

  /**
   * The conversation key, kept for [TTL_MS]. Both halves are needed: this phone's identity private
   * key (in the sealed blob the recovery code already reads) and the other phone's public key from
   * `GET /api/keys`.
   */
  private fun cipher(context: Context): MediaCipher? = synchronized(this) {
    val now = System.currentTimeMillis()
    val held = cipher
    if (held != null && now - cipherAt < TTL_MS) return held

    /* never on the main thread: deriving the key is one HTTP call (`/api/keys`), and a stalled
       request there froze the conversation for four and a half minutes once. A caller on the main
       thread gets "no key yet" and the next pass, off the UI, derives it. */
    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
      Trace.mark("body.key.main-thread")
      return null
    }

    val peer = try {
      // main-thread-ok: reached through BodySeal.seal from TextSendBridge.send, which runs on SignalExecutors.BOUNDED_IO
      runBlocking { HttpWorkerApi.forApp(context).peerPublic() }
    } catch (t: Throwable) {
      Trace.mark("body.key.call-failed")
      null
    }
    if (peer.isNullOrEmpty()) {
      Trace.mark("body.key.no-peer")
      return null
    }

    val made = MediaCipher.forPeer(context, peer)
    if (made != null) {
      cipher = made
      cipherAt = now
    }
    made
  }

  /**
   * The cipher a body is opened with: the password-derived key first, then the agreed one.
   *
   * His decision (Telegram 250549022) made the password the source of the key, so a phone that signs
   * in with the same password reads the same conversation - and the bodies and files already on the
   * worker, sealed with the agreed key, still open here through the second half of this.
   */
  private fun openCipher(context: Context, envelope: AttachmentSeal, sealed: ByteArray): ByteArray? {
    val device = MediaCipher.forDevice(context)
    val opened = device?.open(envelope)
    if (opened != null) return opened
    /* the agreed key is the only thing that can open what was sealed before the password existed */
    return cipher(context)?.open(envelope)
  }
}
