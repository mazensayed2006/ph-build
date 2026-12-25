package org.thoughtcrime.securesms.components.settings.conversation

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.app.ActivityCompat
import com.google.android.material.transition.platform.MaterialContainerTransformSharedElementCallback
import com.devicehealth.app.R
import org.thoughtcrime.securesms.components.NavGraphHostActivity
import org.thoughtcrime.securesms.groups.GroupId
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.util.DynamicConversationSettingsTheme
import org.thoughtcrime.securesms.util.DynamicTheme

open class ConversationSettingsActivity : NavGraphHostActivity(), ConversationSettingsFragment.TransitionCallback {

  override val dynamicTheme: DynamicTheme = DynamicConversationSettingsTheme()

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    ActivityCompat.postponeEnterTransition(this)
    setExitSharedElementCallback(MaterialContainerTransformSharedElementCallback())
    super.onCreate(savedInstanceState, ready)
  }

  override fun onReadyForEnterTransition() {
    ActivityCompat.startPostponedEnterTransition(this)
  }

  override fun finish() {
    super.finish()
    overridePendingTransition(0, R.anim.slide_fade_to_bottom)
  }

  companion object {
    @JvmStatic
    fun forGroup(context: Context, groupId: GroupId): Intent {
      val startBundle = ConversationSettingsArgs.bundle(null, groupId, null, ConversationSettingsKind.GROUP)

      return getIntent(context)
        .putExtra(ARG_START_BUNDLE, startBundle)
    }

    @JvmStatic
    fun forRecipient(context: Context, recipient: Recipient): Intent {
      val startBundle = ConversationSettingsArgs.bundle(recipient.id, null, null, ConversationSettingsKind.from(recipient))

      return getIntent(context)
        .putExtra(ARG_START_BUNDLE, startBundle)
    }

    @JvmStatic
    fun forCall(context: Context, callPeer: Recipient, callMessageIds: LongArray): Intent {
      val kind = ConversationSettingsKind.from(callPeer)

      val startBundle = if (callPeer.isGroup) {
        ConversationSettingsArgs.bundle(null, callPeer.requireGroupId(), callMessageIds, kind)
      } else {
        ConversationSettingsArgs.bundle(callPeer.id, null, callMessageIds, kind)
      }

      return getIntent(context)
        .setClass(context, CallInfoActivity::class.java)
        .putExtra(ARG_START_BUNDLE, startBundle)
    }

    private fun getIntent(context: Context): Intent {
      return Intent(context, ConversationSettingsActivity::class.java)
        // Their graph is not ported; the screens this app reaches are opened as intents.
        .putExtra(ARG_NAV_GRAPH, 0)
    }
  }
}
