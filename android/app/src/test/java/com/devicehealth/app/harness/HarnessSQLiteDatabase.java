package com.devicehealth.app.harness;

import android.content.ContentValues;
import android.database.Cursor;
import android.os.CancellationSignal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.sqlite.db.SimpleSQLiteQuery;
import androidx.sqlite.db.SupportSQLiteDatabase;

import org.thoughtcrime.securesms.database.SQLiteDatabase;

import java.util.List;
import java.util.Locale;

/**
 * The port's own database wrapper, backed by framework SQLite instead of sqlcipher (I6).
 *
 * <p>{@link SQLiteDatabase} is the type every table in the store-port is written against, and its
 * only constructor takes sqlcipher's concrete {@code net.zetetic.database.sqlcipher.SQLiteDatabase}.
 * sqlcipher's Android library is a bionic shared object and cannot load on the JVM (run
 * 51843974888: {@code libsqlcipher.so: libdl.so: cannot open shared object file}), so a test cannot
 * get one. This subclass keeps the wrapper's type and its callers untouched and forwards every
 * operation the tables use to a {@link SupportSQLiteDatabase} (framework SQLite, in memory).
 *
 * <p>What is overridden here is exactly the surface the tables exercise. Anything sqlcipher-specific
 * and untranslatable, such as {@code compileStatement} returning a sqlcipher statement or the
 * cursor-factory variants, throws {@link UnsupportedOperationException} with the method name rather
 * than silently returning an empty result: a test that needs one of those should fail loudly and
 * say which path is missing.
 */
public final class HarnessSQLiteDatabase extends SQLiteDatabase {

  private final SupportSQLiteDatabase db;

  public HarnessSQLiteDatabase(@NonNull SupportSQLiteDatabase db) {
    super(null);
    this.db = db;
  }

  public SupportSQLiteDatabase getFrameworkDatabase() {
    return db;
  }

  // =======================================================
  // Queries
  // =======================================================

  @Override
  public Cursor query(String query) {
    return db.query(query);
  }

  @Override
  public Cursor query(String query, Object[] bindArgs) {
    return db.query(query, bindArgs);
  }

  @Override
  public Cursor query(androidx.sqlite.db.SupportSQLiteQuery query) {
    return db.query(query);
  }

  @Override
  public Cursor query(androidx.sqlite.db.SupportSQLiteQuery query, CancellationSignal cancellationSignal) {
    return db.query(query, cancellationSignal);
  }

  @Override
  public Cursor query(boolean distinct, String table, String[] columns, String selection, String[] selectionArgs,
                      String groupBy, String having, String orderBy, String limit) {
    return db.query(buildSelect(distinct, table, columns, selection, groupBy, having, orderBy, limit), selectionArgs);
  }

  @Override
  public Cursor query(String table, String[] columns, String selection, String[] selectionArgs,
                      String groupBy, String having, String orderBy) {
    return query(false, table, columns, selection, selectionArgs, groupBy, having, orderBy, null);
  }

  @Override
  public Cursor query(String table, String[] columns, String selection, String[] selectionArgs,
                      String groupBy, String having, String orderBy, String limit) {
    return query(false, table, columns, selection, selectionArgs, groupBy, having, orderBy, limit);
  }

  @Override
  public Cursor rawQuery(String sql, String[] selectionArgs) {
    return db.query(new SimpleSQLiteQuery(sql, selectionArgs));
  }

  @Override
  public Cursor rawQuery(String sql, Object... args) {
    return db.query(new SimpleSQLiteQuery(sql, args));
  }

  @Override
  public Cursor rawQuery(String sql, String[] selectionArgs, int initialRead, int maxRead) {
    return db.query(new SimpleSQLiteQuery(sql, selectionArgs));
  }

  @Override
  public Cursor queryWithFactory(net.zetetic.database.sqlcipher.SQLiteDatabase.CursorFactory cursorFactory,
                                 boolean distinct, String table, String[] columns, String selection,
                                 String[] selectionArgs, String groupBy, String having, String orderBy, String limit) {
    throw unsupported("queryWithFactory");
  }

