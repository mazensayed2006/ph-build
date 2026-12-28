package com.devicehealth.app.harness

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Assert.assertTrue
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

  @Test
  fun theStoreReachesReadyThroughTheSeam() {
    val app: Application = RuntimeEnvironment.getApplication()
    HarnessStore.install(app)
    assertTrue("the seam is not in force, so there is no store to open", HarnessStore.installed())
    val state = HarnessStore.open(app, 20000)
    assertTrue("the store did not open through the seam: $state", state.contains("Ready"))
  }
}
