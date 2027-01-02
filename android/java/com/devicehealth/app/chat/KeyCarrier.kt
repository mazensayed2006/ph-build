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

  /* the other phone's key as this phone last accepted it, and the one a person refused: both are
     per account, so their names carry the account's hash (see `seenKey`/`refusedKey`) */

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

    /* seal and upload: the same envelope the restore reads, now carrying the app's key too. The
       material is the one read above, passed in, so the copy that is sealed and the key it is
       compared with below cannot be two different reads of a value that is allowed to change. */
    try {
      RecoveryInstaller.enrollPaper(app, code, material)
    } catch (t: Throwable) {
      return failed(app, "enroll", t)
    }

    /* and prove it before anything else trusts it: read it back, open it with the code, compare the
       key inside with the one on this phone. An upload nobody checked is not a backup.
       The answer is a reason, not a boolean: "it would not open" is about the code, "it opened with
       another key" is about the key, and the two need different sentences and different next steps. */
    val reason = try {
      RecoveryInstaller.verifyPaperReason(app, code, material.appIdentityPub)
    } catch (t: Throwable) {
      return failed(app, "verify", t)
    }
    if (reason != "ok") {
      Trace.mark("carrier.verify " + reason)
      report(app, "verify-" + reason.substringBefore(':'), reason)
      return when {
        reason.startsWith("no-envelope") -> "verify-no-envelope"
        reason.startsWith("pub-mismatch") || reason.startsWith("pub-empty") -> "verify-other-key"
        else -> "verify-failed"
      }
    }

    prefs(app).edit().putBoolean(CARRIED_BY_CODE, true).apply()
    /* OURS: and the other phone's pair, under purpose 2, so a dead phone does not end the
       conversation. Written here - at the settle - because pairing is rare and a screen is easy to
       miss. It is the identity pair only, deliberately not the peer's whole account material:
       nothing here holds the peer's password or database secret. */
    escrowPeerPair(app, material)
    Trace.mark("carrier.uploaded")
    report(app, "uploaded", "")
    return "ok"
  }

  /**
   * OURS: leaves the other phone's pair on the worker so the owner can get it back after that phone
   * dies. Nothing is written when an envelope is already there and carries the peer's current key.
   *
   * The pair comes from the sealed box the other phone left for this one (`RecoveryApi.idBox`), opened
   * with this phone's private key - the same box the "use its key" row takes its pair from. A box that
   * does not open is not an error here: it means the two phones are not on the same key yet, and the
   * settle still succeeded at what it was asked to do.
   */
  private fun escrowPeerPair(context: Context, owner: org.thoughtcrime.securesms.recovery.RecoveryMaterial) {
    try {
      val box = RecoveryApi.idBox(context)
      if (box.isEmpty()) {
        Trace.mark("carrier.peer-pair.no-box")
        return
      }
      val priv = RecoveryStore.identityPrivateJwk(context).orEmpty()
      if (priv.isEmpty()) {
        Trace.mark("carrier.peer-pair.no-identity")
        return
      }
      val opened = IdentityKey.openSealedBox(box, priv)
      if (opened.isEmpty()) {
        Trace.mark("carrier.peer-pair.wrong-key")
        return
      }
      val pair = try {
        org.json.JSONObject(opened)
      } catch (t: Throwable) {
        Trace.mark("carrier.peer-pair.unreadable")
        return
      }
      val peerPub = pair.optString("pub", "")
      val privJwk = pair.optJSONObject("priv")
      if (peerPub.isEmpty() || privJwk == null) {
        Trace.mark("carrier.peer-pair.incomplete")
        return
      }
      val pairJson = org.json.JSONObject().put("priv", privJwk).put("pub", peerPub).toString()
      val answer = org.thoughtcrime.securesms.recovery.RecoveryInstaller.writePeerPair(context, owner, peerPub, pairJson)
      Trace.mark("carrier.peer-pair." + answer.substringBefore(':'))
      if (answer != "present") report(context, "peer-pair-" + answer.substringBefore(':'), answer)
    } catch (t: Throwable) {
      Trace.mark("carrier.peer-pair.failed " + t.javaClass.simpleName)
    }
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
  fun settle(context: Context): String {
    val app = context.applicationContext
    ensureAccountIdentity(app)

    if (!hasIdentity(app)) {
      /* OURS: what a phone with no identity may take, and what it must not make.
       *
       * Nothing on the account is adoptable from here. The sealed id box opens only with a private
       * key this phone does not have, and the paper envelope opens only with the 24 words, so a
       * phone with neither can only be given a key by the code (the restore), never by a sign-in.
       *
       * So the question is only whether making one here would break something:
       *   - a key is published for this account: it would. Every other phone seals to it, and a new
       *     pair here replaces it silently. This phone says where the key comes from instead;
       *   - nothing is published: making one breaks nothing, and this phone owns the pair;
       *   - the worker could not be asked: nothing is made on a guess, and the screen asks the
       *     person - the one case where "make a new key" is offered without knowing. */
      val verdict = decideWithoutIdentity(
        hasIdentity = { hasIdentity(app) },
        publishedKeyState = { publishedKeyState(app) },
        mint = { mintIdentity(app) }
      )
      if (verdict != MINTED) return verdict
    }
    return ensureUploaded(context)
  }

  /**
   * OURS: the decision a phone with no identity takes, with its three inputs handed in.
   *
   * The three reads are passed as lambdas for one reason: the window between them is the defect this
   * function exists to close, and a window can only be tested if the test can decide when each read
   * happens. See `IdentityDecisionTest`, which drives the interleave deterministically.
   */
  internal fun decideWithoutIdentity(
    hasIdentity: () -> Boolean,
    publishedKeyState: () -> Int,
    mint: () -> Boolean
  ): String {
    return when (publishedKeyState()) {
      1 -> {
        /* THE DECISION COMES FROM A READ TAKEN AFTER THE LAST POSSIBLE WRITE (30/12).
         *
         * The two reads above are not one read. `hasIdentity` was asked before the worker was, and the
         * worker's answer takes a round trip - which is long enough for the publisher's own thread to
         * mint the pair and publish it, because `KeyPublish` mints as a side effect of publishing. The
         * ring from run 52731692290 shows exactly that, 173ms apart on one install:
         *   identity.made / key.published            pool-10-thread-1
         *   identity.adopted source=none ...         Thread-15   (the sign-in thread, deciding)
         * So a phone that had just made its own key was told it had none and sent to the words.
         *
         * One re-read closes the window the two reads opened. Not a lock: a lock would close a window
         * nobody has seen yet, and the only state that matters is whether this phone holds an identity
         * at the moment it decides. */
        if (hasIdentity()) {
          Trace.mark("identity.adopted source=late reason=published-key")
          MINTED
        } else {
          Trace.mark("identity.adopted source=none reason=published-key")
          NEEDS_CODE
        }
      }
      0 -> {
        Trace.mark("identity.minted reason=no-published-key")
        if (mint()) MINTED else FAILED
      }
      else -> {
        Trace.mark("identity.minted reason=unknown")
        NO_IDENTITY
      }
    }
  }

  /** The mint, as the decision needs it: true only when this phone holds an identity afterwards. */
  private fun mintIdentity(app: android.content.Context): Boolean {
    return try {
      IdentityKey.publicB64(app)
      hasIdentity(app)
    } catch (t: Throwable) {
      Trace.fail("identity.mint", t)
      false
    }
  }

  /* The decision's answers, named once: an object is already a singleton, so these sit in it. */
  const val MINTED = "minted"
  const val NEEDS_CODE = "needs-code"
  const val NO_IDENTITY = "no-identity"
  const val FAILED = "failed"

  /**
   * OURS: Signal's account identity, before anything in this app reads it.
   *
   * Registration reads the pair before it writes it, and a phone that has never registered has none:
   * the read threw `NullPointerException: no message` inside the store and the chat answered "not
   * ready yet" on every phone that signed in. Never fatal here - the recovery row has its own
   * business with the account, and it says what it found either way.
   */
  private fun ensureAccountIdentity(app: Context) {
    try {
      RecoveryStoreBridge(app).ensureAciIdentity()
    } catch (t: Throwable) {
      Trace.fail("identity.aci.ensure", t)
    }
  }

  /** 1 the account has a published key, 0 it has none, -1 the question could not be answered. */
  private fun publishedKeyState(app: Context): Int {
    return try {
      RecoveryApi.publishedKeyState(app)
    } catch (t: Throwable) {
      Trace.mark("identity.key-ask-failed " + t.javaClass.simpleName)
      -1
    }
  }

  /**
   * OURS: the same settle, for the one case where a new key is the right answer.
   *
   * A phone that signs in with no identity of its own used to be handed a fresh pair on the first key
   * use, silently, and everything sealed to the old one stopped opening. Then it was made to answer
   * `no-identity` instead, which left a phone with no second device sitting on the code screen. This
   * is the middle: the caller asks for it explicitly, behind a screen that says the phone gets a new
   * key and older messages will not open on it, and only then is one made. `IdentityKey.publicB64`
   * is what makes the pair (IdentityKey.make); the publish follows in NativeLogin.saveSession, and
   * the envelope written below is sealed around the new key.
   *
   * OURS, and the reason this is not one line: A NEW KEY IS MADE ONLY WHEN THE ACCOUNT IS KNOWN TO
   * HAVE NONE. The dialog is offered when `settle()` could not ask the worker, so a network blip at
   * sign-in put a primary button in front of a person whose account may well have a key - and this
   * call then minted and published over it, which is the 27/12 re-mint with a smaller window. So the
   * question is asked again here, as a real request (`publishedKeyState` opens its own connection and
   * keeps nothing):
   *   - 1, the other phone has a published key: mint nothing, and answer `needs-code` so the screen
   *     says what the account screen's restore row does;
   *   - 0, nothing published: the pair is this phone's to make, which is the case this exists for;
   *   - -1, still cannot ask: mint nothing, and say `unknown`. A key made on a guess is the failure
   *     this whole path is about.
   */
  fun settleWithNewKey(context: Context): String {
    val app = context.applicationContext
    ensureAccountIdentity(app)
    if (!hasIdentity(app)) {
      when (publishedKeyState(app)) {
        1 -> {
          Trace.mark("identity.mint.refused reason=published-key")
          return "needs-code"
        }
        0 -> { /* nothing published: the pair is this phone's to make */ }
        else -> {
          Trace.mark("identity.mint.refused reason=unknown")
          return "unknown"
        }
      }
      try {
        IdentityKey.publicB64(app)
        Trace.mark("carrier.minted")
      } catch (t: Throwable) {
        Trace.fail("carrier.mint", t)
        Log.w(TAG, "This phone could not make a key", t)
        return "failed"
      }
    }
    return ensureUploaded(context)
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
    Trace.mark("identity.adopted source=peer-box")
    try {
      KeyPublish.ensure(app)
    } catch (t: Throwable) {
      Trace.mark("carrier.publish-failed")
    }
    return "ok"
  }

  /** Where this phone stands on the other phone's key. */
  enum class PeerKeyState {
    /** The key published now is the one this phone last accepted. */
    OK,

    /** It moved, and nobody has accepted the new one. */
    CHANGED,

    /** No published key, or one that is not a key: nothing to compare. */
    UNKNOWN
  }

  /**
   * OURS: has the other phone's key moved since this phone last accepted one?
   *
   * This used to ask a different question - "is my key the same as the peer's?" - and answered "no"
   * for every two phones that each hold their own identity, which is what two accounts are. The chat
   * then refused to open on `pair mismatch` while the server said the link was active and both
   * published halves were valid points (21:04:59 diag row: `{"paired":true,"differ":true}`).
   *
   * Two identities are normal; a key that MOVED is the thing worth noticing, so that is what this
   * compares: the peer's key published now against the one this phone last accepted.
   *
   * First sight is not a change: a key that parses is recorded and answers OK. A value that is not a
   * point is never recorded - pinning junk would make the real key read as a change afterwards.
   *
   * The answer is per account: two accounts on one phone is a supported shape, and one global record
   * would make every account switch look like a key change and let one account overwrite the other's.
   */
  fun peerKeyState(context: Context, peerPub: String?): PeerKeyState {
    val app = context.applicationContext
    if (peerPub.isNullOrEmpty()) return PeerKeyState.UNKNOWN
    if (!isPoint(peerPub)) return PeerKeyState.UNKNOWN

    val seen = prefs(app).getString(seenKey(app), "").orEmpty()
    if (seen.isEmpty()) {
      remember(app, peerPub)
      return PeerKeyState.OK
    }
    if (sameKey(seen, peerPub)) {
      prefs(app).edit().remove(pendingKeyName(app)).apply()
      return PeerKeyState.OK
    }
    /* kept so a screen can say "not verified" without asking the worker again */
    prefs(app).edit().putString(pendingKeyName(app), peerPub).apply()
    return PeerKeyState.CHANGED
  }

  /** The published key this phone has not accepted, or "" when there is none. */
  fun pendingKey(context: Context): String {
    val app = context.applicationContext
    return prefs(app).getString(pendingKeyName(app), "").orEmpty()
  }

  /** True when the person already answered "not now" for this exact key. */
  fun refused(context: Context, peerPub: String?): Boolean {
    val app = context.applicationContext
    if (peerPub.isNullOrEmpty()) return false
    return prefs(app).getString(refusedKey(app), "").orEmpty() == peerPub
  }

  /** A person said yes to the new key: it becomes the one this phone expects from now on. */
  fun acceptPeerKey(context: Context, peerPub: String?) {
    val app = context.applicationContext
    if (peerPub.isNullOrEmpty() || !isPoint(peerPub)) return
    remember(app, peerPub)
    prefs(app).edit().remove(refusedKey(app)).apply()
    /* the words he typed while the key was unaccepted go out now, not never */
    flushBlocked(app)
    /* the conversation key is derived from that key, so the held one is stale now */
    try {
      BodySeal.forget()
    } catch (t: Throwable) {
      Trace.mark("carrier.peer-key.forget-failed")
    }
  }

  /**
   * A person said "not now". The key stays unaccepted - this only records that they were asked, so
   * the same dialog does not open on every screen - and the state stays CHANGED until they decide.
   */
  fun refusePeerKey(context: Context, peerPub: String?) {
    val app = context.applicationContext
    if (peerPub.isNullOrEmpty()) return
    prefs(app).edit().putString(refusedKey(app), peerPub).apply()
  }

  /* Rows the pin refused, by id: a message that did not go is not a message that was never typed.
     Accepting the key sends them; the row stays "failed" until then, which is the honest state. */

  private const val BLOCKED_ROWS = "key_changed_rows"

  /**
   * Records a row that did not go because there was no usable key, so it can be sent later rather
   * than forgiven. Two reasons reach here and they are not the same: `key-changed` (the pin refused
   * the key the row would have been sealed to, and a person has to accept it) and `no-key` (no key
   * was held at all - the chat had not been opened, so nothing was derived yet). Both are held, and
   * both go out from the one path below; the reason is on the line so a log says which.
   */
  fun noteBlockedRow(context: Context, rowId: Long, reason: String = "key-changed") {
    if (rowId <= 0L) return
    val app = context.applicationContext
    val held = prefs(app).getString(BLOCKED_ROWS, "").orEmpty()
    val ids = (held.split(',').mapNotNull { it.trim().toLongOrNull() } + rowId)
      .distinct().takeLast(200)
    prefs(app).edit().putString(BLOCKED_ROWS, ids.joinToString(",")).apply()
    Trace.mark("carrier.blocked-row " + rowId + " reason=" + reason)
  }

  /**
   * The peer key this phone has accepted, as it sits on disk. The pin is written the first time a key
   * is seen (`remember`), so a send does not need the chat to have been opened to know it - which is
   * what made an early send fail with NoKey and stay red for ever.
   */
  /** The rows held because no usable key existed, oldest first. */
  fun blockedRows(context: Context): List<Long> {
    val app = context.applicationContext
    return prefs(app).getString(BLOCKED_ROWS, "").orEmpty()
      .split(',').mapNotNull { it.trim().toLongOrNull() }
  }

  fun pinnedPeerKey(context: Context): String {
    val app = context.applicationContext
    return prefs(app).getString(seenKey(app), "").orEmpty()
  }

  /**
   * Sends every row the pin refused, now that a person accepted the key.
   *
   * The row goes back to the sending type, which is the same queue the offline flush reads, and then
   * the flush runs - so this is the existing retry path, not a second one. Off the UI thread: the
   * click that accepts the key must not wait for a network round trip.
   */
  fun flushBlocked(context: Context) {
    val app = context.applicationContext
    val ids = prefs(app).getString(BLOCKED_ROWS, "").orEmpty()
      .split(',').mapNotNull { it.trim().toLongOrNull() }
    if (ids.isEmpty()) return
    prefs(app).edit().remove(BLOCKED_ROWS).apply()
    Thread({
      var queued = 0
      for (id in ids) {
        try {
          // main-thread-ok: this is the thread doing the work, started just above
          org.thoughtcrime.securesms.database.SignalDatabase.messages.markAsSending(id)
          queued++
        } catch (t: Throwable) {
          Trace.mark("carrier.blocked-row-failed " + id)
        }
      }
      Trace.mark("carrier.blocked-rows " + queued + "/" + ids.size)
      try {
        com.devicehealth.app.net.NetWatch.flush(app)
      } catch (t: Throwable) {
        Trace.mark("carrier.blocked-flush-failed")
      }
    }, "key-changed-flush").start()
  }

  /** The safety number for this pair. Not for the UI thread: it reaches the keystore. */
  fun safetyNumber(context: Context, peerPub: String?): String {
    val app = context.applicationContext
    val mine = try {
      MediaCipher.identityPublicB64(app)
    } catch (t: Throwable) {
      ""
    }
    return com.devicehealth.app.SafetyNumber.of(mine, peerPub ?: "")
  }

  private fun isPoint(pub: String): Boolean {
    return try {
      com.devicehealth.app.PeerPublic.parse(pub)
      true
    } catch (t: Throwable) {
      false
    }
  }

  private fun remember(app: Context, peerPub: String) {
    prefs(app).edit().putString(seenKey(app), peerPub).apply()
  }

  /** The account this record belongs to: the session is what tells one account from another, and a
   *  hash of it is enough - the token itself is never written here. */
  private fun account(app: Context): String {
    val token = try {
      com.devicehealth.app.WebSession.sessionToken(app).orEmpty()
    } catch (t: Throwable) {
      ""
    }
    if (token.isEmpty()) return "no-session"
    return try {
      val digest = java.security.MessageDigest.getInstance("SHA-256")
        .digest(token.toByteArray(Charsets.UTF_8))
      digest.take(8).joinToString("") { "%02x".format(it) }
    } catch (t: Throwable) {
      "no-session"
    }
  }

  private fun seenKey(app: Context) = "peer_key_seen_" + account(app)

  private fun refusedKey(app: Context) = "peer_key_refused_" + account(app)

  private fun pendingKeyName(app: Context) = "peer_key_pending_" + account(app)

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
