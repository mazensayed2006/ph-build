/*
 * OURS, not theirs. Their build gets the app's language handling from a Play Core module this slice
 * does not carry, and the app calls it in a fixed shape:
 *
 *   AppLocale.initialize(context, languages, splits, languageSupplier)
 *   AppLocale.isSplitInstall() / prepareOverrideConfiguration(config) / onConfigurationChanged(c, config)
 *   AppLocale.getTargetLocale() / getResolvedLocale() / preferredLocales
 *
 * So the contract is those call sites. Every language this app supports is inside the APK, so there
 * is no split install: the target locale is the language the person picked, and the system locale
 * when they have not picked one.
 */

package org.signal.locale

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale
import java.util.function.Supplier

object AppLocale {

  @Volatile
  private var languageSupplier: Supplier<String?>? = null

  /** Called once from ApplicationContext. Nothing to install: the packs ship in the APK. */
  @JvmStatic
  fun initialize(context: Context, languages: String?, languageSplits: String?, languageSupplier: Supplier<String?>) {
    this.languageSupplier = languageSupplier
  }

  @JvmStatic
  fun isSplitInstall(): Boolean = false

  @JvmStatic
  fun prepareOverrideConfiguration(configuration: Configuration) {
    configuration.setLocales(LocaleList(getTargetLocale()))
  }

  @JvmStatic
  fun onConfigurationChanged(context: Context, configuration: Configuration) = Unit

  /** The locale the app should show, from the stored language or the system default. */
  @JvmStatic
  fun getTargetLocale(): Locale {
    val language = languageSupplier?.get()
    if (language.isNullOrBlank()) {
      return Locale.getDefault()
    }
    return Locale.forLanguageTag(language)
  }

  @JvmStatic
  fun getResolvedLocale(): Locale = getTargetLocale()

  @JvmStatic
  val preferredLocales: List<Locale>
    get() = listOf(getTargetLocale())
}
