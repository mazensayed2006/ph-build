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
 * - The conversation opens only when the link is `active` and the server named a peer (§6.2). Every
 *   other answer - `unpaired`, `peer_not_linked`, `self`, `identity_not_linked`, no session, a failed
 *   call - hands the chat back to the page, which is the chat that works today.
 * - A revoked link closes the chat and says so in words (§6.5). It is not retried: asking again can
 *   only produce the same answer, so a retry would be a loop with nothing at the end of it.
 * - The store is compared against the link before anything opens. A store holding a different account
 *   is an `IdentityMismatch`: the chat stays closed, and nothing is overwritten or cleared (§6.4).
 * - No peer is invented here. There is no "the other account" heuristic on the phone either (§6.6).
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
import com.devicehealth.app.MainActivity
import kotlinx.coroutines.runBlocking
import org.thoughtcrime.securesms.BuildConfig
import org.signal.core.util.logging.Log
import java.util.concurrent.Executors

object ChatEntry {

  private val TAG = Log.tag(ChatEntry::class)

  private val worker = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "chat-entry").apply { isDaemon = true }
  }

  @JvmStatic
  fun open(context: Context) {
    val app = context.applicationContext
    worker.execute { attempt(app) }
  }

  /**
   * One attempt per tap, and one answer: open the native conversation, close it with a message, or
   * hand the chat back to the page. Nothing in here loops, waits or tries again.
   */
  private fun attempt(app: Context) {
    val identity = try {
      runBlocking { BridgeIdentityFlow.resolve(app) }
    } catch (t: Throwable) {
      Log.w(TAG, "The identity could not be resolved", t)
      Identity.Failed("resolve")
    }

    when (identity) {
      is Identity.Revoked -> {
        /* the link existed and was revoked: a closed chat with a reason, not a page that pretends */
        Log.w(TAG, "The link was revoked; the chat stays closed")
        startNotice(app)
      }

      is Identity.Linked -> {
        if (!identity.session.isOpenable) {
          Log.i(TAG, "No conversation to open: the server says ${identity.session.peerState}")
          openPage(app)
        } else if (needsKeys(identity.session) && !registerKeys(app, identity.session)) {
          /* the account exists but has no device row yet: the chat cannot run as it, so the page
             takes the tap and the next one carries on */
          openPage(app)
        } else {
          openNative(app, identity.session)
        }
      }

      Identity.NotLinked -> {
        Log.i(TAG, "Nothing is linked yet; the page's chat takes the tap")
        openPage(app)
      }

      Identity.NoSession -> {
        Log.i(TAG, "No app session on this phone; the page's chat takes the tap")
        openPage(app)
      }

      /* the account exists on the bridge and needs its own password before it can be linked: the
         page's chat now, and the password screen is the one place this branch changes */
      Identity.PasswordRequired -> {
        Log.i(TAG, "The bridge account needs its password before it can be linked; the page's chat takes the tap")
        openPage(app)
      }

      is Identity.Failed -> {
        Log.w(TAG, "The identity answered ${identity.code}; the page's chat takes the tap")
        openPage(app)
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

  /** The keys, the store and one `whoami`: what a just-created account still needs (§3.1). */
  private fun registerKeys(app: Context, session: IdentitySession): Boolean {
    return try {
      val result = runBlocking { BridgeOnboarding.complete(app, session, BuildConfig.SIGNAL_URL) }

      if (result is BridgeOnboarding.Result.Ready) {
        true
      } else {
        Log.w(TAG, "The account is not ready: ${(result as BridgeOnboarding.Result.NotReady).step}")
        false
      }
    } catch (t: Throwable) {
      Log.w(TAG, "The account setup did not finish", t)
      false
    }
  }

  /**
   * The store is the chat's credential, so it is checked before anything opens: the account the
   * server linked must be the account the store already holds.
   */
  private fun openNative(app: Context, session: IdentitySession) {
    val seeded = try {
      BridgeAccountSeeder.seed(session.account, StoreAccount.password(), SignalStoreAccountSeedTarget())
    } catch (t: Throwable) {
      /* an unopened store is "no account", not a crash on the way to a chat */
      Log.w(TAG, "The store could not be read for the seed", t)
      SeedResult.NoProof
    }

    when (seeded) {
      SeedResult.IdentityMismatch -> {
        Log.w(TAG, "The store holds a different account than the link; the chat stays closed")
        openPage(app)
        return
      }

      SeedResult.NoProof -> {
        Log.w(TAG, "The store has no account to run as; the chat stays closed")
        openPage(app)
        return
      }

      SeedResult.Seeded, SeedResult.AlreadyMatches -> Unit
    }

    /* The peer's name: its number when the server gave one, its ACI otherwise. Two accounts with no
       numbers still have a conversation (contract §3.1, `peer.aci`), so the ACI is the name here. */
    val peer = session.peer

    if (peer == null || (peer.e164.isBlank() && peer.aci.isBlank())) {
      openPage(app)
      return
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
      /* the store may refuse (migrations, no account): the host still opens and says so */
      Log.w(TAG, "Could not resolve the conversation from the store", t)
    }

    start(app, recipientId, threadId)
  }

  private fun start(app: Context, recipientId: String?, threadId: Long) {
    val intent = if (recipientId != null && threadId > 0L) {
      ConversationHostActivity.intent(app, recipientId, threadId)
    } else {
      Intent(app, ConversationHostActivity::class.java)
    }

    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    try {
      app.startActivity(intent)
    } catch (t: Throwable) {
      /* the screen could not even be started: the page's own chat takes its place, so the tap on
         the hidden entry leaves him with a chat rather than with nothing */
      Log.w(TAG, "the conversation screen did not start", t)
      openPage(app)
    }
  }

  /** The closed chat: the host paints the reason, with the way to the page's chat on it. */
  private fun startNotice(app: Context) {
    val intent = ConversationHostActivity.noticeIntent(app, ConversationHostActivity.NOTICE_LINK_REVOKED)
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
      MainActivity.openWebChat(app)
    } catch (t: Throwable) {
      Log.w(TAG, "the page did not take the chat either", t)
    }
  }
}
