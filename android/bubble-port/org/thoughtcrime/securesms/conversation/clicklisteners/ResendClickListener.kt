/*
 * Copyright 2024 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.conversation.clicklisteners

import android.view.View
import org.signal.core.util.concurrent.SignalExecutors
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.model.MessageRecord
import org.thoughtcrime.securesms.mms.Slide
import org.thoughtcrime.securesms.mms.SlidesClickedListener
import org.thoughtcrime.securesms.sms.MessageSender

class ResendClickListener(private val messageRecord: MessageRecord) : SlidesClickedListener {
  override fun onClick(v: View?, slides: MutableList<Slide>?) {
    if (v == null) {
      Log.w(TAG, "Could not resend message, view was null!")
      return
    }

    SignalExecutors.BOUNDED.execute {
      /* OURS: a poll or a contact card is resent through the Worker, not through their job queue -
         their path re-reads the row and queues a job for a server this app does not have. */
      if (!com.devicehealth.app.chat.ComposerSend.resend(v.context, messageRecord)) {
        MessageSender.resend(v.context, messageRecord)
      }
    }
  }

  companion object {
    private val TAG = Log.tag(ResendClickListener::class.java)
  }
}
