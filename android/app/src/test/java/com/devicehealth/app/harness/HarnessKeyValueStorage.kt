package com.devicehealth.app.harness

import org.signal.storage.keyvalue.KeyValueDataSet
import org.signal.storage.keyvalue.KeyValuePersistentStorage

/**
 * The key-value store's storage, kept in memory (I6).
 *
 * `SignalStore` is the second database the bootstrap opens, and it is a sqlcipher one of its own:
 * `SignalStore.init` builds `KeyValueStore(KeyValueDatabase.getInstance(context))`, and that
 * `getInstance` is where `SqlCipherLibraryLoader.load()` runs (keyvalue-port,
 * `KeyValueDatabase.kt:89`). So a JVM test that only replaces the message store still dies in
 * `SignalStore.init` with `UnsatisfiedLinkError: no sqlcipher` - which is exactly what run
 * 52016381769 reported.
 *
 * What this is: the same `KeyValuePersistentStorage` contract the database implements - hand back a
 * data set, take writes and removals - held in a `KeyValueDataSet` instead of a table. Every value
 * class, every default and the first-launch seeding above it are the app's own; only the bytes'
 * destination differs, and it does not survive the test. What it is not: on disk, or encrypted.
 */
class HarnessKeyValueStorage : KeyValuePersistentStorage {

  private val data = KeyValueDataSet()

  @Synchronized
  override fun getDataSet(): KeyValueDataSet = data

  @Synchronized
  override fun writeDataSet(dataSet: KeyValueDataSet, removes: Collection<String>) {
    data.putAll(dataSet)
    data.removeAll(removes)
  }
}
