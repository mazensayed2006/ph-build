package org.thoughtcrime.securesms.util

import org.signal.donations.StripeApi
import org.thoughtcrime.securesms.BuildConfig

object Environment {
  private const val GOOGLE_PLAY_BILLING_APPLICATION_ID = "org.thoughtcrime.securesms"

  const val IS_STAGING: Boolean = BuildConfig.BUILD_ENVIRONMENT_TYPE == "Staging" || BuildConfig.BUILD_ENVIRONMENT_TYPE == "Pnp" || BuildConfig.BUILD_ENVIRONMENT_TYPE == "Backup"
  const val IS_NIGHTLY: Boolean = BuildConfig.BUILD_DISTRIBUTION_TYPE == "nightly"
  const val IS_WEBSITE: Boolean = BuildConfig.BUILD_DISTRIBUTION_TYPE == "website"
  const val IS_BENCHMARK: Boolean = BuildConfig.BUILD_VARIANT_TYPE == "Benchmark"
  const val IS_PERF: Boolean = BuildConfig.BUILD_VARIANT_TYPE == "Perf"

  @JvmField
  var IS_INSTRUMENTATION: Boolean = IS_BENCHMARK

  @JvmStatic
  fun isInternal(): Boolean {
    return !IS_INSTRUMENTATION && (BuildConfig.DEBUG || IS_NIGHTLY || IS_PERF || IS_STAGING)
  }

  @JvmField
  val IS_LINK_AND_SYNC_AVAILABLE: Boolean = true

  @JvmField
  val PHONENUMBERLESS_REGISTRATION: Boolean = true

  /** Whether this build is distributed through the Play Store, and so can use Google Play billing at all. */
  @JvmStatic
  fun supportsGooglePlayBilling(): Boolean {
    return BuildConfig.APPLICATION_ID == GOOGLE_PLAY_BILLING_APPLICATION_ID
  }

  object Backups {
    @JvmStatic
    fun supportsGooglePlayBilling(): Boolean {
      return Environment.supportsGooglePlayBilling()
    }

    @JvmStatic
    fun isNewFormatSupportedForLocalBackup(): Boolean = true
  }

  object Donations {
    /* There is no Google Pay configuration: this app has no Google Pay. */

    @JvmStatic
    @get:JvmName("getStripeConfiguration")
    val STRIPE_CONFIGURATION = StripeApi.Configuration(
      baseUrl = BuildConfig.STRIPE_BASE_URL,
      publishableKey = BuildConfig.STRIPE_PUBLISHABLE_KEY
    )
  }

  /* No Calling object: this app has no calls, so there is no SFU URL to point at and no staging
     variant of one. Removing it is the honest form of "calls are cancelled". */
}
