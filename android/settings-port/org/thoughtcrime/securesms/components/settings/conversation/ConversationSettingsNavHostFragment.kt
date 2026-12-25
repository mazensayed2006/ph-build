/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.conversation

import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.fragment.app.FragmentTransaction
import androidx.navigation.fragment.NavHostFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.logging.Log
import com.devicehealth.app.R
import org.thoughtcrime.securesms.components.NavGraphHostActivity
import org.thoughtcrime.securesms.compose.FragmentBackPressedInfo
import org.thoughtcrime.securesms.compose.FragmentBackPressedInfoProvider
import org.thoughtcrime.securesms.compose.fragmentBackPressedInfo
import org.thoughtcrime.securesms.recipients.Recipient

class ConversationSettingsNavHostFragment : NavHostFragment(), FragmentBackPressedInfoProvider {

  companion object {
    /**
     * The fade/scale transition conversation settings animates in and out with, matching what the compose entry point
     * gets from `TransitionSpecs.FadeScale`.
     */
    fun FragmentTransaction.setConversationSettingsAnimations(): FragmentTransaction {
      return setCustomAnimations(R.anim.fade_scale_in, R.anim.fade_out, R.anim.fade_in, R.anim.fade_scale_out)
    }

    suspend fun createArgs(recipientId: RecipientId): Bundle {
      val recipient = withContext(Dispatchers.Default) { Recipient.resolved(recipientId) }
      val kind = ConversationSettingsKind.from(recipient)

      val args = if (recipient.isGroup) {
        ConversationSettingsArgs.bundle(null, recipient.requireGroupId(), null, kind)
      } else {
        ConversationSettingsArgs.bundle(recipientId, null, null, kind)
      }

      return bundleOf(NavGraphHostActivity.ARG_START_BUNDLE to args)
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    val args = requireArguments().getBundle(NavGraphHostActivity.ARG_START_BUNDLE)
    super.onCreate(savedInstanceState)

    /* OURS: their graph IS in the tree (`navigation/conversation_settings.xml`, every destination
       class present), it was simply never given to the controller - so the screen opened empty and
       both the header and the menu row looked dead. The same shape the PIN screen uses: set the
       graph, hand it the start arguments. */
    try {
      navController.setGraph(R.navigation.conversation_settings, args)
    } catch (t: Throwable) {
      Log.w("ConversationSettings", "the settings graph did not load", t)
    }
  }

  override fun getFragmentBackPressedInfo(): Flow<FragmentBackPressedInfo> = navController.fragmentBackPressedInfo()
}
