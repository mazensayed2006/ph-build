package com.devicehealth.app.harness

import com.devicehealth.app.update.UpdateHttp
import com.devicehealth.app.update.UpdateManifest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * OURS. The updater's decisions that can be held without a server or a phone.
 *
 * Robolectric, because the manifest is parsed with org.json: on the plain JVM the android.jar stub
 * throws "Stub!" and both manifest cases fail for a reason that has nothing to do with the code -
 * measured, run 52508811747, two of ten red.
 *
 * What is proven here: the answer to a range request is read the way the four rules say (append on a
 * matching 206, start again on a 200, start again on a 206 that is not the slice we asked for, stop
 * on a 416), and a manifest without a full hash, a size and a key is refused rather than downloaded.
 *
 * What is NOT proven here, and cannot be: the bytes actually landing in the .part file, the rename
 * after the checks, the certificate comparison, the installer, and every pixel of the six states.
 * Those need a device.
 */
@RunWith(RobolectricTestRunner::class)
class UpdateRulesTest {

  private fun plan(code: Int, from: Long, range: String?) = UpdateHttp.plan(code, from, range)

  @Test
  fun a206ThatStartsWhereWeAskedIsAppended() {
    val p = plan(206, 2_000L, "bytes 2000-2999/3000")
    assertEquals(UpdateHttp.OK.toLong(), p[0])
    assertEquals(2_000L, p[1])
    assertEquals(3_000L, p[2])
  }

  @Test
  fun a206ThatStartsSomewhereElseStartsTheFileAgain() {
    val p = plan(206, 2_000L, "bytes 1000-2999/3000")
    assertEquals(UpdateHttp.RESTART.toLong(), p[0])
    assertEquals(0L, p[1])
  }

  @Test
  fun a200ToARequestWithNoRangeIsTheWholeFile() {
    /* a first download sends no Range, so the answer is a 200 and from is 0. Reading that as "the
       range was ignored" made every first download restart and then fail. */
    val p = plan(200, 0L, null)
    assertEquals(UpdateHttp.OK.toLong(), p[0])
    assertEquals(0L, p[1])
  }

  @Test
  fun a200ToARangeRequestStartsTheFileAgain() {
    /* the server ignored the range and sent the whole file: appending it would corrupt the package */
    val p = plan(200, 2_000L, null)
    assertEquals(UpdateHttp.RESTART.toLong(), p[0])
    assertEquals(0L, p[1])
  }

  @Test
  fun a416MeansThePartialIsPastTheEndOfWhatTheWorkerHolds() {
    val p = plan(416, 9_000L, "bytes */3000")
    assertEquals(UpdateHttp.PAST_END.toLong(), p[0])
  }

  @Test
  fun a206WithAnUnknownTotalStillAppends() {
    val p = plan(206, 0L, "bytes 0-99/*")
    assertEquals(UpdateHttp.OK.toLong(), p[0])
    assertEquals(0L, p[1])
    assertTrue(p[2] < 0L)
  }

  @Test
  fun a206WithNoUsableContentRangeStartsAgain() {
    assertEquals(UpdateHttp.RESTART.toLong(), plan(206, 500L, null)[0])
    assertEquals(UpdateHttp.RESTART.toLong(), plan(206, 500L, "chunks 500-999/1000")[0])
  }

  @Test
  fun aManifestWithoutAHashOrASizeIsRefused() {
    val good = JSONObject(
      """{"versionCode":77,"versionName":"1.4.2-abc","sha256":"${"a".repeat(64)}","size":5600000,"url":"https://example.invalid/api/update/apk"}"""
    )
    val m = UpdateManifest.from(good)
    assertEquals(77, m!!.versionCode)
    assertEquals(5_600_000L, m.size)

    assertNull("no hash", UpdateManifest.from(JSONObject("""{"versionCode":77,"size":1,"url":"/api/update/apk"}""")))
    assertNull("short hash", UpdateManifest.from(JSONObject("""{"versionCode":77,"sha256":"abc","size":1,"url":"/api/update/apk"}""")))
    assertNull("not hex", UpdateManifest.from(JSONObject("""{"versionCode":77,"sha256":"${"z".repeat(64)}","size":1,"url":"/api/update/apk"}""")))
    assertNull("no size", UpdateManifest.from(JSONObject("""{"versionCode":77,"sha256":"${"a".repeat(64)}","url":"/api/update/apk"}""")))
    assertNull("nothing published", UpdateManifest.from(JSONObject("""{"versionCode":0}""")))
  }

  @Test
  fun onlyTheWorkersOwnNoBuildMeansUpToDate() {
    /* a 404 has two meanings: nothing published, and this deployment has no such route at all. The
       standby origin answers 404 for /api/update today, and a phone on the fallback that read that
       as "up to date" would never check again. */
    assertTrue(UpdateHttp.isNoBuild("""{"code":"no_build"}"""))
    assertTrue(!UpdateHttp.isNoBuild("""{"error":"not found"}"""))
    assertTrue(!UpdateHttp.isNoBuild("<html>404</html>"))
    assertTrue(!UpdateHttp.isNoBuild(""))
    assertTrue(!UpdateHttp.isNoBuild(null))
  }

  @Test
  fun anOlderBuildIsNotAnUpdate() {
    val m = UpdateManifest(76, "1.4.2-old", "a".repeat(64), 10L, "u/76-x.apk")
    assertTrue(!m.isNewerThan(76))
    assertTrue(!m.isNewerThan(77))
    assertTrue(m.isNewerThan(75))
  }
}
