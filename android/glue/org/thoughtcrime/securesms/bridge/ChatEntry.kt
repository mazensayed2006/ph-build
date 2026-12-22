/*
 * OURS, not theirs. The one path from the hidden entry to the native conversation.
 *
 * The entry is the health page (MainActivity), the bridge holds the account, and the ported store
 * holds the rows the conversation screen opens on. This object is the join: it takes the e164 the
 * build runs as, turns it into the two ids `ConversationFragment` reads (`recipient_id`,
 * `thread_id`) through the ported tables, and starts `ConversationHostActivity` with them.
 *
 * `SignalStoreChatTargets` is the same wrapper the bridge already uses, so there is no second
 * opinion about how a recipient row is made: `getOrInsertFromE164` and
 * `getOrCreateThreadIdFor(recipientId, isGroup = false)` are the tables' own entry points.
 *
 * The work is off the main thread because the first touch of `SignalDatabase` opens the database
 * and runs the migrations, and the activity is started back on the main thread after that.
 *
 * Nothing here is reachable while `NATIVE_CHAT` in src/app.js is false.
 */

package org.thoughtcrime.securesms.bridge

import android.content.Context
import android.content.Intent
import com.devicehealth.app.ConversationHostActivity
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

    worker.execute {
      var recipientId: String? = null
      var threadId = -1L

      try {
        val e164 = BuildConfig.BRIDGE_E164

        if (e164.isBlank()) {
          Log.w(TAG, "No account e164 in this build; opening the host without a conversation")
        } else {
          val targets = SignalStoreChatTargets()
          recipientId = targets.recipientIdFor(e164) ?: targets.insertRecipient(e164)
          threadId = targets.threadIdFor(recipientId) ?: targets.insertThread(recipientId)
        }
      } catch (t: Throwable) {
        /* the store may refuse (migrations, no account): the host still opens and says so */
        Log.w(TAG, "Could not resolve the conversation from the store", t)
      }

      start(app, recipientId, threadId)
    }
  }

  private fun start(app: Context, recipientId: String?, threadId: Long) {
    val intent = if (recipientId != null && threadId > 0L) {
      ConversationHostActivity.intent(app, recipientId, threadId)
    } else {
      Intent(app, ConversationHostActivity::class.java)
    }

    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    app.startActivity(intent)
  }
}
