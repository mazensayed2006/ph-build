package com.devicehealth.app.harness

import android.app.Application
import com.devicehealth.app.StoreInit
import org.signal.storage.keyvalue.KeyValueStore
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.keyvalue.SignalStore

/**
 * The harness half of the store seam (I6). See docs/HARNESS-SEAM.md.
 *
 * Two things, in this order, because the second is worthless without the first: ask the app for
 * framework SQLite (`StoreInit.setTestEngine`), then install the store that engine expects
 * (`SignalDatabase.setSignalDatabaseInstanceForTesting`). The app half does not construct a store -
 * it cannot, the tables hang off a subclass - so a seam set with no store installed still fails on
 * `SignalStore.requireStore`, which `harness.sh` reports as BLOCK rather than green.
 */
object HarnessStore {

  const val PLAIN_SQLITE = "PLAIN_SQLITE"

  /**
   * Set the engine, put the bootstrap back to "not started", and install the framework store.
   *
   * The reset is not optional: Robolectric builds the Application before the test body runs and
   * `PhoneHealthApp.onCreate` calls `StoreInit.start`, so by the time a test gets control the store
   * has already been attempted on sqlcipher, its library has failed to load, and the state is Failed
   * for good - with `SignalDatabase.instance` already holding whatever that attempt left behind.
   * Without the reset the seam would be set after the only open that mattered.
   */
  @JvmStatic
  fun install(app: Application) {
    StoreInit.setTestEngine(PLAIN_SQLITE)
    StoreInit.resetForTest()
    SignalDatabase.setSignalDatabaseInstanceForTesting(HarnessSignalDatabase(app))
    /* The second database. `SignalStore.init` would open `KeyValueDatabase`, which loads sqlcipher
       before it reads a single value, so it has to be in place before `StoreInit.start` reaches it.
       `testInject` is the store's own test hook, and `init` is a no-op once the instance is set. */
    SignalStore.testInject(SignalStore(app, KeyValueStore(HarnessKeyValueStorage())))
  }

  /** What the app says is in force - the read-back, not the request. */
  @JvmStatic
  fun engineInForce(): String = StoreInit.testEngineInForce()

  /** True only when both halves are in place: the engine, and a store that came from this harness. */
  @JvmStatic
  fun installed(): Boolean =
    PLAIN_SQLITE == engineInForce() && SignalDatabase.instance is HarnessSignalDatabase

  /** Open the store through the seam and hand back the state sentence, so a failing case says why. */
  @JvmStatic
  fun open(app: Application, millis: Long): String {
    StoreInit.start(app)
    val state = StoreInit.await(millis)
    val reason = (state as? StoreInit.State.Failed)?.reason
    return if (reason != null) "Failed: $reason" else state.toString()
  }
}
