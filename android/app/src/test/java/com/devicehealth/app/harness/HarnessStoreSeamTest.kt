package com.devicehealth.app.harness

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * I6: the store seam is in force, and the store opens because of it.
 *
 * Three assertions in order, because each is worthless without the one before it:
 *   1. the engine the app reports in force is the one the test asked for - the read-back;
 *   2. the store in the app's hand is this harness's, not one opened on disk;
 *   3. the store reaches Ready through that seam, and the sentence says why when it does not.
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.SQLiteMode(org.robolectric.annotation.SQLiteMode.Mode.LEGACY)
class HarnessStoreSeamTest {

  /** closes the store and sweeps the data dir: see HarnessTearDown for why */
  @get:Rule
  val tearDown = HarnessTearDown()

  @After
  fun takeTheStoreBackOut() {
    HarnessStore.close()
  }

  @Test
  fun theSeamIsTheEngineInForce() {
    val app: Application = RuntimeEnvironment.getApplication()
    HarnessStore.install(app)
    assertEquals(
      "the store would have been opened by the app's own path, not by the test's",
      HarnessStore.PLAIN_SQLITE,
      HarnessStore.engineInForce()
    )
  }

  @Test
  fun theStoreInTheAppsHandIsTheHarnesses() {
    val app: Application = RuntimeEnvironment.getApplication()
    HarnessStore.install(app)
    assertTrue("no framework store was installed, so there is nothing for the app to open",
      HarnessStore.installed())
  }

  /**
   * THE ACI IDENTITY PAIR, WRITTEN AND READ BACK (fresh install, 28/12).
   *
   * The chat on a clean install fails with "NullPointerException: no message at
   * AccountValues.getAciIdentityKey" (PH-C8C6). `generateAciIdentityKeyIfNecessary` writes the pair
   * through the key-value store's own beginWrite/commit, and `hasAciIdentityKey` answers from the
   * PUBLIC key alone - so a pair whose private half did not land reads as "set" and then throws when
   * the getter builds the IdentityKeyPair. This case asks the two questions the device cannot:
   * does the write come back, and does the getter read the same pair it wrote.
   */
  @Test
  fun theAciIdentityPairIsWrittenAndReadBack() {
    val app: Application = RuntimeEnvironment.getApplication()
    HarnessStore.install(app)
    assertTrue("the seam is not in force", HarnessStore.installed())
    val state = HarnessStore.open(app, 20000)
    assertTrue("the store did not open through the seam: $state", state.contains("Ready"))

    val account = org.thoughtcrime.securesms.keyvalue.SignalStore.account
    assertTrue("a fresh store already has an ACI identity key", !account.hasAciIdentityKey())

    account.generateAciIdentityKeyIfNecessary()
    assertTrue("the pair was generated and hasAciIdentityKey still says no", account.hasAciIdentityKey())

    /* the getter is the thing that throws on the phone; it must read the pair back whole */
    val pair = account.aciIdentityKey
    assertTrue("the public half came back empty", pair.publicKey.serialize().isNotEmpty())
    assertTrue("the private half came back empty", pair.privateKey.serialize().isNotEmpty())
  }

  @Test
  fun theStoreReachesReadyThroughTheSeam() {
    val app: Application = RuntimeEnvironment.getApplication()
    HarnessStore.install(app)
    assertTrue("the seam is not in force, so there is no store to open", HarnessStore.installed())
    val state = HarnessStore.open(app, 20000)
    assertTrue("the store did not open through the seam: $state", state.contains("Ready"))
  }
}
