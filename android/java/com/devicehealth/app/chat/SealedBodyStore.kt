package com.devicehealth.app.chat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/*
 * OURS. The envelope of every sealed body this phone received, kept so a body that would not open is
 * still here to try again.
 *
 * The store in `SignalStoreChatStore` writes a row into their `message` table, and that table has one
 * column for a body and no room for a second one. Before this class existed the sealed body was
 * opened once, at the moment it was written, and a failure was written down as a sentence: the
 * envelope was gone and the sentence was permanent, because a later sync saw the row as a duplicate
 * and never looked at it again. Every message that arrived while the two phones disagreed about keys
 * is still on the worker (`messages.body`) and still unreadable on the phone.
 *
 * So the envelope is kept here, keyed by the Worker's message id, and their column holds only what
 * the conversation draws. A body that does not open yet is `PENDING`: it is tried again whenever the
 * keys change (`SealedBodyRetry`), and the sentence on screen says it is temporary.
 *
 * States:
 *  - `PENDING` - sealed, not opened yet. Retried until it opens.
 *  - `OPENED`  - opened; their column holds the words.
 *  - `LEGACY`  - the page's own envelopes (`E2:` ratchet, `E1:` passphrase key). The key lived in
 *                the page and does not exist in this build, so this never opens and is not retried.
 *  - `GONE`    - the worker no longer holds it (deleted or purged), so there is nothing to retry.
 *
 * Nothing here holds a key and nothing here decides what a message says: it keeps bytes the phone
 * already had, and answers them back.
 */
class SealedBodyStore(context: Context) : SQLiteOpenHelper(context.applicationContext, NAME, null, VERSION) {

  enum class State {
    PENDING, OPENED, LEGACY, GONE;

    companion object {
      fun of(raw: String?): State = values().firstOrNull { it.name == raw } ?: PENDING
    }
  }

  /** One row of the store. [rowId] is their `message` row, once it exists. */
  class Row(
    val workerId: Long,
    val rowId: Long?,
    val envelope: String,
    val state: State,
    val reason: String?,
    val attempts: Int,
    val firstSeenAt: Long,
    val lastTriedAt: Long,
    /**
     * OURS: the row's own client id, as the worker gave it.
     *
     * A body sealed from this build on is bound to it (see `BodySeal.TAG_BOUND_ROW`), so an attempt
     * to open the envelope later has to rebuild the same bytes - and this is the only place that
     * value survives when the retry pass is the one trying. Null for an envelope written before the
     * column existed, which is also every envelope that carries no binding.
     */
    val clientId: String? = null
  )

  override fun onCreate(db: SQLiteDatabase) {
    db.execSQL(
      "CREATE TABLE sealed_body (" +
        "worker_id INTEGER PRIMARY KEY," +
        "row_id INTEGER," +
        "envelope TEXT NOT NULL," +
        "state TEXT NOT NULL," +
        "reason TEXT," +
        "attempts INTEGER NOT NULL DEFAULT 0," +
        "first_seen_at INTEGER NOT NULL," +
        "last_tried_at INTEGER NOT NULL," +
        "client_id TEXT)"
    )
    db.execSQL("CREATE INDEX sealed_body_row ON sealed_body(row_id)")
    db.execSQL("CREATE INDEX sealed_body_state ON sealed_body(state)")
  }

