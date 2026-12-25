/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * Changed for Device Health: this app has no wallet and no mobilecoin payments, so the recovery
 * phrase question is answered without them.
 */

package org.thoughtcrime.securesms.preferences

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.pin.SvrRepository

/**
 * Reads what decides whether the PIN can be turned off, and turns it off once the backup key has been rotated.
 */
object AdvancedPinSettingsRepository {

  fun hasOptedOutOfPin(): Boolean = SignalStore.svr.hasOptedOut()

  fun isRegistrationLockEnabled(): Boolean = SignalStore.svr.isRegistrationLockEnabled

  /** There is no wallet here, so there is no recovery phrase to lose when the PIN goes. */
  fun needsPaymentsRecoveryPhrase(): Boolean = false

  fun areBackupsEnabled(): Boolean = SignalStore.backup.areBackupsEnabled

  /** Turns the PIN off after the backup key was rotated separately, so this doesn't rotate it again. */
  suspend fun optOutOfPinAfterKeyRotation() = withContext(Dispatchers.IO) {
    SvrRepository.optOutOfPin(rotateAep = false)
  }
}
