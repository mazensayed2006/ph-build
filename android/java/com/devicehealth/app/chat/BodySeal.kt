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
 *     "E4:" + base64url( 'E' 0x33 kind payloadNonce wrapNonce wrappedDEK AES-GCM(ciphertext||tag) )
 *
 * The bytes after the tag are the envelope `MediaCipher` already writes and reads, so the same code
 * opens a message and a file, and there is no second crypto implementation to keep in step.
 *
 * The three states a body can be in, and what the conversation does with each:
 *
 *  - ours (`E4:`, and `E3:` from the build before it): opened here. A body that will not open is
 *    shown as "cannot be opened", never as base64 noise - a wrong key and a tampered body look the
 *    same, and neither is a message.
 *  - the page's (`E2:`, `E1:`): the ratchet session and the passphrase key lived in the page, so
 *    these cannot be opened here at all. They are shown as "cannot be opened", which is the truth.
 *  - anything else: not sealed (an older row, or another kind's JSON), shown exactly as it is.
 *
 * The key costs one `/api/keys` call, so it is kept for [TTL_MS] rather than fetched per message: a
 * sync pass writes a page of rows and must not ask the worker for the same key once per row.
 */
object BodySeal {

  /** The tag on a body this build writes: a data key per message, wrapped by the conversation key. */
  const val TAG = "E4:"

  /**
   * OURS: the same envelope, with the two identity keys in both AADs (`0x34`).
   *
   * A body written when this phone could not name the row it belongs to. It still only opens in this
   * conversation, which is what the fingerprints buy, but it says nothing about which message it is.
   */
  const val TAG_BOUND_FP = "E6:"

  /**
   * OURS: the same envelope, bound to the row as well (`0x35`): kind, both identity fingerprints, and
   * the message's own client id, in both AADs.
   *
   * This is what every typed message is written with from this build on. The worker stores the
   * envelope and can serve it under any row it likes; without the row in the AAD that body opens as
   * genuine, and with it the open fails and the row says it could not be read.
   */
  const val TAG_BOUND_ROW = "E5:"

  /**
   * OURS: what the previous build wrote - the conversation key sealing the body itself.
   *
   * Still read, never written: every message sent before this build carries it, and re-sealing the
   * history is exactly what this phase does not do.
   */
  private const val LEGACY_OURS = "E3:"

  /** The page's ratchet body: JSON for a Double Ratchet session this phone never had. */
  private const val LEGACY_RATCHET = "E2:"

  /** The page's passphrase-key body (0x31 inside): the key lived in the page's storage. */
  private const val LEGACY_PASSPHRASE = "E1:"

  private const val TTL_MS = 10 * 60 * 1000L

  private var cipher: MediaCipher? = null
  private var cipherAt = 0L

  /** The published key the held cipher was derived from; what the seal path checks the pin against. */
  @Volatile
  private var lastPeerPub: String? = null

  /**
   * Why a sealed body did not open. The screen says the first two in words; the last three are states
   * this build cannot fix and does not pretend to.
   */
  enum class Reason {

    /** No identity on this phone yet, or the other phone has published no key: nothing to open with. */
    NO_KEY,

    /** A key exists and does not open this body: the two phones disagree, or the body was tampered. */
    WRONG_KEY,

    /** The page's Double Ratchet (`E2:`): the session lived in the page and went with it. */
    LEGACY_RATCHET,

    /** The page's passphrase key (`E1:`): the key lived in the page's storage. */
    LEGACY_PASSPHRASE,

    /** Not an envelope this build can read at all. */
    BAD_ENVELOPE,

    /**
     * OURS: a body bound to a row, on a row this phone cannot name.
     *
     * A body sealed from this build on carries its row's id in the AAD. If the page that carried it
     * has no id for the row, the body cannot be the body of that row - either the worker moved it or
     * it lost the field - and it stays shut. Unlike [WRONG_KEY] this can end by itself: the next page
     * that carries the id opens it.
     */
    NOT_THIS_ROW
  }

  /** What one body turned out to be. */
  sealed interface Open {

    /** Sealed, and the words came out. */
    data class Opened(val text: String) : Open

    /** Never sealed: words an older build or another kind of row left in the clear. */
    data object Plain : Open

    /** Sealed, and this phone cannot read it. [reason] is what the screen is allowed to say. */
    data class Locked(val reason: Reason) : Open
  }

  /**
   * The harness has no worker and no identity, so it installs its own reader and gets the same three
   * answers the real one gives. Null in every build that ships.
   */
  @Volatile
  var testReader: ((Context, String) -> Open)? = null

  /**
   * The harness has no identity (the blob is wrapped with an AndroidKeyStore key, and the test
   * keystore is not the phone's), so it installs its own cipher and gets the same three answers the
   * real one gives. Null in every build that ships, and when it is null nothing here is consulted:
   * `testCipher?.let` does not run, and `sealChecked` takes exactly the path it took before this
   * existed.
   *
   * The same shape as [testReader] on purpose - one convention for test hooks in this file, not two.
   * It cannot be reached from outside the process: there is no intent, preference or route that sets
   * it, and the only writer is a test in the harness package.
   */
  @Volatile
  var testCipher: ((Context, String?) -> Sealed)? = null

  /**
   * OURS: the peer-key call, replaced in tests. The same convention as [testReader] and [testCipher]:
   * one hook per thing this object asks the outside world for, so a test can count the asks and hold
   * one open without a network.
   */
  @Volatile
  var testPeerFetch: ((Context) -> String?)? = null

  /** True for a body this build sealed, or the previous build did. */
  fun isOurs(body: String?): Boolean =
    body != null && (body.startsWith(TAG) || body.startsWith(LEGACY_OURS)
      || body.startsWith(TAG_BOUND_ROW) || body.startsWith(TAG_BOUND_FP))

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
  fun seal(context: Context, plain: String): String? =
    (sealChecked(context, plain) as? Sealed.Ok)?.body

  /** The same seal, bound to the row this body is for (see [TAG_BOUND_ROW]). */
  fun seal(context: Context, plain: String, clientId: String?): String? =
    (sealChecked(context, plain, clientId) as? Sealed.Ok)?.body

  /** What a seal attempt produced: the body, or the reason there is none. */
  sealed interface Sealed {
    data class Ok(val body: String) : Sealed

    /** No identity, no peer key, or a key this phone cannot read: nothing to seal with yet. */
    data object NoKey : Sealed

    /**
     * The other phone's key moved and nobody accepted it. This is NOT "no key": the key is there and
     * it is not the one this phone last agreed to, so sealing to it would hand the words to a key the
     * person never accepted - which is exactly what an interception looks like from here.
     */
    data object KeyChanged : Sealed
  }

  /**
   * OURS: the pin decides what this phone seals to, not `/api/keys`.
   *
   * `cipher` takes whatever the worker answers and derives from it, so before this a substituted key
   * was used silently for as long as the cache lasted - the person saw the "not verified" bar and the
   * phone sealed to the new key anyway. Now a key that moved is refused at the seal, the caller says
   * so in its own sentence, and the accept flow (which calls `acceptPeerKey`) is the only way back.
   *
   * Opening is untouched: `inspect`/`open` derive from whatever the worker answers, so a body sealed
   * to the key this phone held before a change still opens, and the pin cannot lock history.
   */
  fun sealChecked(context: Context, plain: String): Sealed = sealChecked(context, plain, null)

  /**
   * OURS: the seal that also binds the body to its row.
   *
   * [clientId] is the row's own id - the same value the worker stores on the message and hands back,
   * which is why it can be in the AAD at all: the other phone reads it off the row and rebuilds the
   * same bytes. A caller that has no row yet passes null and gets an unbound body, exactly as before.
   */
  fun sealChecked(context: Context, plain: String, clientId: String?): Sealed {
    testCipher?.let { return it(context, clientId) }
    if (plain.isEmpty()) return Sealed.NoKey
    val app = context.applicationContext
    /* OURS (B1): THE SEAL DOES NOT WAIT ON THE NETWORK.
     *
     * `cipher(app)` here would fetch `/api/keys` when the held key is older than its TTL - a request
     * inside the act of sealing, so a send paid for it: his trace has a send whose seal sat behind a
     * stalled call while the composer waited. The key is now warmed when the chat opens
     * (`MediaPipeline.prepare`, which calls `BodySeal.cipherFor`), so by the time there are words to
     * seal it is already held. If it is not - the very first send of a chat, opened a second ago, or
     * a chat left open past the TTL with no traffic - this returns NoKey and the row is stored as
     * waiting, which is the path that already exists for a body with no key. A stored waiting row is
     * retried; a send stuck behind a request is a person watching a spinner. */
    val c = cipher(app, allowFetch = false) ?: run {
      /* NO KEY IS NOT THE END OF THE SEND: it is a reason to go and get one, off this thread, so
         the row that is stored as waiting has something to be sealed with on the next pass. Without
         this the seal would never fetch again, and a chat open past its TTL would store every send
         as waiting with nothing to warm the key - QA's caveat on B1, and it is a real one. */
      warm(app)
      return Sealed.NoKey
    }
    val peer = lastPeerPub ?: return Sealed.NoKey
    if (com.devicehealth.app.chat.KeyCarrier.peerKeyState(app, peer) !=
      com.devicehealth.app.chat.KeyCarrier.PeerKeyState.OK) {
      Trace.mark("body.seal.key-changed")
      return Sealed.KeyChanged
    }
    /* KIND_BODY: the kind rides inside both AADs, so this envelope cannot be presented as a file.
       The two identity fingerprints and, when there is one, the row's id ride there too: see
       `MediaCipher.seal(plain, kind, selfFp, clientId)` for what each binding closes. */
    val sealed = c.seal(
      plain.toByteArray(StandardCharsets.UTF_8),
      AttachmentSeal.KIND_BODY,
      MediaCipher.selfFingerprint(app),
      clientId
    ) ?: return Sealed.NoKey
    /* the tag says which binding was written, so the reader knows what it must rebuild */
    val tag = if (sealed.bytes.size > 1) sealed.bytes[1].toInt() and 0xff else 0
    val prefix = when (tag) {
      AttachmentSeal.TAG_CONVERSATION_ROW -> TAG_BOUND_ROW
      AttachmentSeal.TAG_CONVERSATION_FP -> TAG_BOUND_FP
      else -> TAG
    }
    Trace.mark("body.seal " + tag)
    return Sealed.Ok(prefix + Base64.encodeToString(sealed.bytes, Base64.URL_SAFE or Base64.NO_WRAP))
  }

  /**
   * The words inside [body], or null when they cannot be read on this phone.
   *
   * A body that is not an envelope is returned unchanged: that is the page's own rule, and it is
   * what keeps an old plain row readable instead of blank.
   */
  fun open(context: Context, body: String?): String? = open(context, body, null)

  /** OURS: the same read, told which row this body is supposed to be for (see [TAG_BOUND_ROW]). */
  fun open(context: Context, body: String?, clientId: String?): String? = when (val answer = inspect(context, body, clientId)) {
    is Open.Opened -> answer.text
    Open.Plain -> body
    is Open.Locked -> null
  }

  /**
   * The same read as [open], with the reason when it fails.
   *
   * The store needs the reason, not a bare null: "the key has not arrived" is a sentence that ends
   * when the key arrives, and "the key we have does not open this" is a different one. Before this
   * existed both were the same null and both became the same permanent sentence on the row.
   */
  /**
   * OURS. The same open, with the key this process already holds and no network call.
   *
   * The write path is where a message row is created, and it runs on the sync thread: a key fetch
   * there is a `/api/keys` round trip in front of every message. His trace (15:26) measured exactly
   * that - `media.key.ready SLOW +12746ms` under `BodySeal.inspect -> prepareBody -> write ->
   * MessageSync.sync` - so a reply waited on a key request before it could even be written down.
   *
   * With no key in hand the body is stored as waiting, exactly as it is for any other unopenable
   * envelope, and `SealedBodyRetry` opens it on its own pass. The row appears at once; the words
   * arrive a moment later instead of the message arriving twelve seconds late.
   */
  /**
   * OURS: THE ONE CIPHER HOLDER.
   *
   * The body path and the media path each derived the conversation key and each kept it, so one chat
   * open could hold two ciphers from two `/api/keys` answers - and when the peer's key moved, one of
   * them was refreshed and the other was not. This is the single accessor both use: derived once,
   * cached once, forgotten once (`forget`).
   *
   * Null means "not now": no identity, nothing published, a call that failed, or the main thread.
   * `KeyDiag.lastReason()` says which.
   */
  @JvmStatic
  fun cipherFor(context: Context): MediaCipher? = cipher(context.applicationContext, true)

  /** The same, with no network: what this process already holds, or null. */
  @JvmStatic
  fun heldCipherFor(context: Context): MediaCipher? = cipher(context.applicationContext, false)

  /** The published peer key the held cipher was derived from. Public data; used by the pin. */
  @JvmStatic
  fun heldPeerPublic(): String? = lastPeerPub

  /** Why the last derivation produced nothing, in KeyDiag's own words. Empty when one was made. */
  @JvmStatic
  fun cipherFailureReason(): String = KeyDiag.lastReason()

  @JvmStatic
  fun inspectHeld(context: Context, body: String?): Open = inspect(context, body, allowKeyFetch = false)

  /** OURS: the same open, told which row this body is supposed to be for. */
  @JvmStatic
  fun inspectHeld(context: Context, body: String?, clientId: String?): Open =
    inspect(context, body, clientId, allowKeyFetch = false)

  @JvmStatic
  fun inspect(context: Context, body: String?): Open = inspect(context, body, allowKeyFetch = true)

  /** OURS: the open that can rebuild a bound AAD, because it is told the row's id. */
  @JvmStatic
  fun inspect(context: Context, body: String?, clientId: String?): Open =
    inspect(context, body, clientId, allowKeyFetch = true)

  @JvmStatic
  fun inspect(context: Context, body: String?, allowKeyFetch: Boolean): Open =
    inspect(context, body, null, allowKeyFetch)

  @JvmStatic
  fun inspect(context: Context, body: String?, clientId: String?, allowKeyFetch: Boolean): Open {
    if (body == null) return Open.Locked(Reason.BAD_ENVELOPE)

    testReader?.let { return it(context, body) }

    if (!isOurs(body)) {
      return when {
        body.startsWith(LEGACY_RATCHET) -> Open.Locked(Reason.LEGACY_RATCHET)
        body.startsWith(LEGACY_PASSPHRASE) -> Open.Locked(Reason.LEGACY_PASSPHRASE)
        else -> Open.Plain
      }
    }

    /* the prefix of the build that wrote it: `E5:` (bound to the row), `E6:` (bound to the pair),
       `E4:` (the previous build) or `E3:` for anything already on the phone */
    val prefix = when {
      body.startsWith(TAG_BOUND_ROW) -> TAG_BOUND_ROW
      body.startsWith(TAG_BOUND_FP) -> TAG_BOUND_FP
      body.startsWith(TAG) -> TAG
      else -> LEGACY_OURS
    }
    val bytes = try {
      Base64.decode(body.substring(prefix.length), Base64.URL_SAFE or Base64.NO_WRAP)
    } catch (e: IllegalArgumentException) {
      Trace.mark("body.open.base64")
      return Open.Locked(Reason.BAD_ENVELOPE)
    }

    val envelope = AttachmentSeal.fromEnvelope(bytes)
    /* not the conversation envelope: nothing here can open it, and returning the bytes would put
       ciphertext on the screen. Both of ours count: `E4:` (a data key per message) and `E3:` (the
       conversation key on the body itself) are the same cipher underneath. */
    if (envelope.algorithm != AttachmentSeal.ALG_CONVERSATION &&
      envelope.algorithm != AttachmentSeal.ALG_CONVERSATION_WRAPPED
    ) {
      Trace.mark("body.open.foreign")
      return Open.Locked(Reason.BAD_ENVELOPE)
    }

    /* A BODY BOUND TO A ROW, ON A ROW WITH NO ID. Checked before any key is asked for: the answer
       does not depend on the key, and a round trip here is the twelve-second write path again. */
    if (prefix == TAG_BOUND_ROW && !MediaCipher.usableClientId(clientId)) {
      Trace.mark("body.open.no-client-id")
      return Open.Locked(Reason.NOT_THIS_ROW)
    }

    /* no cipher at all is the one failure that is worth waiting for: the key is derived from this
       phone's identity and the other phone's published key, and either half can arrive later */
    if (cipher(context.applicationContext, allowKeyFetch) == null) {
      Trace.mark("body.open.no-key")
      return Open.Locked(Reason.NO_KEY)
    }

    val plain = openCipher(context.applicationContext, envelope, bytes, clientId, allowKeyFetch) ?: run {
      Trace.mark("body.open.failed")
      return Open.Locked(Reason.WRONG_KEY)
    }
    return Open.Opened(String(plain, StandardCharsets.UTF_8))
  }

  /**
   * OURS: hand the holder a cipher that was derived somewhere else.
   *
   * The media path can derive a second key when a file does not open with the held one (either phone
   * re-minted its identity). That key is the conversation's from then on, and the body path has to
   * seal with it too - before this, the two paths could disagree about the key for the rest of the
   * session, and a picture and a message sent one after the other were sealed to different keys.
   */
  @JvmStatic
  fun adopt(made: MediaCipher) {
    synchronized(this) {
      cipher = made
      cipherAt = System.currentTimeMillis()
    }
    Trace.mark("body.cipher.adopted")
  }

  /** A different conversation, or a fresh pairing: the key belongs to the old one. */
  fun forget() {
    synchronized(this) {
      cipher = null
      cipherAt = 0L
      /* the accepted key is the one to use from the next seal on */
      lastPeerPub = null
    }
  }

  /* When the peer-key call last failed, 0 when it last worked. Read by the retry pass: a transport
     failure is a "try again shortly", not an attempt against the row. */
  @Volatile
  private var fetchFailedAt = 0L

  /** True when the last attempt to read the peer's key failed for a transport reason. */
  @JvmStatic
  fun keyFetchFailed(): Boolean {
    val at = fetchFailedAt
    return at > 0L && System.currentTimeMillis() - at < 5 * 60 * 1000L
  }

  /**
   * The conversation key, kept for [TTL_MS]. Both halves are needed: this phone's identity private
   * key (in the sealed blob the recovery code already reads) and the other phone's public key from
   * `GET /api/keys`.
   */
  /**
   * THE CACHE IS THE ONLY THING THE MONITOR PROTECTS.
   *
   * It used to protect the `/api/keys` call as well - the whole derivation sat inside
   * `synchronized(this)` and the network call went out from in there. Everything that touches the
   * key therefore queued behind whatever was fetching it: the send's seal, the chat-open
   * `MediaPipeline.prepare`, and `forget`/`adopt` from the publish. His trace shows what that costs -
   * a key derive on the `media-key` thread took 3.5 s while a send waited, and the send is the one
   * thing he can feel.
   *
   * So: read the cache under the monitor, fetch outside it, and make every caller waiting for the
   * same fetch join one call ([peerKeyOnce]) instead of starting its own. Nothing is held across a
   * network call, so a caller that needs no key (a held cipher, a `forget`, an `adopt`) never waits
   * for one that does.
   */
  private fun cipher(context: Context, allowFetch: Boolean = true): MediaCipher? {
    val now = System.currentTimeMillis()
    synchronized(this) {
      val held = cipher
      if (held != null && now - cipherAt < TTL_MS) return held
    }

    /* no fetch when the caller said so: the write path asks for a key it already has, and a body
       with no key is stored as waiting rather than held up behind a request */
    if (!allowFetch) {
      Trace.mark("body.key.not-held")
      KeyDiag.missing(context, "not-fetched")
      return null
    }

    /* never on the main thread: deriving the key is one HTTP call (`/api/keys`), and a stalled
       request there froze the conversation for four and a half minutes once. A caller on the main
       thread gets "no key yet" and the next pass, off the UI, derives it. */
    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
      Trace.mark("body.key.main-thread")
      KeyDiag.missing(context, "main-thread")
      return null
    }

    val peer = peerKeyOnce(context)
    if (peer.isNullOrEmpty()) {
      /* the call itself failed: [peerKeyOnce] already said so and recorded when */
      if (fetchFailedAt == 0L) {
        Trace.mark("body.key.no-peer")
        /* the other phone has published nothing: nothing to derive from, and no cipher call is made */
        KeyDiag.missing(context, "no-peer-key")
      }
      return null
    }

    synchronized(this) {
      /* ANOTHER THREAD MAY HAVE FINISHED THIS WHILE WE WAITED ON THE FLIGHT: take its cipher rather
         than deriving a second one from the same key */
      val again = cipher
      val madeAt = System.currentTimeMillis()
      if (again != null && madeAt - cipherAt < TTL_MS) return again

      /* which published key this cipher belongs to: the seal path asks the pin about exactly this
         value, so a key that moved after the cache was filled is caught at the next seal */
      lastPeerPub = peer

      val made = MediaCipher.forPeer(context, peer)
      if (made != null) {
        cipher = made
        cipherAt = madeAt
      } else {
        /* a peer key was there and the derivation still produced nothing: say which half was missing */
        val reason = when {
          !com.devicehealth.app.RecoveryStore.hasIdentity(context) -> "no-identity"
          com.devicehealth.app.RecoveryStore.identityPrivateJwk(context).orEmpty().isEmpty() -> "identity-unavailable"
          else -> "no-cipher"
        }
        KeyDiag.missing(context, reason)
      }
      return made
    }
  }

  /* ONE `/api/keys` IN FLIGHT FOR THE WHOLE PROCESS.

     Two callers that want the key at the same moment - the send's seal and the chat-open prepare are
     exactly that pair - used to serialise behind the object monitor and each pay their own round
     trip. One [java.util.concurrent.FutureTask] is published here; whoever arrives first runs it on
     its own thread, and everyone else joins it with `get()`. No pool, no lock held across the call,
     and the count of `/api/keys` requests for a burst of callers is one. */
  private val peerFlightLock = Any()
  @Volatile
  private var peerFlight: java.util.concurrent.FutureTask<String?>? = null

  /** How long a caller that joined someone else's fetch waits for it before giving up on this pass. */
  private const val PEER_FETCH_WAIT_MS = 30_000L

  private fun peerKeyOnce(context: Context): String? {
    val hook = testPeerFetch
    val task: java.util.concurrent.FutureTask<String?>
    synchronized(peerFlightLock) {
      val running = peerFlight
      if (running != null && !running.isDone) {
        task = running
      } else {
        task = java.util.concurrent.FutureTask<String?> {
          if (hook != null) {
            hook(context)
          } else {
            // main-thread-ok: reached through BodySeal.seal from TextSendBridge.send, which runs on SignalExecutors.BOUNDED_IO, and refused on the main thread above
            runBlocking { HttpWorkerApi.forApp(context).peerPublic() }
          }
        }
        peerFlight = task
      }
    }
    /* the first caller here runs it; a second one returns from run() at once and waits below */
    task.run()
    return try {
      task.get(PEER_FETCH_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
    } catch (t: Throwable) {
      Trace.mark("body.key.call-failed")
      /* A CALL THAT FAILED IS NOT A KEY THAT DOES NOT EXIST. The retry pass counted this as an
         attempt against the row, so a body that could not be opened because the phone was offline
         was pushed down the backoff (a minute, five, half an hour, two hours, six) for a reason that
         says nothing about the key. Recorded here so the pass can tell the two apart. */
      fetchFailedAt = System.currentTimeMillis()
      KeyDiag.missing(context, "call-failed")
      null
    }
  }

  /** OURS: the flight itself, for a test that counts fetches. Same convention as [testPeerFetch]. */
  @JvmStatic
  fun peerKeyOnceForTest(context: Context): String? = peerKeyOnce(context)

  /** A burst of sends starts one warm, not ten. */
  @Volatile
  private var warmAt = 0L

  /* BodySeal is a standalone object, so a const lives on the object itself: a companion is not
     applicable inside one, and that is what the compile gate named at line 497. Same constant, same
     value, same access - the object's own member instead of a companion holding it. */
  private const val WARM_MIN_GAP_MS = 30_000L

  /**
   * OURS: fetch the conversation key in the background, once, and then ask the retry pass to take
   * the rows that were waiting for it.
   *
   * The seal itself never waits on the network (B1); this is the other half of that bargain. A chat
   * left open past [TTL_MS] with no traffic has no held key, so the next send is stored as waiting -
   * and this is what turns "waiting" back into "sent" without him closing and reopening the chat.
   * The pass it asks is [SealedBodyRetry], which ChatSync already drives on the polling loop and
   * KeyPublish drives after a publish; asking it here means the retry happens in seconds rather than
   * at the next poll.
   */
  fun warm(context: Context) {
    val now = System.currentTimeMillis()
    synchronized(this) {
      if (now - warmAt < WARM_MIN_GAP_MS) return
      warmAt = now
    }
    val app = context.applicationContext
    Trace.mark("body.key.warm")
    org.signal.core.util.concurrent.SignalExecutors.BOUNDED_IO.execute {
      try {
        cipher(app, allowFetch = true)
        com.devicehealth.app.chat.SealedBodyRetry.request(app, refreshPeerKey = true, force = true)
      } catch (t: Throwable) {
        Trace.mark("body.key.warm-failed")
      }
    }
  }

  /**
   * The cipher a body is opened with: the one conversation key.
   *
   * It is derived, not stored: ECDH between this phone's identity key and the other phone's, then
   * HKDF (`MediaCipher`). The password does not produce it - the password only wraps the identity
   * key in the escrow blob, so a phone that signs in with the same password gets the same identity
   * key back, and therefore the same conversation key. There is no second, password-derived key
   * here to fall back on, and nothing sealed on the worker needs one.
   */
  private fun openCipher(context: Context, envelope: AttachmentSeal, sealed: ByteArray, clientId: String? = null, allowFetch: Boolean = true): ByteArray? {
    return cipher(context, allowFetch)?.open(envelope, MediaCipher.selfFingerprint(context), clientId)
  }
}