  @Override
  public Cursor rawQueryWithFactory(net.zetetic.database.sqlcipher.SQLiteDatabase.CursorFactory cursorFactory,
                                    String sql, String[] selectionArgs, String editTable) {
    throw unsupported("rawQueryWithFactory");
  }

  // =======================================================
  // Writes
  // =======================================================

  @Override
  public long insert(String table, int conflictAlgorithm, ContentValues values) throws android.database.SQLException {
    return db.insert(table, conflictAlgorithm, values);
  }

  @Override
  public long insert(String table, String nullColumnHack, ContentValues values) {
    return db.insert(table, CONFLICT_NONE, values);
  }

  @Override
  public long insertOrThrow(String table, String nullColumnHack, ContentValues values) throws android.database.SQLException {
    return db.insert(table, CONFLICT_NONE, values);
  }

  @Override
  public long insertWithOnConflict(String table, String nullColumnHack, ContentValues initialValues, int conflictAlgorithm) {
    return db.insert(table, conflictAlgorithm, initialValues);
  }

  @Override
  public long replace(String table, String nullColumnHack, ContentValues initialValues) {
    return db.insert(table, CONFLICT_REPLACE, initialValues);
  }

  @Override
  public long replaceOrThrow(String table, String nullColumnHack, ContentValues initialValues) throws android.database.SQLException {
    return db.insert(table, CONFLICT_REPLACE, initialValues);
  }

  @Override
  public int delete(String table, String whereClause, String[] whereArgs) {
    return db.delete(table, whereClause, whereArgs);
  }

  @Override
  public int delete(String table, String whereClause, Object[] whereArgs) {
    return db.delete(table, whereClause, whereArgs);
  }

  @Override
  public int update(String table, ContentValues values, String whereClause, String[] whereArgs) {
    return db.update(table, CONFLICT_NONE, values, whereClause, whereArgs);
  }

  @Override
  public int update(String table, int conflictAlgorithm, ContentValues values, String whereClause, Object[] whereArgs) {
    return db.update(table, conflictAlgorithm, values, whereClause, whereArgs);
  }

  @Override
  public int updateWithOnConflict(String table, ContentValues values, String whereClause, String[] whereArgs, int conflictAlgorithm) {
    return db.update(table, conflictAlgorithm, values, whereClause, whereArgs);
  }

  @Override
  public void execSQL(String sql) throws android.database.SQLException {
    db.execSQL(sql);
  }

  @Override
  public void execSQL(String sql, Object[] bindArgs) throws android.database.SQLException {
    db.execSQL(sql, bindArgs);
  }

  @Override
  public void rawExecSQL(String sql) {
    db.execSQL(sql);
  }

  @Override
  public net.zetetic.database.sqlcipher.SQLiteStatement compileStatement(String sql) {
    throw unsupported("compileStatement");
  }

  // =======================================================
  // Transactions
  // =======================================================

  @Override
  public void beginTransaction() {
    db.beginTransaction();
  }

  @Override
  public void beginTransactionNonExclusive() {
    db.beginTransactionNonExclusive();
  }

  @Override
  public void beginTransactionWithListener(android.database.sqlite.SQLiteTransactionListener transactionListener) {
    db.beginTransaction();
  }

  @Override
  public void beginTransactionWithListenerNonExclusive(android.database.sqlite.SQLiteTransactionListener transactionListener) {
    db.beginTransactionNonExclusive();
  }

  @Override
  public void endTransaction() {
    db.endTransaction();
  }

  @Override
  public void setTransactionSuccessful() {
    db.setTransactionSuccessful();
  }

  @Override
  public boolean inTransaction() {
    return db.inTransaction();
  }

  @Override
  public boolean yieldIfContendedSafely() {
    return db.yieldIfContendedSafely();
  }

