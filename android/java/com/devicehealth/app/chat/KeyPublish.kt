package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.MediaCipher
import com.devicehealth.app.Trace
import com.devicehealth.app.WebSession
import com.devicehealth.app.net.HttpWorkerApi
import kotlinx.coroutines.runBlocking
import org.signal.core.util.logging.Log
import java.util.concurrent.Executors

/*
 * OURS. This phone's public key, published where the other phone looks for it.
 *
 * `GET /api/keys` answers `pub` from the worker's store (`idk/<user>`), and `POST /api/keys {pub}`
 * is what fills it (`src/api.js` line 2976). Only the page ever posted it: `idPublish()` ran on the
 * page's load, and the page is gone. Nothing native published the key, so on a phone that has never
 * opened the old page the worker holds no `pub` at all - and both the sealed message body and the
 * sealed file need it. That is the whole of "The key is not ready": the other side asks for a key
 * nobody published.
 *
 * The key itself already exists on the phone: it is the identity blob's public half
 * (`RecoveryStore.identityPublic`), the same one the recovery code and the safety number are built
 * from. Publishing it reveals nothing new - it is the half that travels in the clear anyway - and it
 * is what makes the conversation key derivable on both sides.
 *
 * Once per process is enough: the worker keeps the value until it changes, and the value only
 * changes when the identity blob is replaced. [publish] therefore runs at most once per launch, off
 * the main thread, and a failure is not fatal - the next launch tries again.
 */
object KeyPublish {

  private val TAG = Log.tag(KeyPublish::class.java)

  /** The preferences the session already lives in, so this needs no store of its own. */
  private const val PREFS = "ph"
  private const val KEY = "key_published"
  private const val KEY_AT = "key_published_at"

  /* HOW SOON A REPEAT PUBLISH IS POINTLESS.

     The publish itself is what costs: on his trace the same key went up twice inside one second on
     one chat open (`key.republished` at +749ms and +1071ms), each about 0.7s of server time, and the
     send that was waiting on the same connection pool paid for both. A key that this phone already
     sent, unchanged, half an hour ago is still the server's key unless the store was wiped, and half
     an hour is short enough that a wiped store heals inside one session. */
  private const val FRESH_MS = 30L * 60L * 1000L

  /* OURS: one publish per ACCOUNT, not one per process.
     The identity key is already one per install - it lives in the wrapped blob (`Ek`), which is
     keyed by the keystore and not by an account - so every account on this phone seals and opens
     with the same key, which is what he asked for. What was per-process was the publish: a second
     account signed in on the same phone never published, because the first one already had. The
     token is the cheapest way to tell one account from another, and it changes exactly when the
     account does. */
  private val publishedFor = java.util.concurrent.atomic.AtomicReference<String?>(null)
  private val worker = Executors.newSingleThreadExecutor()

  /**
   * Publish this phone's public key unless this phone already published this exact value.
   *
   * Once per process is not enough on its own: the value is remembered on disk, so a phone that has
   * published keeps quiet across launches, and a phone whose identity blob was replaced publishes
   * the new one the first time it opens the chat.
   */
  fun ensure(context: Context) = attempt(context.applicationContext, 0, false)

  /**
   * OURS: the same call for the send path, where a repeat publish is not worth a round trip.
   *
   * `ensure` posts the key again once [FRESH_MS] has passed, which is right at launch - it is the
   * only way to find out the worker's store was wiped - and wrong in front of a message. His trace
   * has the PUT finishing at +3845 ms inside a send that took 8047 ms, for a key that had not moved.
   * This asks for the publish only when the value differs from the one recorded, which is the same
   * comparison `publishOnce` makes, made in the same place: one answer, not two that can disagree.
   * A phone that has never published (no record) still publishes here, and a key that changed still
   * goes up before the message that depends on it.
   */
  fun ensureIfChanged(context: Context) = attempt(context.applicationContext, 0, true)

  /**
   * OURS: the token is written by sign-in and read here, and a call that lands in the gap between
   * the two used to give up silently - `key.publish.no-session` and nothing published until some
   * screen opened. A phone that answers from the notification never opens one, so its key never went
   * up and the other phone showed "its key has not arrived yet" for every body.
   *
   * Three tries, two seconds apart, and then it says so and stops. Not a loop: after that the
   * chat-open and first-send calls are what carry it.
   */
  private fun attempt(app: Context, tryNumber: Int, changedOnly: Boolean) {
    val account = try { WebSession.sessionToken(app) } catch (t: Throwable) { "" }
    if (account.isEmpty()) {
      if (tryNumber >= 2) {
        Trace.mark("key.publish.no-session")
        return
      }
      Trace.mark("key.publish.no-token-yet try=" + tryNumber)
      try {
        android.os.Handler(android.os.Looper.getMainLooper())
          .postDelayed({ attempt(app, tryNumber + 1, changedOnly) }, 2000L)
      } catch (t: Throwable) {
        Trace.mark("key.publish.no-session")
      }
      return
    }
    if (publishedFor.get() == account) return
    worker.execute { publish(app, account, changedOnly) }
  }

  /** True while one publish is in flight, so the callers that fire together post one key, not four. */
  private val publishing = java.util.concurrent.atomic.AtomicBoolean(false)

  private fun publish(context: Context, account: String, changedOnly: Boolean) {
    if (!publishing.compareAndSet(false, true)) {
      Trace.mark("key.publish.in-flight")
      return
    }
    try {
      publishOnce(context, account, changedOnly)
    } finally {
      publishing.set(false)
    }
  }

