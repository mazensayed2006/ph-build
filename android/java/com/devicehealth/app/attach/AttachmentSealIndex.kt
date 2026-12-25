package com.devicehealth.app.attach

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/*
 * OURS. One row per attachment: which message it belongs to, where it is on the worker, and the
 * metadata that opens it. No key and no bytes.
 *
 * This is the table the history snapshot reads. For a message it answers the attachments of that
 * message (forMessage), and for a media key it answers the descriptor (get); a restored phone writes
 * the same rows before its first download.
 *
 * Nothing else in the tree writes attachment rows yet, so the uploader writes one after every
 * upload and the downloader writes one when it finds none.
 */
class AttachmentSealIndex(context: Context) : SQLiteOpenHelper(context, NAME, null, VERSION) {

    class Row(
        val messageId: Long,
        val meta: MediaMeta,
        val mime: String,
        val size: Long
    )

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE attachment (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "message_id INTEGER NOT NULL," +
                "media_key TEXT NOT NULL," +
                "mime TEXT," +
                "size INTEGER NOT NULL DEFAULT 0," +
                "alg TEXT," +
                "iv TEXT," +
                "plain_size INTEGER NOT NULL DEFAULT 0," +
                "created_at INTEGER NOT NULL)"
        )
        db.execSQL("CREATE INDEX attachment_message ON attachment(message_id)")
        db.execSQL("CREATE UNIQUE INDEX attachment_key ON attachment(media_key)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS attachment")
        onCreate(db)
    }

    /** writes the row for a file that just went up or came down; one row per media key. */
    fun put(messageId: Long, meta: MediaMeta, mime: String = meta.mime, size: Long = meta.size) {
        val v = ContentValues()
        v.put("message_id", messageId)
        v.put("media_key", meta.mediaKey)
        v.put("mime", mime)
        v.put("size", size)
        v.put("alg", meta.algorithm)
        v.put("iv", meta.nonce)
        v.put("plain_size", meta.plainSize)
        v.put("created_at", System.currentTimeMillis())
        writableDatabase.insertWithOnConflict("attachment", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** the attachments of one message, oldest first. */
    fun forMessage(messageId: Long): List<Row> {
        val out = ArrayList<Row>()
        readableDatabase.rawQuery(
            "SELECT message_id, media_key, mime, size, alg, iv, plain_size FROM attachment WHERE message_id = ? ORDER BY id",
            arrayOf(messageId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out.add(Row(
                    c.getLong(0),
                    MediaMeta(c.getString(1), c.getString(2) ?: "", c.getLong(3),
                        c.getString(4) ?: "", c.getString(5) ?: "", c.getLong(6)),
                    c.getString(2) ?: "",
                    c.getLong(3)
                ))
            }
        }
        return out
    }

    /** the descriptor for one media key, or null when this phone never saw that file. */
    fun get(mediaKey: String): MediaMeta? {
        readableDatabase.rawQuery(
            "SELECT media_key, mime, size, alg, iv, plain_size FROM attachment WHERE media_key = ? LIMIT 1",
            arrayOf(mediaKey)
        ).use { c ->
            if (c.moveToNext()) {
                return MediaMeta(c.getString(0), c.getString(1) ?: "", c.getLong(2),
                    c.getString(3) ?: "", c.getString(4) ?: "", c.getLong(5))
            }
        }
        return null
    }

    fun has(mediaKey: String): Boolean = get(mediaKey) != null

    fun all(): List<Row> {
        val out = ArrayList<Row>()
        readableDatabase.rawQuery(
            "SELECT message_id, media_key, mime, size, alg, iv, plain_size FROM attachment ORDER BY id", null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(Row(c.getLong(0),
                    MediaMeta(c.getString(1), c.getString(2) ?: "", c.getLong(3),
                        c.getString(4) ?: "", c.getString(5) ?: "", c.getLong(6)),
                    c.getString(2) ?: "", c.getLong(3)))
            }
        }
        return out
    }

    fun remove(mediaKey: String) {
        writableDatabase.delete("attachment", "media_key = ?", arrayOf(mediaKey))
    }

    private companion object {
        const val NAME = "attachments.db"
        const val VERSION = 1
    }
}
