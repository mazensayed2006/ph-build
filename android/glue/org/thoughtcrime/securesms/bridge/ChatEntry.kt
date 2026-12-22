/*
 * OURS, not theirs. The one path from the hidden entry to the native conversation.
 *
 * The entry is the health page (MainActivity), the bridge holds the account, and the ported store
 * holds the rows the conversation screen opens on. This object is the join: it asks the Worker who
 * the other person is, turns that number into the two ids `ConversationFragment` reads
 * (`recipient_id`, `thread_id`) through the ported tables, and starts
 * `ConversationHostActivity` with them.
 *
 * The number comes from the Worker, never from this build: `BuildConfig.BRIDGE_E164` is the
 * account's own e164, and a conversation with ourselves is not a conversation. When the Worker
 * names no peer (one account on the server), the host still opens - and, having nothing to paint,
 * hands the chat back to the page, which is the one that works until the account is seeded.
 *
 * `SignalStoreChatTargets` is the same wrapper the bridge already uses, so there is no second
 * opinion about how a recipient row is made: `getOrInsertFromE164` and
 * `getOrCreateThreadIdFor(recipientId, isGroup = false)` are the tables' own entry points.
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
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.BuildConfig
import java.util.concurrent.Executors

object ChatEntry {

  private val TAG = Log.tag(ChatEntry::class)

  private val worker = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "chat-entry").apply { isDaemon = true }
  }

  @JvmStatic
  fun open(context: Context) {
    val app = context.applicationContext

    worker.execute {
      var recipientId: String? = null
      var threadId = -1L

      try {
        val peer = peerE164(app)

        if (peer == null) {
          Log.w(TAG, "The Worker named no peer; the host opens on its notice and hands back to the page")
        } else {
          val targets = SignalStoreChatTargets()
          recipientId = targets.recipientIdFor(peer) ?: targets.insertRecipient(peer)
          threadId = targets.threadIdFor(recipientId) ?: targets.insertThread(recipientId)
        }
      } catch (t: Throwable) {
        /* the store may refuse (migrations, no account): the host still opens and says so */
        Log.w(TAG, "Could not resolve the conversation from the store", t)
      }

      start(app, recipientId, threadId)
    }
  }

  /**
   * The other account's e164, as the Worker names it in `whoami`. Null when this build has no
   * seeded account, when the Worker cannot be reached, or when it knows only this account - all
   * three mean "there is no conversation to open yet", not "use our own number".
   */
  private fun peerE164(context: Context): String? {
    val account = SeededAccount(
      aci = BuildConfig.BRIDGE_ACI,
      pni = BuildConfig.BRIDGE_PNI,
      e164 = BuildConfig.BRIDGE_E164,
      password = context.getString(com.devicehealth.app.R.string.bridge_password)
    )

    if (account.aci.isBlank() || account.password.isBlank()) {
      Log.w(TAG, "No seeded account in this build")
      return null
    }

    return when (val check = runBlocking { BridgeSession.verify(BuildConfig.SIGNAL_URL, account) }) {
      is BridgeSession.Check.Valid -> check.peer
      else -> null
    }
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
      try { MainActivity.openWebChat(app) } catch (t2: Throwable) { Log.w(TAG, "the page did not take it either", t2) }
    }
  }
}
