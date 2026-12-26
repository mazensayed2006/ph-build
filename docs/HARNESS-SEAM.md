## The store seam (I6)

The component harness runs on the JVM. Before this, every case that needed the store was a BLOCK:
`StoreInit.start` calls `SqlCipherLibraryLoader.load()` first, and sqlcipher's Android library is a
bionic shared object, so on the JVM it fails with `libcipher.so: libdl.so: cannot open shared object
file` (run 51843974888) or `UnsatisfiedLinkError: no sqlcipher in java.library.path`. Nothing under
that line could run.

Three pieces make the store open on the JVM, and they are all inert outside a test.

### 1. `StoreInit`: the seam (`android/java/com/devicehealth/app/StoreInit.kt`)

- `setTestEngine("PLAIN_SQLITE")` - ask for framework SQLite. Anything else, or nothing, is the
  shipped path.
- `testEngineInForce()` - the read-back: the engine this store was opened with, else the one the
  next open will use. A flag that was set proves nothing on its own.
- `resetForTest()` - puts the bootstrap back to "not started" and bumps a generation counter.

The reset and the counter are not optional. Robolectric builds the Application before the test body
runs, and `PhoneHealthApp.onCreate` calls `StoreInit.start`, so the sqlcipher attempt is usually
still in flight when the test takes over. Without the generation, that attempt lands afterwards and
overwrites the state with the failure of an open nobody asked for; run 52016381769 failed exactly
that way, with the harness's own open already under way.

With no test engine set, `start()` runs the same steps in the same order it always did.

### 2. `HarnessSQLiteDatabase` (test sources)

`org.thoughtcrime.securesms.database.SQLiteDatabase` is the wrapper every table is written against,
and its only constructor takes sqlcipher's concrete `net.zetetic.database.sqlcipher.SQLiteDatabase`.
That is why a framework database could not be handed to the tables.

This subclass keeps the wrapper's type - so the tables, the port's own DDL and the app's call sites
are untouched - and forwards every operation the tables use to a `SupportSQLiteDatabase`. Anything
sqlcipher-only and untranslatable throws `UnsupportedOperationException` with the method name:
`compileStatement`, `queryWithFactory`, `rawQueryWithFactory`, `getAttachedDbs`. A case that needs
one of those fails loudly and says which path is missing instead of getting an empty result.

### 3. `HarnessKeyValueStorage` (test sources)

`SignalStore` is the second database, and it is a sqlcipher one of its own: `SignalStore.init`
builds `KeyValueStore(KeyValueDatabase.getInstance(context))`, and that `getInstance` calls
`SqlCipherLibraryLoader.load()` (keyvalue-port, `KeyValueDatabase.kt:89`). Replacing only the
message store still dies there.

`HarnessStore` installs a `SignalStore` over a `KeyValuePersistentStorage` that keeps the same data
set in memory, through the store's own `testInject` hook, before `StoreInit.start`. `init` is then a
no-op and the first-launch seeding runs against the app's real values classes.

### What a test sees, and what it does not

- The app's own schema: `SignalDatabase` subclass, the port's `onCreateTablesIndexesAndTriggers`, the
  same table objects built the way the app builds them.
- The app's own startup: first-launch seeding, read-receipt default, blob store, remote config, job
  loop, registration check - the real steps, in their real order.
- Not on disk, and not encrypted. Values live in memory for the length of the test.
- `SearchTable`'s FTS5 tables are deliberately not created: framework SQLite under Robolectric does
  not always carry FTS5, and a case that needs search should say so rather than get a store that
  half-exists.
- The throwing surface above. If a table starts using `compileStatement`, the harness says so.
