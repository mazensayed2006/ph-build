package com.devicehealth.app.harness

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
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
}