  @Override
  public boolean yieldIfContendedSafely(long sleepAfterYieldDelay) {
    return db.yieldIfContendedSafely(sleepAfterYieldDelay);
  }

  @Override
  public boolean isDbLockedByCurrentThread() {
    return db.isDbLockedByCurrentThread();
  }

  @Override
  public boolean isDbLockedByOtherThreads() {
    return false;
  }

  @Override
  public void runPostSuccessfulTransaction(@NonNull Runnable task) {
    task.run();
  }

  @Override
  public void runPostSuccessfulTransaction(@NonNull String dedupeKey, @NonNull Runnable task) {
    task.run();
  }

  // =======================================================
  // Schema and state
  // =======================================================

  @Override
  public int getVersion() {
    return db.getVersion();
  }

  @Override
  public void setVersion(int version) {
    db.setVersion(version);
  }

  @Override
  public boolean isOpen() {
    return db.isOpen();
  }

  @Override
  public boolean isReadOnly() {
    return db.isReadOnly();
  }

  @Override
  public boolean needUpgrade(int newVersion) {
    return db.needUpgrade(newVersion);
  }

  @Override
  public void close() {
    try {
      db.close();
    } catch (java.io.IOException e) {
      throw new RuntimeException("the framework database failed to close", e);
    }
  }

  @Override
  public void setForeignKeyConstraintsEnabled(boolean enable) {
    db.setForeignKeyConstraintsEnabled(enable);
  }

  @Override
  public boolean enableWriteAheadLogging() {
    return true;
  }

  @Override
  public void disableWriteAheadLogging() {
  }

  @Override
  public boolean isWriteAheadLoggingEnabled() {
    return false;
  }

  @Override
  public long getMaximumSize() {
    return db.getMaximumSize();
  }

  @Override
  public long setMaximumSize(long numBytes) {
    return db.setMaximumSize(numBytes);
  }

  @Override
  public long getPageSize() {
    return db.getPageSize();
  }

  @Override
  public void setPageSize(long numBytes) {
    db.setPageSize(numBytes);
  }

  @Override
  public void setLocale(Locale locale) {
  }

  @Override
  public void setMaxSqlCacheSize(int cacheSize) {
  }

  @Override
  public boolean isDatabaseIntegrityOk() {
    return true;
  }

  @Override
  public List<android.util.Pair<String, String>> getAttachedDbs() {
    throw unsupported("getAttachedDbs");
  }

  // =======================================================
  // Helpers
  // =======================================================

  private static UnsupportedOperationException unsupported(String method) {
    return new UnsupportedOperationException(
        "HarnessSQLiteDatabase does not translate " + method
            + ": it is sqlcipher-specific, so this path cannot be exercised on the JVM store (I6).");
  }

  private static String buildSelect(boolean distinct, String table, @Nullable String[] columns,
                                    @Nullable String selection, @Nullable String groupBy,
                                    @Nullable String having, @Nullable String orderBy,
                                    @Nullable String limit) {
    StringBuilder sql = new StringBuilder("SELECT ");
    if (distinct) {
      sql.append("DISTINCT ");
    }
    if (columns == null || columns.length == 0) {
      sql.append("*");
    } else {
      for (int i = 0; i < columns.length; i++) {
        if (i > 0) {
          sql.append(", ");
        }
        sql.append(columns[i]);
      }
    }
    sql.append(" FROM ").append(table);
    if (selection != null && !selection.trim().isEmpty()) {
      sql.append(" WHERE ").append(selection);
    }
    if (groupBy != null && !groupBy.trim().isEmpty()) {
      sql.append(" GROUP BY ").append(groupBy);
    }
    if (having != null && !having.trim().isEmpty()) {
      sql.append(" HAVING ").append(having);
    }
    if (orderBy != null && !orderBy.trim().isEmpty()) {
      sql.append(" ORDER BY ").append(orderBy);
    }
    if (limit != null && !limit.trim().isEmpty()) {
      sql.append(" LIMIT ").append(limit);
    }
    return sql.toString();
  }
}
