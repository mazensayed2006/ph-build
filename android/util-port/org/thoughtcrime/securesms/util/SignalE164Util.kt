/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.util

import org.signal.core.util.BidiUtil
import org.signal.core.util.E164Util
import org.signal.core.util.LRUCache
import org.signal.core.util.logging.Log
import org.signal.core.util.Util
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.keyvalue.SignalStore

/**
 * A wrapper around [E164Util] that automatically handles fetching our own number and caching formatters.
 */
object SignalE164Util {

  private val TAG = Log.tag(SignalE164Util::class.java)

  /**
   * The country code used in place of a real one for accounts without a phone number, allowing locale-based
   * remote configs to target them.
   */
  const val NUMBERLESS_COUNTRY_CODE: Int = 99999

  private val cachedFormatters: MutableMap<String, E164Util.Formatter> = LRUCache(2)
  private val defaultFormatter: E164Util.Formatter by lazy {
    E164Util.Formatter(
      localNumber = null,
      localAreaCode = null,
      localRegionCode = Util.getSimCountryIso(AppDependencies.application).orElse("US")
    )
  }

  /**
   * Formats the number for human-readable display. e.g. "(555) 555-5555"
   */
  @JvmStatic
  fun prettyPrint(input: String): String {
    return BidiUtil.forceLtr(getFormatter().prettyPrint(input))
  }

  /**
   * Returns the country code for the local number, if present. Otherwise, it returns 0.
   */
  fun getLocalCountryCode(): Int {
    return getFormatter().localNumber?.countryCode ?: 0
  }

  /**
   * The country code to use when evaluating locale-based remote configs. Accounts without a phone number are
   * represented by [NUMBERLESS_COUNTRY_CODE].
   */
  @JvmStatic
  fun getRemoteConfigCountryCode(): Int {
    /* a blank stored number is no number (see getFormatter): it must not reach the parser either */
    val stored = SignalStore.account.e164
    return if (stored == null || stored.isBlank()) NUMBERLESS_COUNTRY_CODE else getLocalCountryCode()
  }

  /**
   * Formats the number as an E164, or null if the number cannot be reasonably interpreted as a phone number.
   * This does not check if the number is *valid* for a given region. Instead, it's very lenient and just
   * does it's best to interpret the input string as a number that could be put into the E164 format.
   *
   * Note that shortcodes will not have leading '+' signs.
   *
   * In other words, if this method returns null, you likely do not have anything that could be considered
   * a phone number.
   */
  @JvmStatic
  fun formatAsE164(input: String): String? {
    return getFormatter().formatAsE164(input)
  }

  /**
   * Formats the number as an E164, or null if the number cannot be reasonably interpreted as a phone number, or if
   * the number is a shortcode (<= 6 digits, excluding leading '+' and zeroes).
   *
   * This does not check if the number is *valid* for a given region. Instead, it's very lenient and just
   * does it's best to interpret the input string as a number that could be put into the E164 format.
   *
   * Note that shortcodes will return null.
   *
   * In other words, if this method returns null, you likely do not have anything that could be considered
   * a phone number.
   */
  @JvmStatic
  fun formatNonShortCodeAsE164(input: String): String? {
    return getFormatter().formatAsE164(input)?.takeIf { !getFormatter().isValidShortNumber(input) }
  }

  /**
   * Returns true if the input string can be considered an E164. Specifically, it returns true if we could figure out how to format it as an E164.
   */
  @JvmStatic
  fun isPotentialE164(input: String): Boolean {
    return formatAsE164(input) != null
  }

  /**
   * Performs the same check as [isPotentialE164], with the additional validation to check if there are more than 6 digits in the number.
   * When counting digits, leading zeroes and '+' will be ignored.
   */
  fun isPotentialNonShortCodeE164(input: String): Boolean {
    return formatNonShortCodeAsE164(input) != null
  }

  private fun getFormatter(): E164Util.Formatter {
    /* a blank number is no number: the account may have been created without one, and `setE164("")`
       stores exactly that. Signal's own code tests for null, so a "" would look like a real number
       here and reach the parser. */
    val localNumber = SignalStore.account.e164?.takeIf { it.isNotBlank() } ?: return defaultFormatter
    val formatter = cachedFormatters[localNumber]
    if (formatter != null) {
      return formatter
    }

    synchronized(cachedFormatters) {
      val formatter = cachedFormatters[localNumber]
      if (formatter != null) {
        return formatter
      }

      /* A stored value that is not a phone number must not take the formatter with it. This is what
         killed PushMediaConstraints' enum initializer on device: an unparseable number threw
         NumberParseException out of a static initializer, so every attachment compression job on that
         process failed afterwards, not just the one that asked. The device's own region answers
         instead, which is the same answer a phone with no account gets. */
      val newFormatter = try {
        E164Util.createFormatterForE164(localNumber)
      } catch (t: Throwable) {
        Log.w(TAG, "the stored number is not a phone number; falling back to the device region", t)
        defaultFormatter
      }
      cachedFormatters[localNumber] = newFormatter
      return newFormatter
    }
  }
}
