package com.devicehealth.app.harness

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.signal.core.util.Base64
import org.signal.libsignal.zkgroup.GenericServerPublicParams
import org.signal.libsignal.zkgroup.ServerPublicParams
import org.thoughtcrime.securesms.BuildConfig

/**
 * The zk group parameters in `BuildConfig` are real bytes, and they parse.
 *
 * The crash this exists for: `ZKGROUP_SERVER_PUBLIC_PARAMS` and `GENERIC_SERVER_PUBLIC_PARAMS` were
 * empty strings. `Base64.decode("")` is an empty byte array, not an error, so nothing failed until
 * something built a `ServerPublicParams` out of it - the native side threw `InvalidInputException`,
 * libsignal's `FilterExceptions` turned that into `AssertionError: Unexpected checked exception
 * class org.signal.libsignal.zkgroup.InvalidInputException`, and the phone crashed on every profile
 * upload with nothing in the message saying which constant was empty.
 *
 * A non-empty string does not prove anything either: a truncated or corrupted constant decodes
 * happily and throws at the same place. So these tests do what the app does at runtime - decode
 * with the same `Base64` and hand the bytes to the same constructors - and a constant that is
 * empty, truncated or garbage fails here, on the JVM, instead of on his phone.
 */
@RunWith(RobolectricTestRunner::class)
class ZkGroupParamsTest {

  /** closes the store and sweeps the data dir: see HarnessTearDown for why */
  @get:Rule
  val tearDown = HarnessTearDown()

  /**
   * `ServerPublicParams` - the one `ClientZkOperations` and `ProfileApiV2` build out of
   * `ZKGROUP_SERVER_PUBLIC_PARAMS`. The constructor is the assertion: it throws when the bytes are
   * not a serialized server public params.
   */
  @Test
  fun serverPublicParamsParse() {
    val decoded = Base64.decode(BuildConfig.ZKGROUP_SERVER_PUBLIC_PARAMS)

    assertTrue(
      "ZKGROUP_SERVER_PUBLIC_PARAMS decoded to nothing: the constant is empty",
      decoded.isNotEmpty()
    )

    ServerPublicParams(decoded)

    /* the platform decoder is what a caller outside libsignal reaches for; it must agree */
    assertArrayEquals(
      "android.util.Base64 and the app's Base64 disagree about ZKGROUP_SERVER_PUBLIC_PARAMS",
      decoded,
      android.util.Base64.decode(BuildConfig.ZKGROUP_SERVER_PUBLIC_PARAMS, android.util.Base64.DEFAULT)
    )
  }

  /**
   * `GenericServerPublicParams` - the generic half, built out of `GENERIC_SERVER_PUBLIC_PARAMS`,
   * which the call-link and archive credentials are built on.
   */
  @Test
  fun genericServerPublicParamsParse() {
    val decoded = Base64.decode(BuildConfig.GENERIC_SERVER_PUBLIC_PARAMS)

    assertTrue(
      "GENERIC_SERVER_PUBLIC_PARAMS decoded to nothing: the constant is empty",
      decoded.isNotEmpty()
    )

    GenericServerPublicParams(decoded)

    assertArrayEquals(
      "android.util.Base64 and the app's Base64 disagree about GENERIC_SERVER_PUBLIC_PARAMS",
      decoded,
      android.util.Base64.decode(BuildConfig.GENERIC_SERVER_PUBLIC_PARAMS, android.util.Base64.DEFAULT)
    )
  }

  /**
   * `BACKUP_SERVER_PUBLIC_PARAMS` - the third constant, and the one this build leaves empty on
   * purpose: the zkgroup type it carries is not in the libsignal this app was generated with, and
   * there is no Signal backup server here.
   *
   * Empty is allowed only because `ArchiveApiV2` refuses to be built without it. That refusal is
   * `BackupParams.require`, and this test proves both halves: a blank constant is refused by name,
   * and a non-blank one is handed to the same constructor the provider uses. A build that ships a
   * blank constant without the guard - the state that crashed the backup screen - fails here.
   */
  @Test
  fun backupServerPublicParamsAreGuarded() {
    val decoded = Base64.decode(BuildConfig.BACKUP_SERVER_PUBLIC_PARAMS)

    if (decoded.isEmpty()) {
      try {
        com.devicehealth.app.BackupParams.require(decoded)
        org.junit.Assert.fail(
          "BACKUP_SERVER_PUBLIC_PARAMS is empty and BackupParams.require accepted it: ArchiveApiV2 would be built with no zk params"
        )
      } catch (expected: com.devicehealth.app.BackupUnavailableException) {
        assertTrue(
          "the refusal must name the constant it is about",
          (expected.message ?: "").contains("BACKUP_SERVER_PUBLIC_PARAMS")
        )
      }
    } else {
      GenericServerPublicParams(decoded)
    }
  }

  /**
   * The guard itself, independent of what the build carries: null and an empty array are refused,
   * and a non-empty array is let through so the archive API can be the one to judge its contents.
   */
  @Test
  fun blankBackupParamsAreRefused() {
    val blanks = listOf<ByteArray?>(null, ByteArray(0))

    for (blank in blanks) {
      try {
        com.devicehealth.app.BackupParams.require(blank)
        org.junit.Assert.fail("BackupParams.require accepted a blank parameter set")
      } catch (expected: com.devicehealth.app.BackupUnavailableException) {
        assertTrue(
          "the refusal must name the constant it is about",
          (expected.message ?: "").contains("BACKUP_SERVER_PUBLIC_PARAMS")
        )
      }
    }

    com.devicehealth.app.BackupParams.require(byteArrayOf(1))
  }
}
