/*
 * OURS, not theirs. The one path from the hidden entry to the native conversation.
 *
 * The entry is the health page (MainActivity), the bridge holds the account, and the ported store
 * holds the rows the conversation screen opens on. This object is the join - and the only place that
 * decides whether a conversation may open at all.
 *
 * Who the chat is comes from the server, never from this build: `BridgeIdentityFlow` asks
 * `/v1/identity/session` with the app's own session, and BRIDGE-IDENTITY-CONTRACT.md §6 is the rule
 * this file follows to the letter.
 *
 * - The screen opens whenever the link is `active`. A peer that is missing - `unpaired`,
 *   `peer_not_linked`, `self` - is no longer a reason to hand the chat back to the page: the native
 *   screen opens empty and says in words that nobody is paired yet, with the two ways to pair on it
 *   (his decision: the chat opens native, and the page is not a fallback). The page is left for the
 *   answers that need him to do something by hand: no app session, a password still owed, nothing
 *   linked yet, a store holding another account, keys that did not register. A call that simply did
 *   not come back is a native screen with one retry on it, never the page.
 * - A revoked link closes the chat and says so in words (§6.5). It is not retried: asking again can
 *   only produce the same answer, so a retry would be a loop with nothing at the end of it.
 * - The store is compared against the link before anything opens. A store holding a different account
 *   is an `IdentityMismatch`: the chat stays closed, and nothing is overwritten or cleared (§6.4).
 * - No peer is invented here. There is no "the other account" heuristic on the phone either (§6.6),
 *   and an empty screen is the honest answer when the server named no peer - not a made-up row.
 *
 * `SignalStoreChatTargets` is the same wrapper the bridge already uses, so there is no second opinion
 * about how a recipient row is made: `getOrInsertFromE164` and `getOrCreateThreadIdFor(recipientId,
 * isGroup = false)` are the tables' own entry points.
 *
 * The work is off the main thread because both the HTTP call and the first touch of
 * `SignalDatabase` (which opens the database and runs the migrations) are too slow for it.
 *
 * Nothing here is reachable while `NATIVE_CHAT` in src/app.js is false.
 */

package org.thoughtcrime.securesms.bridge

import android.content.Context
import android.content.Intent
import com.devicehealth.app.ConversationHostActivity
import kotlinx.coroutines.runBlocking
import org.thoughtcrime.securesms.BuildConfig
import org.signal.core.util.logging.Log
import java.util.concurrent.Executors

/**
 * Where a tap on the hidden entry goes, decided once and acted on once.
 *
 * [Conversation] and [Waiting] are both the native screen: the first with the peer's rows in the
 * store, the second with nothing to talk to yet. [Revoked] is the closed chat with its reason.
 * Every answer now paints a native screen; there is no route left that hands the tap to the page.
 */
sealed interface Route {

  /** The link is active and the server named a peer: the conversation opens on the store's rows. */
  data class Conversation(val recipientId: String, val threadId: Long) : Route

  /** The link is active and no peer has linked yet: the native screen opens empty. */
  data class Waiting(val peerState: String) : Route

  /** The link existed and was revoked: the closed chat, with the reason on it. */
  data object Revoked : Route

  /** The call did not come back: a native screen that says so, with one way to ask again. */
  data object Unreachable : Route

  /**
   * The link is fine and this install cannot run the chat yet: the keys were not registered, or the
   * store holds another account. A screen that names the step and asks the same question again -
   * not the page's chat, which is what this used to fall back to in silence, and not "cannot reach
   * the server", which is not what happened.
   */
  data class NotReady(val step: String) : Route

  /**
   * 401 `app_session_invalid`: the session is gone - expired, signed out, or revoked on the server.
   * A screen that says so with one way on, the sign-in. Not the page's chat (which would look like
   * a working chat that cannot send) and not "cannot reach the server" (which sends him looking at
   * his connection when the answer was "sign in again").
   */
  data object SessionEnded : Route

  /**
   * The worker answered, and the answer is not one this app can act on: a 403, a 409, a 200 it
   * cannot read. A different screen from [Unreachable] on purpose - asking again produces the same
   * sentence, so what it needs is the status and the code in front of him, not a retry button.
   */
  data class Refused(val status: Int, val code: String) : Route

