package com.devicehealth.app.chat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.devicehealth.app.Trace
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.SignalDatabase

/*
 * OURS. Whether this install has accepted the conversation, kept next to the thread rather than
 * beside it.
 *
 * His report (27 Dec, 13:07) was that the chat does not open with no network at all. It opens now -
 * the stored rows are on the screen with the strip above them - and the screen he was shown next was
 * still unusable: the bottom bar was the message-request bar, so there was no composer, nothing
 * could be typed, and a send that cannot be typed cannot be queued or flushed. The proof that caught
 * it: the same thread had a composer online minutes earlier, and the same thread came back as a
 * request on a cold open with the radio off.
 *
 * Their rule is that a thread is accepted when the recipient row shares its profile, and that row is
 * the store's - but a state that decides whether the composer exists has to be readable on a cold
 * open with no server, and has to belong to the THREAD, because the thread is what the screen is
 * opened with. So acceptance is written here when it happens, read here before the conversation is
 * built, and put back on the recipient row before the screen draws. The request bar can then never
 * appear for a thread this install has already accepted, online or off.
 *
 * Nothing here decides what a message says and nothing here talks to the server: one row per
 * accepted thread, one timestamp.
 */
class AcceptedThreads(context: Context) : SQLiteOpenHelper(context.applicationContext, NAME, null, VERSION) {

  override fun onCreate(db: SQLiteDatabase) {
    db.execSQL("CREATE TABLE accepted_thread (thread_id INTEGER PRIMARY KEY, at INTEGER NOT NULL)")
  }

  override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

  companion object {

    private const val NAME = "ph_accepted_threads.db"
    private const val VERSION = 1

    private val TAG = Log.tag(AcceptedThreads::class.java)

    /** Called where the acceptance happens: the request bar's Accept, or a send in the thread. */
    @JvmStatic
    fun mark(context: Context, threadId: Long) {
      if (threadId <= 0L) return
      /* the composer is presented more than once per conversation; only the first answer is news */
      if (isAccepted(context, threadId)) return
      try {
        val values = ContentValues().apply {
          put("thread_id", threadId)
          put("at", System.currentTimeMillis())
        }
        AcceptedThreads(context).writableDatabase
          .insertWithOnConflict("accepted_thread", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        Trace.mark("chat.request.accepted.stored " + threadId)
      } catch (t: Throwable) {
        Log.w(TAG, "Could not record the accepted thread", t)
      }
    }

    @JvmStatic
    fun isAccepted(context: Context, threadId: Long): Boolean {
      if (threadId <= 0L) return false
      return try {
        AcceptedThreads(context).readableDatabase.rawQuery(
          "SELECT 1 FROM accepted_thread WHERE thread_id = ? LIMIT 1", arrayOf(threadId.toString())
        ).use { it.moveToFirst() }
      } catch (t: Throwable) {
        Log.w(TAG, "Could not read the accepted thread", t)
        false
      }
    }

    /**
     * Before the conversation is started: a thread this install accepted is not a request, whatever
     * the recipient row says right now. Runs on the chat-entry worker, never on the main thread.
     */
    @JvmStatic
    fun restore(context: Context, recipientId: String?, threadId: Long) {
      if (recipientId == null || threadId <= 0L) return
      if (!isAccepted(context, threadId)) return
      try {
        val id = RecipientId.from(recipientId)
        val sharing = SignalDatabase.readableDatabase.rawQuery(
          "SELECT profile_sharing FROM recipient WHERE _id = ? LIMIT 1",
          arrayOf(id.serialize())
        ).use { c -> c.moveToFirst() && c.getInt(0) != 0 }
        if (!sharing) {
          SignalDatabase.recipients.setProfileSharing(id, true)
          Trace.mark("chat.request.accepted.restored " + threadId)
        }
      } catch (t: Throwable) {
        Log.w(TAG, "Could not put the accepted state back on the thread", t)
      }
    }
  }
}
