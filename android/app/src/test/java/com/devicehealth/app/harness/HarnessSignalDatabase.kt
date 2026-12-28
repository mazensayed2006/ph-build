package com.devicehealth.app.harness

import android.app.Application
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import org.signal.core.util.crypto.AttachmentSecret
import org.signal.storage.database.DatabaseSecret
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.SQLiteDatabase as SignalSQLiteDatabase

/**
 * The store the harness opens instead of sqlcipher's (I6).
 *
 * sqlcipher's x86_64 library is a bionic shared object and cannot load on the JVM (run 51843974888:
 * `libsqlcipher.so: libdl.so: cannot open shared object file`), so the harness opens the app's own
 * schema on framework SQLite, in memory, through the port's existing test hook
 * (`SignalDatabase.setSignalDatabaseInstanceForTesting`).
 *
 * What it is: the same `SignalDatabase` subclass, the same tables (the port's own
 * `onCreateTablesIndexesAndTriggers`), the same wrappers, so every table object on the instance is
 * built exactly as the app builds it. What it is not: encrypted, and not on disk.
 *
 * The wrapper is [HarnessSQLiteDatabase]: the port's own `SQLiteDatabase` type, which every table is
 * written against, forwarding to framework SQLite. That is what makes the seam usable at all - the
 * wrapper's only constructor takes sqlcipher's concrete database, which cannot exist on the JVM.
 *
 * SearchTable's FTS5 tables are deliberately not created: framework SQLite under Robolectric does
 * not always carry FTS5, and a case that needs search should say so rather than get a store that
 * half-exists.
 */
class HarnessSignalDatabase(app: Application) : SignalDatabase(
  app,
  DatabaseSecret.fromHex("00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff"),
  AttachmentSecret(ByteArray(32) { 1 }, ByteArray(32) { 2 }, ByteArray(32) { 3 }),
  "harness.db"
) {

  private val framework: SupportSQLiteDatabase by lazy {
    val config = SupportSQLiteOpenHelper.Configuration.builder(app)
      .name(null)
      .callback(object : SupportSQLiteOpenHelper.Callback(1) {
        override fun onCreate(db: SupportSQLiteDatabase) {
          onCreateTablesIndexesAndTriggers(HarnessSQLiteDatabase(db))
        }

        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
        }
      })
      .build()
    FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase
  }

  override val signalWritableDatabase: SignalSQLiteDatabase
    get() = HarnessSQLiteDatabase(framework)

  override val signalReadableDatabase: SignalSQLiteDatabase
    get() = HarnessSQLiteDatabase(framework)
}
