/*
 * OURS, not theirs. Their build gets language packs from a Play Core module this slice does not
 * carry, and the appearance screen calls into it in a fixed shape:
 *
 *   AppDependencies.languageSplitRepository.availability(language)
 *   AppDependencies.languageSplitRepository.install(language)
 *   AppDependencies.languageSplitRepository.confirm(sessionId, launcher)
 *   AppDependencies.languageSplitRepository.installMissingLanguagesIfNecessary(language)
 *
 * So the contract is those call sites. This app ships every language it supports inside the APK,
 * so nothing is ever missing and nothing ever downloads: availability is always Installed and
 * install finishes immediately. If a build turns up a different signature, this file is the one
 * to change.
 */

package org.signal.locale

import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Whether a language can be used right now. */
enum class LanguageAvailability {
  Installed,
  NeedsDownload,
  PlayStoreDisabled,
  PlayServicesDisabled,
  PlayStoreMissing
}

/** How an install is going. */
sealed interface LanguageInstallStatus {
  data class Downloading(val totalBytes: Long) : LanguageInstallStatus
  data class NeedsPlayConfirmation(val sessionId: Int) : LanguageInstallStatus
  data object Installed : LanguageInstallStatus
  data object Cancelled : LanguageInstallStatus
  data class Failed(
    val playErrorCode: Int,
    val isStorageFull: Boolean = false,
    val isPermanent: Boolean = false
  ) : LanguageInstallStatus
}

/**
 * Every language this app supports is inside the APK, so there is nothing to fetch and nothing to
 * install. The class exists so the appearance screen's contract holds.
 */
class LanguageSplitRepository(context: Context, languageSplits: String?) {

  fun availability(language: String): LanguageAvailability = LanguageAvailability.Installed

  fun install(language: String): Flow<LanguageInstallStatus> = flowOf(LanguageInstallStatus.Installed)

  fun confirm(sessionId: Int, launcher: ActivityResultLauncher<IntentSenderRequest>) = Unit

  fun installMissingLanguagesIfNecessary(language: String?) = Unit
}
