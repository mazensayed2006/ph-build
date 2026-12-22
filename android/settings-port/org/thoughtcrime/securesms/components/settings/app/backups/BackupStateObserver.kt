/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * Changed for Device Health: backups here are free and are not sold, so the
 * paid-tier, subscription and store-billing branches of this observer are gone.
 * What remains is the free-tier state the backup settings screens read.
 */

package org.thoughtcrime.securesms.components.settings.app.backups

import androidx.annotation.WorkerThread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.rx3.asFlow
import kotlinx.coroutines.withContext
import org.signal.core.util.concurrent.SignalDispatchers
import org.signal.core.util.logging.Log
import org.signal.core.util.throttleLatest
import org.signal.network.NetworkResult
import org.thoughtcrime.securesms.backup.v2.BackupRepository
import org.thoughtcrime.securesms.backup.v2.MessageBackupTier
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.util.InternetConnectionObserver
import kotlin.time.Duration.Companion.milliseconds

/**
 * Manages BackupState information gathering for the UI.
 *
 * This class utilizes a stream of requests which are throttled to one per 100ms, such that we don't flood
 * ourselves with network and database activity.
 *
 * @param scope A coroutine scope, generally expected to be a viewModelScope
 * @param useDatabaseFallbackOnNetworkError Whether we will display network errors or fall back to database information. Defaults to false.
 */
class BackupStateObserver(
  scope: CoroutineScope,
  private val useDatabaseFallbackOnNetworkError: Boolean = false
) {
  companion object {
    private val TAG = Log.tag(BackupStateObserver::class)

    private val staticScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val backupTierChangedNotifier = MutableSharedFlow<Unit>()

    /**
     * Called when the backup state likely changed.
     */
    fun notifyBackupStateChanged(scope: CoroutineScope = staticScope) {
      Log.d(TAG, "Notifier got a change")
      scope.launch {
        backupTierChangedNotifier.emit(Unit)
      }
    }

    /**
     * Builds a BackupState without touching the database or network. At most what this
     * can tell you is whether the tier is set or if backups are available at all.
     *
     * This method is meant to be lightweight and instantaneous, and is a good candidate for
     * setting initial ViewModel state values.
     */
    fun getNonIOBackupState(): BackupState {
      val tier = SignalStore.backup.backupTier

      return if (tier != null) {
        BackupState.LocalStore(tier)
      } else {
        BackupState.None
      }
    }
  }

  private val internalBackupState = MutableStateFlow(getNonIOBackupState())
  private val backupStateRefreshRequest = MutableSharedFlow<Unit>(replay = 1)

  val backupState: StateFlow<BackupState> = internalBackupState

  init {
    scope.launch(SignalDispatchers.IO) {
      performDatabaseBackupStateRefresh()

      requestBackupStateRefresh()
      backupStateRefreshRequest
        .throttleLatest(100.milliseconds)
        .collect {
          Log.d(TAG, "Dispatching refresh")
          performFullBackupStateRefresh()
        }
    }

    scope.launch(SignalDispatchers.Default) {
      backupTierChangedNotifier.collect {
        requestBackupStateRefresh()
      }
    }

    scope.launch(SignalDispatchers.Default) {
      InternetConnectionObserver.observe().asFlow()
        .collect {
          if (backupState.value is BackupState.Error) {
            requestBackupStateRefresh()
          }
        }
    }

    scope.launch(SignalDispatchers.Default) {
      SignalStore.backup.deletionStateFlow.collect {
        requestBackupStateRefresh()
      }
    }
  }

  /**
   * Requests a refresh behind a throttler.
   */
  private suspend fun requestBackupStateRefresh() {
    Log.d(TAG, "Requesting refresh.")
    backupStateRefreshRequest.emit(Unit)
  }

  /**
   * Produces state based off what we have locally in the store. Does not hit the network.
   */
  @WorkerThread
  private fun getDatabaseBackupState(): BackupState {
    Log.d(TAG, "[getDatabaseBackupState] Only the free tier is available here, so the store already knows everything.")
    return getNonIOBackupState()
  }

  private suspend fun performDatabaseBackupStateRefresh() {
    if (!SignalStore.account.isRegistered) {
      Log.d(TAG, "[performDatabaseBackupStateRefresh] Dropping refresh for unregistered user.")
      return
    }

    if (backupState.value !is BackupState.LocalStore) {
      Log.d(TAG, "[performDatabaseBackupStateRefresh] Dropping database refresh for non-local store state.")
      return
    }

    internalBackupState.emit(getDatabaseBackupState())
  }

  private suspend fun performFullBackupStateRefresh() {
    if (!SignalStore.account.isRegistered) {
      Log.d(TAG, "[performFullBackupStateRefresh] Dropping refresh for unregistered user.")
      return
    }

    Log.d(TAG, "[performFullBackupStateRefresh] Performing refresh.")
    withContext(SignalDispatchers.IO) {
      internalBackupState.emit(getNetworkBackupState())
    }
  }

  /**
   * Utilizes everything we can to resolve the most accurate backup state available, including database and network.
   */
  private suspend fun getNetworkBackupState(): BackupState {
    return when (SignalStore.backup.latestBackupTier) {
      MessageBackupTier.FREE -> getFreeBackupState()

      null -> {
        Log.d(TAG, "[getNetworkBackupState] Updating UI state with NONE null tier.")
        BackupState.None
      }

      MessageBackupTier.PAID -> {
        // There is no paid tier in this app. Anything still claiming one is treated as free.
        Log.w(TAG, "[getNetworkBackupState] A paid tier was reported, but this app has no paid tier. Reading it as free.")
        getFreeBackupState()
      }
    }
  }

  /**
   * Helper function to fall back to database state if [useDatabaseFallbackOnNetworkError] is set to true.
   */
  private fun getStateOnError(): BackupState {
    return if (useDatabaseFallbackOnNetworkError) {
      Log.d(TAG, "[getStateOnError] Getting fallback state from database.")
      getDatabaseBackupState()
    } else {
      Log.d(TAG, "[getStateOnError] Displaying error without database.")
      BackupState.Error(getDatabaseBackupState())
    }
  }

  private suspend fun getFreeBackupState(): BackupState {
    Log.d(TAG, "[getFreeBackupState] Attempting to retrieve details for active FREE backup.")

    val type = withContext(Dispatchers.IO) {
      BackupRepository.getFreeType()
    }

    if (type !is NetworkResult.Success) {
      Log.w(TAG, "[getFreeBackupState] Failed to load FREE type.", type.getCause())
      return getStateOnError()
    }

    val backupState = if (SignalStore.backup.areBackupsEnabled) {
      Log.d(TAG, "[getFreeBackupState] Found an active free backup.")
      BackupState.ActiveFree(type.result)
    } else {
      Log.d(TAG, "[getFreeBackupState] Found an inactive free backup.")
      BackupState.Inactive(type.result)
    }

    Log.d(TAG, "[getFreeBackupState] Updating UI state with $backupState FREE tier.")
    return backupState
  }
}