  /**
   * The bridge account exists and nothing links it yet, and only that account's own password can
   * prove it (`identity_proof_invalid`). Not a failure and not a dead end: the screen asks for the
   * password and sends it as the second proof, then asks this same question again.
   */
  data object PasswordRequired : Route
}

/**
 * What the store can give the conversation screen: its rows, nothing yet, or nothing at all.
 *
 * Separate from [Route] because it is answered by the store, not by the server: a link can be active
 * and still leave no conversation if this install's store holds a different account.
 */
sealed interface ChatTarget {

  data class Conversation(val recipientId: String, val threadId: Long) : ChatTarget

  /** The account is seeded and the other phone has not linked: the screen opens empty. */
  data object Waiting : ChatTarget

  /** The store holds no account, or another one: nothing opens, and nothing is cleared (§6.4). */
  data object Closed : ChatTarget
}

object ChatEntry {

  private val TAG = Log.tag(ChatEntry::class)

  private val worker = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "chat-entry").apply { isDaemon = true }
  }

  @JvmStatic
  fun open(context: Context) {
    open(context, null)
  }

  /**
   * The same, with the answer: [done] hears true when a screen was started - a conversation, a
   * closed chat with its reason, or the reason screen after a failure - and false when the page
   * took the tap instead. A caller that must not leave the user on whatever is underneath (the
   * lock, over the health page) waits for this instead of finishing first.
   */
  @JvmStatic
  fun open(context: Context, done: ((Boolean) -> Unit)?) {
    val app = context.applicationContext
    worker.execute { attempt(app, done) }
  }

  /**
   * OURS: THE ONE PLACE THAT OPENS THE THREAD THE PHONE ALREADY HOLDS, WITH NO SERVER.
   *
   * Two situations reach it and they must behave identically: the phone knows it has no connection
   * (`reason = "offline"`), and the phone thought it had one while the bridge answered nothing
   * (`reason = "fallback"`). Before this existed those were two copies of the same four lines, and a
   * copy is how the two drift.
   *
   * Returns false when there is no thread to open, and says so in the trace. Nothing here waits on a
   * call: the rows are already on disk.
   */
  private fun openOffline(
    app: Context,
    local: Pair<String, Long>?,
    reason: String,
    done: ((Boolean) -> Unit)?
  ): Boolean {
    if (local == null) {
      com.devicehealth.app.Trace.mark("chat.entry.offline.no-thread")
      return false
    }
    com.devicehealth.app.Trace.mark("chat.entry.offline.$reason")
    /* the thread's own answer first: an accepted thread is not a request, so the composer is there
       even though no server can be asked */
    com.devicehealth.app.chat.AcceptedThreads.restore(app, local.first, local.second)
    start(app, ConversationHostActivity.offlineIntent(app, local.first, local.second))
    done?.invoke(true)
    return true
  }

  /**
   * One attempt per tap, and one answer: open the native screen, close it with a message, or hand
   * the chat back to the page. Nothing in here loops, waits or tries again.
   */
  private fun attempt(app: Context, done: ((Boolean) -> Unit)? = null) {
    /* NO NETWORK IS NOT A REASON TO REFUSE THE CONVERSATION.
       Everything below asks the server who this account is, and with no network that answer never
       comes - so the tap used to land on "cannot reach the server" instead of the conversation that
       is already on the phone. His words (27 Dec, 13:07): "لا هو الشات اصلا م بيفتح". The rows do
       not need the server: open the thread the store already holds and let the screen say there is
       no connection. Nothing here waits on a call. */
    if (!com.devicehealth.app.net.NetWatch.isOnline(app)) {
      if (openOffline(app, mostRecentLocalThread(app), "offline", done)) return
      /* NOTHING LOCAL, AND THE PHONE KNOWS IT HAS NO CONNECTION. Asking the server now would fail
         the way the phone already knows it will, and only after a timeout - so the screen that names
         the network is the answer, immediately. */
      startNotice(app, ConversationHostActivity.NOTICE_UNREACHABLE)
      done?.invoke(true)
      return
    }
    /* one place where an unexpected failure becomes a screen instead of silence: a throw from
       route() used to kill the worker thread and leave the user on whatever was beneath - the
       health page - with nothing to read and nothing in the log */
    try {
    when (val route = route(app)) {
      is Route.Conversation -> {
        /* the peer's name, onto the row the header reads - before the screen opens, so it never
           draws "Unknown" when the name is known */
        com.devicehealth.app.chat.PeerName.apply(app, route.recipientId)
        com.devicehealth.app.chat.AcceptedThreads.restore(app, route.recipientId, route.threadId)
        start(app, ConversationHostActivity.intent(app, route.recipientId, route.threadId))
      }

      is Route.Waiting -> {
        start(app, ConversationHostActivity.waitingIntent(app, route.peerState))
      }

      Route.Revoked -> {
        /* the link existed and was revoked: a closed chat with a reason, not a page that pretends */
        startNotice(app, ConversationHostActivity.NOTICE_LINK_REVOKED)
      }

      Route.Unreachable -> {
        val local = mostRecentLocalThread(app)
        if (!opensTheLocalThread(route, local != null)) {
          com.devicehealth.app.Trace.mark("chat.entry.offline.no-thread")
          startNotice(app, ConversationHostActivity.NOTICE_UNREACHABLE)
        } else {
          openOffline(app, local, "fallback", done)
        }
      }

      Route.SessionEnded -> startNotice(app, ConversationHostActivity.NOTICE_SESSION_ENDED)

      is Route.NotReady -> startNotice(app, ConversationHostActivity.NOTICE_NOT_READY, route.step)

      is Route.Refused -> startNotice(
        app,
        ConversationHostActivity.NOTICE_REFUSED,
        route.status.toString() + " " + route.code
      )

      Route.PasswordRequired -> {
        /* the account exists and owes its password: one screen, one field, and the proof it sends
           is the call that links it */
        startNotice(app, ConversationHostActivity.NOTICE_PASSWORD_REQUIRED)
        done?.invoke(true)
        return
      }
    }
    done?.invoke(true)
    } catch (t: Throwable) {
      Log.e(TAG, "the chat entry failed before it could route - this is why no chat opened", t)
      try { com.devicehealth.app.ErrorLog.record(app, "chat entry", t) } catch (ignored: Throwable) {}
      startNotice(app, ConversationHostActivity.NOTICE_UNREACHABLE)
      done?.invoke(true)
    }
  }

  /**
   * The one answer the screen acts on, from the server and the store together.
   *
   * Public because the screen asks it again after a pairing was made: the same question, the same
   * answer, and the conversation is painted in place instead of the screen being reopened.
   */
  /**
   * The conversation the store already has, with no server involved: the newest thread that is not
   * ours. A phone with one peer has one such thread; a phone with none answers null and the screen
   * says there is nothing to open yet rather than pretending the server is the problem.
   */
  /** The thread this phone already holds, for a screen that has to rebuild with no server. */
  @JvmStatic
  fun mostRecentThread(app: Context): Pair<String, Long>? = mostRecentLocalThread(app)

  private fun mostRecentLocalThread(app: Context): Pair<String, Long>? {
    return try {
      org.thoughtcrime.securesms.database.SignalDatabase.readableDatabase.rawQuery(
        "SELECT _id, recipient_id FROM thread ORDER BY date DESC LIMIT 1", null
      ).use { c ->
        if (c.moveToFirst()) {
          val threadId = c.getLong(0)
          val recipient = c.getLong(1)
          if (threadId > 0 && recipient > 0) {
            Pair(org.signal.core.models.recipients.RecipientId.from(recipient).serialize(), threadId)
          } else {
            null
          }
        } else {
          null
        }
      }
    } catch (t: Throwable) {
      Log.w(TAG, "The store could not name a thread to open without a network", t)
      null
    }
  }

  /**
   * OURS: A TRANSPORT FAILURE OPENS THE CONVERSATION THAT IS ALREADY ON THE PHONE.
   *
   * His report (31/12, 11:37, PH-066F, app 1.4.2): with no network the chat said "Cannot reach the
   * server" while the messages were on the phone. Everything in `route()` is decided from one call to
   * the bridge, and with no answer at all that call ends in `Route.Unreachable` - so the tap landed on
   * a page about the network instead of the conversation.
   *
   * The rule is deliberately narrow: ONLY an answer the app never got (a transport failure, or a 5xx)
   * falls back to the local thread. A 401, a 403, a revoked link and an account that needs its
   * password are answers, and they keep their own screens - opening a conversation for one of those
   * would hide a session that ended behind a chat that cannot send.
   */
  @JvmStatic
  fun opensTheLocalThread(route: Route, hasLocalThread: Boolean): Boolean =
      hasLocalThread && route is Route.Unreachable

  fun route(app: Context): Route {
    val identity = resolve(app)

    return when (identity) {
      is Identity.Revoked -> {
        Log.w(TAG, "The link was revoked; the chat stays closed")
        Route.Revoked
      }

      is Identity.Linked -> linked(app, identity.session)

      Identity.NotLinked -> {
        /* nothing is linked, and the POST that tries to link it did not link anything: the honest
           answer is the step that is missing, with the same question on the button - not a chat
           screen that pretends there is a conversation */
        Log.i(TAG, "Nothing is linked yet; the screen names the pairing step")
        Route.NotReady("pairing")
      }

      Identity.NoSession -> {
        /* the server said the session is not valid: the sign-in is the way on, and the screen says
           that in words instead of opening a chat that cannot send */
        Log.i(TAG, "The session is not valid; the screen offers the sign-in")
        Route.SessionEnded
      }

      /* the account exists on the bridge and needs its own password before it can be linked: the
         screen asks for it and sends it as the proof */
      Identity.PasswordRequired -> {
        Log.i(TAG, "The bridge account needs its password before it can be linked; the screen asks for it")
        Route.PasswordRequired
      }

      is Identity.Failed -> {
        if (identity.retryable) {
          /* a call that never came back, or a worker having a bad day: the native screen says it
             could not reach the server and offers the same question again */
          Log.w(TAG, "The identity answered ${identity.code} (${identity.status}); the screen offers a retry")
          Route.Unreachable
        } else {
          /* the worker answered and the app has no way on: that is a wrong URL, a wrong session or a
             wrong proof, and the screen says so with the status and the code on it. Calling this
             "cannot reach the server" is what turned a clear 403 into a network problem. */
          Log.w(TAG, "The identity answered ${identity.code} (${identity.status}); a server answer, not the network")
          Route.Refused(identity.status, identity.code)
        }
      }
    }
  }

  private fun resolve(app: Context): Identity {
    return try {
      runBlocking { BridgeIdentityFlow.resolve(app) }
    } catch (t: Throwable) {
      Log.w(TAG, "The identity could not be resolved", t)
      Identity.Failed("resolve")
    }
  }

  /** A 200 from the server: the keys when they are owed, then the store's answer. */
  private fun linked(app: Context, session: IdentitySession): Route {
    if (!session.isOpenable) {
      /* a link that is neither active nor revoked is a link with nothing to open on: the screen
         names the step and asks the same question again */
      Log.i(TAG, "The link is not active; the screen names the link step")
      return Route.NotReady("link")
    }

    if (needsKeys(session)) {
      val step = registerKeys(app, session)
      if (step != null) {
        /* the account exists but the keys are not in: the chat cannot run as it. The screen says
           which step stopped and asks again; it is retryable, so it is not a refusal. */
        Log.w(TAG, "The account is not ready at step '$step'; the screen offers a retry")
        return Route.NotReady(step)
      }
    }

    return when (val answer = target(app, session)) {
      is ChatTarget.Conversation -> Route.Conversation(answer.recipientId, answer.threadId)

      ChatTarget.Waiting -> {
        Log.i(TAG, "The link is active and no peer has linked yet; the chat opens empty")
        Route.Waiting(session.peerState)
      }

      ChatTarget.Closed -> {
        Log.w(TAG, "The store cannot run this conversation; the screen says which step")
        Route.NotReady("store")
      }
    }
  }

  /**
   * Keys are owed when the server just created the account, and also when this install has a store
   * that never finished registering: a first launch whose `POST /v1/registration` was refused leaves
   * exactly that, and `created` is false on every launch after it - so asking only about `created`
   * would open a chat the transport cannot authenticate, for good.
   */
  private fun needsKeys(session: IdentitySession): Boolean {
    if (session.created) return true

    return try {
      !org.thoughtcrime.securesms.keyvalue.SignalStore.account.isRegistered
    } catch (t: Throwable) {
      /* an unopened store is not an answer; the page keeps the tap, as it did before */
      false
    }
  }

  /**
   * The keys, the store and one `whoami`: what a just-created account still needs (§3.1).
   *
   * Answers the step that stopped, or null when the account is ready. The step is what the screen
   * shows: "the page's chat" said nothing at all, and the next tap looked identical to the first.
   */
  private fun registerKeys(app: Context, session: IdentitySession): String? {
    return try {
      com.devicehealth.app.Trace.enter("chat.registerKeys")
      val result = try {
        runBlocking { BridgeOnboarding.complete(app, session, BuildConfig.SIGNAL_URL) }
      } finally {
        com.devicehealth.app.Trace.exit("chat.registerKeys")
      }

      /* THE IDENTITY KEY PAIR, AFTER THE ACI EXISTS (fresh install, 28/12).
       *
       * A phone that signed in with a username and a password has the app's session and nothing
       * else. The seeding above writes the ACI, the PNI and the service password into the store, and
       * `provideProtocolStore` is what would normally make the ACI identity key pair - except that
       * provider runs before any of this exists, throws "No ACI set!" on a fresh install, and is
       * never built again in that process. So the chat's registration path then read
       * `AccountValues.getAciIdentityKey` and threw "Not yet set!" - PH-C8C6, the chat would not
       * open at all on a clean install (device journey 52203136100).
       *
       * This is that one missing step, in the place the ACI becomes known: no escrow, no recovery
       * material, and nothing at all for a phone that already has its pair. */
      try {
        val account = org.thoughtcrime.securesms.keyvalue.SignalStore.account
        if (account.aci != null && !account.hasAciIdentityKey()) {
          account.generateAciIdentityKeyIfNecessary()
          com.devicehealth.app.Trace.mark("chat.identity.aci-key-generated")
        }
      } catch (t: Throwable) {
        com.devicehealth.app.Trace.mark("chat.identity.aci-key-failed " + t.javaClass.simpleName)
      }

      if (result is BridgeOnboarding.Result.Ready) {
        null
      } else {
        val step = (result as BridgeOnboarding.Result.NotReady).step
        Log.w(TAG, "The account is not ready: $step")
        step
      }
    } catch (t: Throwable) {
      /* OURS: this is the catch that stops the chat from opening at all, and it was the one catch on
         this path that wrote nothing down. The inner steps call ErrorLog.record, so a refusal inside
         the registration was recorded and this - the outer failure, the one that turns into "The
         account is still being set up" and a PH- code on the screen - was not. A code derived from
         the step is not an error: the screen shows a hash of the word "setup" and the device holds
         nothing that says what threw. It is recorded before the log line, so the report screen has
         it even on a build where the log itself is not readable. */
      try { com.devicehealth.app.ErrorLog.record(app, "chat.setup", t) } catch (ignored: Throwable) {}
      Log.w(TAG, "The account setup did not finish", t)
      /* OURS: the step carries the kind of failure, not just "setup". A bare "setup" hashed to one
         code for every way the setup can throw, so the screen said PH-5630 whether the worker was
         unreachable, the store refused a write, or the registration was refused - the code could not
         tell them apart and neither could he. Diag strips the changing parts, so the same failure
         still gives the same code, and two different ones no longer share it. */
      "setup: " + t.javaClass.simpleName
    }
  }

  /**
   * The store is the chat's credential, so it is checked before anything opens: the account the
   * server linked must be the account the store already holds. With a peer it also makes the two
   * rows the conversation screen reads; without one it stops after the account, and says so.
   */
  private fun target(app: Context, session: IdentitySession): ChatTarget {
    val seeded = try {
      com.devicehealth.app.Trace.enter("chat.seed")
      try {
        BridgeAccountSeeder.seed(session.account, StoreAccount.password(app), SignalStoreAccountSeedTarget())
      } finally {
        com.devicehealth.app.Trace.exit("chat.seed")
      }
    } catch (t: Throwable) {
      /* an unopened store is "no account", not a crash on the way to a chat */
      Log.w(TAG, "The store could not be read for the seed", t)
      SeedResult.NoProof
    }

    when (seeded) {
      SeedResult.IdentityMismatch -> {
        Log.w(TAG, "The store holds a different account than the link; the chat stays closed")
        return ChatTarget.Closed
      }

      SeedResult.NoProof -> {
        Log.w(TAG, "The store has no account to run as; the chat stays closed")
        return ChatTarget.Closed
      }

      SeedResult.Seeded, SeedResult.AlreadyMatches -> Unit
    }

    /* The peer's name: its number when the server gave one, its ACI otherwise. Two accounts with no
       numbers still have a conversation (contract §3.1, `peer.aci`), so the ACI is the name here. */
    val peer = session.peer

    if (peer == null || (peer.e164.isBlank() && peer.aci.isBlank())) {
      return ChatTarget.Waiting
    }

    var recipientId: String? = null
    var threadId = -1L

    try {
      val targets = SignalStoreChatTargets()
      /* one local, non-null id: both table calls take a String, not a String? */
      val row = if (peer.e164.isNotBlank()) {
        targets.recipientIdFor(peer.e164) ?: targets.insertRecipient(peer.e164)
      } else {
        targets.recipientIdForAci(peer.aci) ?: targets.insertRecipientAci(peer.aci)
      }
      recipientId = row
      threadId = targets.threadIdFor(row) ?: targets.insertThread(row)
    } catch (t: Throwable) {
      /* the store may refuse (migrations, no account): the screen still opens and says so */
      Log.w(TAG, "Could not resolve the conversation from the store", t)
    }

    val recipient = recipientId

    return if (recipient != null && threadId > 0L) {
      ChatTarget.Conversation(recipient, threadId)
    } else {
      /* a peer the server named but the store could not turn into rows: the empty screen, which
         offers the pairing again, rather than a page that hides what went wrong */
      ChatTarget.Waiting
    }
  }

  private fun start(app: Context, intent: Intent) {
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    /* A conversation that already exists in this task is brought forward, not built again: a second
       instance starts from nothing, and the one underneath - with his draft, his scroll position and
       the settings sheet he left open - is what he actually wanted back. */
    intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)

    try {
      app.startActivity(intent)
    } catch (t: Throwable) {
      /* the screen could not even be started: the page's own chat takes its place, so the tap on
         the hidden entry leaves him with a chat rather than with nothing */
      Log.w(TAG, "the conversation screen did not start", t)
      try { com.devicehealth.app.ErrorLog.record(app, "chat start", t) } catch (ignored: Throwable) {}
      /* a screen that says why, never the page: the door's path is native from the fifth tap to
         here, and the page underneath is the health screen he would be dropped on in silence */
      startNotice(app, ConversationHostActivity.NOTICE_UNREACHABLE)
    }
  }

  /** A screen that is not a conversation: the host paints the reason it is handed. */
  private fun startNotice(app: Context, notice: String, detail: String? = null) {
    val intent = ConversationHostActivity.noticeIntent(app, notice, detail)
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    try {
      app.startActivity(intent)
    } catch (t: Throwable) {
      Log.w(TAG, "the closed-chat screen did not start", t)
      openPage(app)
    }
  }

  /** The page's own chat, the one that works today, whenever the native one must not open. */
  private fun openPage(app: Context) {
    try {
      /* there is no page to hand this to any more: the closed chat with its reason is the answer */
      startNotice(app, ConversationHostActivity.NOTICE_UNREACHABLE)
    } catch (t: Throwable) {
      Log.w(TAG, "the page did not take the chat either", t)
    }
  }
}
