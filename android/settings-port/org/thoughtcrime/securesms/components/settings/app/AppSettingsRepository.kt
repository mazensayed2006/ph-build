/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app

import androidx.lifecycle.asFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.rx3.asFlow
import kotlinx.coroutines.withContext
import org.signal.appsettings.home.AppSettingsState
import org.signal.appsettings.home.BackupFailureState
import org.signal.core.util.Util
import org.signal.core.util.concurrent.SignalDispatchers
import org.signal.remoteconfig.RemoteConfig
import org.thoughtcrime.securesms.backup.v2.BackupRepository
import org.thoughtcrime.securesms.components.settings.app.subscription.InAppDonations
import org.thoughtcrime.securesms.components.settings.app.subscription.InAppPaymentsRepository
import org.thoughtcrime.securesms.database.model.InAppPaymentSubscriberRecord
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.util.Environment
import org.thoughtcrime.securesms.util.SignalE164Util

/**
 * All of the storage, network and platform access behind [AppSettingsViewModel].
 */
object AppSettingsRepository {

  fun observeSelf(): Flow<Recipient> {
    return Recipient.self().live().observable().asFlow()
  }

  fun observeProfile(): Flow<AppSettingsState.Profile> {
    return observeSelf().map { self ->
      AppSettingsState.Profile(
        name = self.profileName.toString(),
        formattedPhoneNumber = self.e164.map { SignalE164Util.prettyPrint(it) }.orElse(""),
        username = self.username.orElse(""),
        about = self.combinedAboutAndEmoji
      )
    }
  }

  fun observeUnreadPaymentsCount(): Flow<Int> {
    // The payments screens were removed on purpose, so there is nothing unread to count.
    return flowOf(0)
  }

  fun isPrimaryDevice(): Boolean = SignalStore.account.isPrimaryDevice

  fun isUserUnregistered(): Boolean = SignalStore.account.isUnauthorizedReceived || !SignalStore.account.isRegistered

  fun isClientDeprecated(): Boolean = SignalStore.misc.isClientDeprecated

  fun isOnDeviceBackupsEnabled(): Boolean = SignalStore.backup.newLocalBackupsEnabled

  fun hasExpiredGiftBadge(): Boolean = SignalStore.inAppPayments.getExpiredGiftBadge() != null

  fun showInternalPreferences(): Boolean = RemoteConfig.internalUser

  /** Payments are cut from this app, so there is no payments menu to show. */
  fun showPayments(): Boolean = false

  fun showAppUpdates(): Boolean = Environment.IS_NIGHTLY

  /** A quick guess at whether the user can manage donations in the app, before [canManageDonations] has an answer. */
  fun likelyCanManageDonations(): Boolean = SignalStore.inAppPayments.isLikelyASustainer() || InAppDonations.hasAtLeastOnePaymentMethodAvailable()

  /**
   * This app takes no donations and sells no subscription, so there is never anything to manage.
   * Kept as a function because the settings screens ask the question.
   */
  suspend fun canManageDonations(): Boolean? = false

  fun getBackupFailureState(): BackupFailureState {
    return when {
      !SignalStore.account.isRegistered || !SignalStore.backup.areBackupsEnabled -> BackupFailureState.NONE
      SignalStore.backup.isNotEnoughRemoteStorageSpace -> BackupFailureState.OUT_OF_STORAGE_SPACE
      SignalStore.backup.hasBackupCreationError -> BackupFailureState.COULD_NOT_COMPLETE_BACKUP
      SignalStore.backup.subscriptionStateMismatchDetected -> BackupFailureState.SUBSCRIPTION_STATE_MISMATCH
      SignalStore.backup.hasBackupAlreadyRedeemedError -> BackupFailureState.ALREADY_REDEEMED
      else -> BackupFailureState.NONE
    }
  }

  fun markBackupFailedIndicatorClicked() {
    BackupRepository.markBackupFailedIndicatorClicked()
  }

  fun markBackupAlreadyRedeemedIndicatorClicked() {
    BackupRepository.markBackupAlreadyRedeemedIndicatorClicked()
  }

  /** Copies the subscriber id for [type] to the clipboard. Returns false if the user has no such subscriber. */
  suspend fun copySubscriberIdToClipboard(type: InAppPaymentSubscriberRecord.Type): Boolean {
    val subscriber = withContext(SignalDispatchers.Default) {
      InAppPaymentsRepository.getSubscriber(type)
    } ?: return false

    Util.copyToClipboard(AppDependencies.application, subscriber.subscriberId.serialize())
    return true
  }
}