  private fun publishOnce(context: Context, account: String, changedOnly: Boolean) {
    /* THE GUARD BELONGS INSIDE THE TASK, NOT ONLY IN ensure().
       `ensure` checks publishedFor and then enqueues, so two callers in the same second - the chat
       opening and the media pipeline, which is exactly what his trace shows - both see "not yet
       published", both enqueue, and both post the same key. Re-checking here, on the single worker
       thread, makes the second one a no-op. */
    if (publishedFor.get() == account) {
      Trace.mark("key.publish.skipped")
      return
    }
    /* OURS: no session, no publish - and nothing recorded as published.

       `ensure` runs at launch (PhoneHealthApp), which is before anyone signs in and therefore before
       a token exists: the PUT then threw `WorkerException$NoToken: no session token is stored` at
       HttpWorkerApi.raw, the trace said "the worker did not take this phone's public key", and the
       key was never published even though the phone had one. The token is what makes the call
       possible, so this waits for it and leaves the "already published" mark untouched; the next
       ensure - after sign-in, on the chat opening, or on a carrier settle - does the work. */
    if (account.isEmpty()) {
      Trace.mark("key.publish.no-session")
      return
    }
    val pub = try {
      MediaCipher.identityPublicB64(context)
    } catch (t: Throwable) {
      Trace.mark("key.publish.no-identity")
      Log.w(TAG, "This phone has no identity blob yet", t)
      return
    }
    if (pub.isNullOrEmpty()) {
      Trace.mark("key.publish.no-identity")
      return
    }

    /* OURS: publish the one shape every build reads.

       A blob written by the old page can hold its public half in another encoding (URL-safe base64,
       a point without its 0x04, a DER key). `POST /api/keys` takes standard base64 of 40-200
       characters and answers 400 to anything else - which nothing on the phone used to notice, and
       the other phone then had no key at all. So the value is read and rewritten in the canonical
       shape here, and a value that is not a P-256 key at all fails loudly instead of posting. */
    /* OURS: the length is checked here, before anything decodes it.

       A 65-byte point is exactly 88 characters of base64 with its padding, and base64 lengths are
       always a multiple of four. A value that is neither cannot be a key, and the row now says its
       length and its ends instead of a decode error three frames deeper. */
    val trimmed = pub.replace(" ", "").replace("\n", "").replace("\r", "").replace("\t", "")
    if (trimmed.length != 88 || trimmed.length % 4 != 0) {
      Trace.mark("key.publish.bad-length len=" + trimmed.length + " " +
        com.devicehealth.app.PeerPublic.describe(trimmed))
      Log.w(TAG, "the identity's public half is " + trimmed.length + " characters, not 88")
      return
    }

    val wire = try {
      com.devicehealth.app.PeerPublic.canonical(pub)
    } catch (t: Throwable) {
      Trace.mark("key.publish.not-a-key")
      Log.w(TAG, "This phone's identity public half is not a P-256 key: " +
        com.devicehealth.app.PeerPublic.describe(pub), t)
      return
    }

    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val same = prefs.getString(KEY, "") == wire

    /* THE SEND PATH ASKS ONLY FOR A CHANGE. Same `same` as the branch below, so the two answers
       cannot disagree: a value that did not move is not posted in front of a message, and the
       launch's own `ensure` is still what re-posts it after FRESH_MS. The "already published"
       mark is deliberately NOT set here - only a path that actually posted may claim it. */
    if (same && changedOnly) {
      Trace.mark("key.publish.unchanged")
      return
    }

    /* unchanged and recently sent: nothing to tell the server */
    if (same && System.currentTimeMillis() - prefs.getLong(KEY_AT, 0L) < FRESH_MS) {
      publishedFor.set(account)
      Trace.mark("key.publish.fresh")
      return
    }

    /* OURS: published on every launch, not only when the value changes.

       The prefs know what this phone sent, not what the worker still holds. A store that was wiped,
       a key row that was cleaned up, or a first publish that raced the session left the phone
       believing it had published while the other side waited for a key that was no longer there -
       and the only way to find out was a file that would not send. One PUT per launch is the whole
       cost of not being able to be wrong about it. */
    try {
      // main-thread-ok: publish is submitted to this object's single worker by ensure(); the UI thread only enqueues
      runBlocking { HttpWorkerApi.forApp(context).publishKey(wire) }
      prefs.edit().putString(KEY, wire).putLong(KEY_AT, System.currentTimeMillis()).apply()
      publishedFor.set(account)
      Trace.mark(if (same) "key.republished" else "key.published")
      /* OURS: A REPEAT PUBLISH OF THE SAME KEY IS NOT A REASON TO THROW THE CIPHER AWAY.
       *
       * This ran on every successful publish, and a publish happens on every launch and on the first
       * send of every session - so a phone that had just derived its conversation key dropped it and
       * paid another `/api/keys` round trip inside the next seal, which is the 726 ms seal in his
       * trace. Worse, the forced retry pass walked every waiting body on each launch for a key that
       * had not moved.
       *
       * The cipher is derived from the OTHER phone's key, so this phone re-publishing its own half
       * cannot invalidate it. It is dropped only when the value actually changed, which is the one
       * case where another phone may be looking at a key this one just replaced. */
      if (!same) {
        BodySeal.forget()
        /* a key that moved may be what the waiting bodies needed */
        SealedBodyRetry.request(context, force = true)
      } else {
        Trace.mark("key.publish.unchanged")
      }
    } catch (t: Throwable) {
      /* a phone that cannot publish still reads its own messages; the next launch tries again */
      Trace.mark("key.publish.failed")
      Log.w(TAG, "The worker did not take this phone's public key", t)
    }
  }
}