  override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    /* v2: the row's client id, because a bound body cannot be opened without it. Adding a column
       keeps every envelope already here; dropping the table would lose exactly the bytes this class
       exists to keep. */
    if (oldVersion < 2) {
      try {
        db.execSQL("ALTER TABLE $TABLE ADD COLUMN client_id TEXT")
      } catch (t: Throwable) {
        /* a table that somehow already has it: nothing to add */
      }
    }
  }

  /**
   * Writes the envelope for [workerId]. Idempotent: the same envelope written twice changes the two
   * timestamps and nothing else, and the first-seen time and the attempt count survive.
   */
  fun put(workerId: Long, rowId: Long?, envelope: String, state: State, reason: String?, clientId: String? = null) {
    val now = System.currentTimeMillis()
    val existing = get(workerId)

    val values = ContentValues().apply {
      put("worker_id", workerId)
      put("envelope", envelope)
      put("state", state.name)
      if (reason == null) putNull("reason") else put("reason", reason)
      put("last_tried_at", now)
      if (rowId != null) {
        put("row_id", rowId)
      } else if (existing?.rowId != null) {
        put("row_id", existing.rowId)
      }
      /* the id is kept when this write does not carry one: a page that answers without it must not
         erase the only value the envelope can be opened with */
      val id = clientId ?: existing?.clientId
      if (id == null) putNull("client_id") else put("client_id", id)
      put("first_seen_at", existing?.firstSeenAt ?: now)
      put("attempts", existing?.attempts ?: 0)
    }

    writableDatabase.insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_REPLACE)
  }

  /** The row for one Worker message id, or null when this phone never kept one. */
  fun get(workerId: Long): Row? {
    readableDatabase.rawQuery("SELECT $COLS FROM $TABLE WHERE worker_id = ? LIMIT 1", arrayOf(workerId.toString()))
      .use { c -> return if (c.moveToNext()) read(c) else null }
  }

  /** The row for one of their message ids, or null. */
  fun byRowId(rowId: Long): Row? {
    readableDatabase.rawQuery("SELECT $COLS FROM $TABLE WHERE row_id = ? LIMIT 1", arrayOf(rowId.toString()))
      .use { c -> return if (c.moveToNext()) read(c) else null }
  }

  /** Every row still waiting for a key, oldest first. */
  fun pending(limit: Int = 500): List<Row> {
    val out = ArrayList<Row>()
    readableDatabase.rawQuery(
      "SELECT $COLS FROM $TABLE WHERE state = ? ORDER BY last_tried_at ASC, worker_id ASC LIMIT ?",
      arrayOf(State.PENDING.name, limit.toString())
    ).use { c -> while (c.moveToNext()) out.add(read(c)) }
    return out
  }

  fun pendingCount(): Int {
    readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE WHERE state = ?", arrayOf(State.PENDING.name))
      .use { c -> return if (c.moveToNext()) c.getInt(0) else 0 }
  }

  /** Every row, whatever its state. For the repair pass and for tests. */
  fun all(): List<Row> {
    val out = ArrayList<Row>()
    readableDatabase.rawQuery("SELECT $COLS FROM $TABLE ORDER BY worker_id ASC", null)
      .use { c -> while (c.moveToNext()) out.add(read(c)) }
    return out
  }

  /** The envelope opened: the words are in their column now and this row needs no more attempts. */
  fun markOpened(workerId: Long) {
    update(workerId, State.OPENED, null, countAttempt = false)
  }

  fun markState(workerId: Long, state: State, reason: String?) {
    update(workerId, state, reason, countAttempt = false)
  }

  /** One more try that did not open it, with the reason this time. */
  fun noteAttempt(workerId: Long, reason: String?) {
    update(workerId, State.PENDING, reason, countAttempt = true)
  }

  /**
   * OURS. Every attempt so far was made against a key that is no longer on the phone.
   *
   * The count is what paces the retry (see `SealedBodyRetry.backoffMs`), so a key that was just
   * published has to start the clock again - otherwise a row that failed five times under the old key
   * would wait six hours for its first try under the new one.
   */
  fun resetAttempts() {
    try {
      writableDatabase.execSQL(
        "UPDATE $TABLE SET attempts = 0, last_tried_at = 0 WHERE state = ?",
        arrayOf<Any>(State.PENDING.name)
      )
    } catch (t: Throwable) {
      /* the retry still runs; only the pacing loses its history */
    }
  }

  /** The row's id in their table, known once the insert answered. */
  fun attachRow(workerId: Long, rowId: Long) {
    val values = ContentValues().apply { put("row_id", rowId) }
    writableDatabase.update(TABLE, values, "worker_id = ?", arrayOf(workerId.toString()))
  }

  /** The message is gone: so is the envelope. */
  fun forget(workerId: Long) {
    writableDatabase.delete(TABLE, "worker_id = ?", arrayOf(workerId.toString()))
  }

  private fun update(workerId: Long, state: State, reason: String?, countAttempt: Boolean) {
    val values = ContentValues().apply {
      put("state", state.name)
      if (reason == null) putNull("reason") else put("reason", reason)
      put("last_tried_at", System.currentTimeMillis())
    }

    if (countAttempt) {
      writableDatabase.execSQL("UPDATE $TABLE SET attempts = attempts + 1 WHERE worker_id = ?", arrayOf<Any>(workerId))
    }

    writableDatabase.update(TABLE, values, "worker_id = ?", arrayOf(workerId.toString()))
  }

  private fun read(c: android.database.Cursor): Row = Row(
    workerId = c.getLong(0),
    rowId = if (c.isNull(1)) null else c.getLong(1),
    envelope = c.getString(2),
    state = State.of(c.getString(3)),
    reason = if (c.isNull(4)) null else c.getString(4),
    attempts = c.getInt(5),
    firstSeenAt = c.getLong(6),
    lastTriedAt = c.getLong(7),
    clientId = if (c.isNull(8)) null else c.getString(8)
  )

  companion object {
    private const val NAME = "sealed-bodies.db"
    private const val VERSION = 2
    private const val TABLE = "sealed_body"
    private const val COLS =
      "worker_id, row_id, envelope, state, reason, attempts, first_seen_at, last_tried_at, client_id"

    /* One handle per process. A sync pass asks this store a question every few seconds, and opening
       the database file each time is the kind of cost that shows up as a slow chat, not as a bug. */
    @Volatile
    private var shared: SealedBodyStore? = null

    fun of(context: Context): SealedBodyStore {
      val held = shared
      if (held != null) return held
      synchronized(SealedBodyStore::class.java) {
        val again = shared
        if (again != null) return again
        val made = SealedBodyStore(context.applicationContext)
        shared = made
        return made
      }
    }

    /** Tests only: a fresh handle on a fresh database. */
    fun resetForTest() {
      synchronized(SealedBodyStore::class.java) {
        try {
          shared?.close()
        } catch (t: Throwable) {
          /* nothing to add */
        }
        shared = null
      }
    }
  }
}
