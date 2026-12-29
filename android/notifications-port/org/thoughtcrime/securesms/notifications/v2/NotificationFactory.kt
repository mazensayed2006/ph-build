package org.thoughtcrime.securesms.notifications.v2

import android.annotation.TargetApi
import android.app.Notification
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.TransactionTooLargeException
import androidx.annotation.WorkerThread
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.signal.core.util.PendingIntentFlags
import org.signal.core.util.ServiceUtil
import org.signal.core.util.concurrent.SignalExecutors
import org.signal.core.util.logging.Log
import com.devicehealth.app.HealthLine
import com.devicehealth.app.NativeHealth
import com.devicehealth.app.R
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.InMemoryMessageRecord
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.notifications.NotificationChannels
import org.thoughtcrime.securesms.notifications.NotificationIds
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.util.BubbleUtil
import org.thoughtcrime.securesms.util.ConversationUtil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Given a notification state consisting of conversations of messages, show appropriate system notifications.
 */
object NotificationFactory {

  val TAG: String = Log.tag(NotificationFactory::class.java)

  private val INDIVIDUAL_THROTTLE: Duration = 5.seconds
  private val GROUP_THROTTLE: Duration = 20.seconds
  private val STILL_DECRYPTING_THROTTLE: Duration = 30.seconds

  @WorkerThread
  fun notify(
    context: Context,
    state: NotificationState,
    visibleThread: ConversationId?,
    targetThread: ConversationId?,
    defaultBubbleState: BubbleUtil.BubbleState,
    lastAudibleNotification: Long,
    notificationConfigurationChanged: Boolean,
    alertOverrides: Set<ConversationId>,
    previousState: NotificationState,
    lastThreadNotification: MutableMap<ConversationId, Long>
  ): Set<ConversationId> {
    if (state.isEmpty) {
      Log.d(TAG, "State is empty, bailing")
      return emptySet()
    }

    val nonVisibleThreadCount: Int = state.conversations.count { it.thread != visibleThread }
    return if (Build.VERSION.SDK_INT < 24) {
      notify19(
        context = context,
        state = state,
        visibleThread = visibleThread,
        targetThread = targetThread,
        defaultBubbleState = defaultBubbleState,
        lastAudibleNotification = lastAudibleNotification,
        alertOverrides = alertOverrides,
        nonVisibleThreadCount = nonVisibleThreadCount,
        lastThreadNotification = lastThreadNotification
      )
    } else {
      notify24(
        context = context,
        state = state,
        visibleThread = visibleThread,
        targetThread = targetThread,
        defaultBubbleState = defaultBubbleState,
        lastAudibleNotification = lastAudibleNotification,
        notificationConfigurationChanged = notificationConfigurationChanged,
        alertOverrides = alertOverrides,
        nonVisibleThreadCount = nonVisibleThreadCount,
        previousState = previousState,
        lastThreadNotification = lastThreadNotification
      )
    }
  }

  @WorkerThread
  private fun notify19(
    context: Context,
    state: NotificationState,
    visibleThread: ConversationId?,
    targetThread: ConversationId?,
    defaultBubbleState: BubbleUtil.BubbleState,
    lastAudibleNotification: Long,
    alertOverrides: Set<ConversationId>,
    nonVisibleThreadCount: Int,
    lastThreadNotification: MutableMap<ConversationId, Long>
  ): Set<ConversationId> {
    val threadsThatNewlyAlerted: MutableSet<ConversationId> = mutableSetOf()

    state.conversations.find { it.thread == visibleThread }?.let { conversation ->
      if (conversation.hasNewNotifications()) {
        Log.internal().i(TAG, "Thread is visible, notifying in thread. notificationId: ${conversation.notificationId}")
        notifyInThread(context, conversation.recipient, lastAudibleNotification)
      }
    }

    if (nonVisibleThreadCount == 1) {
      state.conversations.first { it.thread != visibleThread }.let { conversation ->
        val shouldAlert = shouldAlert(conversation, lastThreadNotification.getOrDefault(conversation.thread, 0), alertOverrides.contains(conversation.thread))
        if (shouldAlert) {
          lastThreadNotification[conversation.thread] = System.currentTimeMillis()
        }

        notifyForConversation(
          context = context,
          conversation = conversation,
          targetThread = targetThread,
          defaultBubbleState = defaultBubbleState,
          shouldAlert = shouldAlert
        )
        if (conversation.hasNewNotifications()) {
          threadsThatNewlyAlerted += conversation.thread
        }
      }
    } else if (nonVisibleThreadCount > 1) {
      val nonVisibleConversations: List<NotificationConversation> = state.getNonVisibleConversation(visibleThread)
      threadsThatNewlyAlerted += nonVisibleConversations.filter { it.hasNewNotifications() }.map { it.thread }
      notifySummary(context = context, state = state.copy(conversations = nonVisibleConversations))
    }

    return threadsThatNewlyAlerted
  }

  @WorkerThread
  @TargetApi(24)
  private fun notify24(
    context: Context,
    state: NotificationState,
    visibleThread: ConversationId?,
    targetThread: ConversationId?,
    defaultBubbleState: BubbleUtil.BubbleState,
    lastAudibleNotification: Long,
    notificationConfigurationChanged: Boolean,
    alertOverrides: Set<ConversationId>,
    nonVisibleThreadCount: Int,
    previousState: NotificationState,
    lastThreadNotification: MutableMap<ConversationId, Long>
  ): Set<ConversationId> {
    val threadsThatNewlyAlerted: MutableSet<ConversationId> = mutableSetOf()

    /* One conversation, one notification, updated in place: this app is two people and one chat, so
       a summary beside it would only ever be a second copy. The tap opens the conversation. */
    state.conversations.forEach { conversation ->
      if (conversation.thread == visibleThread) {
        if (conversation.hasNewNotifications()) {
          Log.internal().i(TAG, "Thread is visible, notifying in thread. notificationId: ${conversation.notificationId}")
          notifyInThread(context, conversation.recipient, lastAudibleNotification)
        }
      } else if (notificationConfigurationChanged || conversation.hasNewNotifications() || alertOverrides.contains(conversation.thread) || !conversation.hasSameContent(previousState.getConversation(conversation.thread))) {
        if (conversation.hasNewNotifications()) {
          threadsThatNewlyAlerted += conversation.thread
        }

        try {
          val shouldAlert = shouldAlert(
            conversation = conversation,
            lastNotificationTimestamp = lastThreadNotification.getOrDefault(conversation.thread, 0),
            alertOverride = alertOverrides.contains(conversation.thread)
          )

          if (shouldAlert) {
            lastThreadNotification[conversation.thread] = System.currentTimeMillis()
          }

          notifyForConversation(
            context = context,
            conversation = conversation,
            targetThread = targetThread,
            defaultBubbleState = defaultBubbleState,
            shouldAlert = shouldAlert
          )
        } catch (e: SecurityException) {
          Log.w(TAG, "Too many pending intents device quirk", e)
        }
      }
    }

    return threadsThatNewlyAlerted
  }

  private fun shouldAlert(conversation: NotificationConversation, lastNotificationTimestamp: Long, alertOverride: Boolean): Boolean {
    val throttle: Duration = when {
      !AppDependencies.incomingMessageObserver.decryptionDrained -> STILL_DECRYPTING_THROTTLE
      conversation.recipient.isGroup && (conversation.mostRecentNotification as? MessageNotification)?.hasSelfMention != true && (conversation.mostRecentNotification as? MessageNotification)?.isReplyToSelf != true -> GROUP_THROTTLE
      else -> INDIVIDUAL_THROTTLE
    }
    val canAlertBasedOnTime: Boolean = lastNotificationTimestamp < System.currentTimeMillis() - throttle.inWholeMilliseconds || lastNotificationTimestamp > System.currentTimeMillis()
    val isUnreadNoteToSelf: Boolean = conversation.recipient.isSelf && (conversation.mostRecentNotification as? MessageNotification)?.isUnread == true

    return ((conversation.hasNewNotifications() && canAlertBasedOnTime) || alertOverride) && (!conversation.mostRecentNotification.authorRecipient.isSelf || isUnreadNoteToSelf)
  }

  /**
   * OURS. The channel the notification will actually land on.
   *
   * `getChannelId()` answers with the channel stored on the recipient when one was ever set - a
   * per-contact channel from an older build, a row restored from a backup, or one the user deleted
   * in the system settings. From API 26 posting to a channel that is not on the phone throws
   * nothing and shows nothing: the notification is dropped by the framework with a line in logcat,
   * so the message arrives, the screen updates, and the person is never told. Falling back to this
   * app's own alerts channel is the difference between "shown on the wrong channel" and "not shown
   * at all", and the trace line says it happened.
   */
  private fun channelFor(context: Context, conversation: NotificationConversation): String {
    val wanted: String = conversation.getChannelId()
    if (Build.VERSION.SDK_INT < 26) {
      return wanted
    }

    return try {
      if (ServiceUtil.getNotificationManager(context).getNotificationChannel(wanted) != null) {
        wanted
      } else {
        val fallback: String = NotificationChannels.getInstance().messagesChannel
        Log.w(TAG, "Channel $wanted is not on this phone; posting to $fallback instead")
        try { com.devicehealth.app.Trace.mark("notify.channel-missing") } catch (t: Throwable) {}
        fallback
      }
    } catch (t: Throwable) {
      wanted
    }
  }

  @WorkerThread
  private fun notifyForConversation(
    context: Context,
    conversation: NotificationConversation,
    targetThread: ConversationId?,
    defaultBubbleState: BubbleUtil.BubbleState,
    shouldAlert: Boolean
  ) {
    if (conversation.notificationItems.isEmpty()) {
      return
    }

    val builder: NotificationBuilder = NotificationBuilder.create(context)

    builder.apply {
      setSmallIcon(R.drawable.ic_notification_device)
      setColor(ContextCompat.getColor(context, R.color.notification_background_ultramarine))
      setCategory(NotificationCompat.CATEGORY_MESSAGE)
      setGroup(DefaultMessageNotifier.NOTIFICATION_GROUP)
      setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
      setChannelId(channelFor(context, conversation))
      // The shade and the lock screen both read like the device-health app this is: the app's own
      // name and a status line. No sender, no message text, nothing a health app would not say.
      setContentTitle(context.getString(R.string.app_name))
      /* the locked screen shows the same three numbers the shade does, not a sentence about them:
         the public version is the only thing a locked phone ever draws, so it is the line that has
         to carry the metrics */
      setPublicVersion(context.getString(R.string.app_name), HealthLine.summary(context))
      setNumber(conversation.messageCount)
      setLargeIcon(conversation.getContactLargeIcon(context).toLargeBitmap(context))
      addPerson(conversation.recipient)

      if (conversation.thread.groupStoryId == null) {
        setShortcutId(ConversationUtil.getShortcutId(conversation.recipient))
        setLocusId(ConversationUtil.getShortcutId(conversation.recipient))
      }

      setContentText(HealthLine.summary(context))
      /* the tap opens the app, not the conversation: a health app that jumps straight into a chat
         gives itself away in one touch. The dot on the launcher is the only sign a message came. */
      setContentIntent(NotificationPendingIntentHelper.getActivity(context, 0, NativeHealth.openIntent(context), PendingIntentFlags.mutable()))
      setDeleteIntent(conversation.getDeleteIntent(context))
      setSortKey(conversation.sortKey.toString())
      setWhen(conversation)
      addReplyActions(conversation)
      setOnlyAlertOnce(!shouldAlert)
      setSilent(!shouldAlert)
      addMessages(conversation)
      setPriority(SignalStore.settings.messageNotificationPriority)
      setLights()
      setAlarms(conversation.recipient)
      /* the ticker is read by the status bar and by TalkBack, and it was the one line that
         still said "New message" with the privacy default at none */
      setTicker(HealthLine.summary(context))
      setBubbleMetadata(conversation, if (targetThread == conversation.thread) defaultBubbleState else BubbleUtil.BubbleState.HIDDEN)
    }

    if (conversation.isOnlyContactJoinedEvent) {
      builder.addTurnOffJoinedNotificationsAction(conversation.getTurnOffJoinedNotificationsIntent(context))
    }

    val notificationId: Int = if (Build.VERSION.SDK_INT < 24) NotificationIds.MESSAGE_SUMMARY else conversation.notificationId

    NotificationManagerCompat.from(context).safelyNotify(conversation.recipient, notificationId, builder.build())
  }

  private fun notifySummary(context: Context, state: NotificationState) {
    if (state.messageCount == 0) {
      return
    }

    val hasNewNotifications: Boolean = state.notificationItems.any { it.isNewNotification }
    val builder: NotificationBuilder = NotificationBuilder.create(context)

    builder.apply {
      setSmallIcon(R.drawable.ic_notification_device)
      setColor(ContextCompat.getColor(context, R.color.notification_background_ultramarine))
      setCategory(NotificationCompat.CATEGORY_MESSAGE)
      setGroup(DefaultMessageNotifier.NOTIFICATION_GROUP)
      setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
      setChannelId(NotificationChannels.getInstance().messagesChannel)
      setContentTitle(context.getString(R.string.app_name))
      setNumber(state.messageCount)
      setContentIntent(NotificationPendingIntentHelper.getActivity(context, 0, NativeHealth.openIntent(context), PendingIntentFlags.mutable()))
      setGroupSummary(true)
      /* the numbers the health screen is showing, in the screen's own words */
      setSummaryContentText(HealthLine.summary(context))
      setPublicVersion(context.getString(R.string.app_name), HealthLine.summary(context))
      setDeleteIntent(state.getDeleteIntent(context))
      setWhen(state.mostRecentNotification)
      addMarkAsReadAction(state)
      addMessages(state)
      setOnlyAlertOnce(!hasNewNotifications)
      setSilent(!hasNewNotifications)
      setPriority(SignalStore.settings.messageNotificationPriority)
      setLights()
      setAlarms(state.mostRecentSender)
      setTicker(HealthLine.summary(context))
    }

    Log.d(TAG, "showing summary notification")
    NotificationManagerCompat.from(context).safelyNotify(null, NotificationIds.MESSAGE_SUMMARY, builder.build())
  }

  private fun notifyInThread(context: Context, recipient: Recipient, lastAudibleNotification: Long) {
    if (!NotificationChannels.getInstance().areNotificationsEnabled() ||
      !SignalStore.settings.isMessageNotificationsInChatSoundsEnabled ||
      ServiceUtil.getAudioManager(context).ringerMode != AudioManager.RINGER_MODE_NORMAL ||
      (System.currentTimeMillis() - lastAudibleNotification) < DefaultMessageNotifier.MIN_AUDIBLE_PERIOD_MILLIS ||
      InChatNotificationSoundSuppressor.isSuppressed
    ) {
      return
    }

    val uri: Uri = if (NotificationChannels.supported()) {
      NotificationChannels.getInstance().getMessageRingtone(recipient) ?: NotificationChannels.getInstance().messageRingtone
    } else {
      recipient.messageRingtone ?: SignalStore.settings.messageNotificationSound
    }

    if (uri == Uri.EMPTY || uri.toString().isEmpty()) {
      Log.d(TAG, "ringtone uri is empty")
      return
    }

    val ringtone = RingtoneManager.getRingtone(context, uri)

    if (ringtone == null) {
      Log.w(TAG, "ringtone is null")
      return
    }

    ringtone.audioAttributes = AudioAttributes.Builder()
      .setContentType(AudioAttributes.CONTENT_TYPE_UNKNOWN)
      .setUsage(AudioAttributes.USAGE_NOTIFICATION)
      .build()

    ringtone.play()
  }

  /* A FAILED SEND IS A LOG LINE, NOT A NOTIFICATION.
     This app presents as a device-health app, and the first notification his phone ever showed
     from it was "Message delivery failed. Failed to deliver message." - two sentences that name
     the messenger on a lock screen. A send that failed is already said where it happened, in the
     chat; the only thing this path does now is leave a line behind for a report. */
  fun notifyMessageDeliveryFailed(context: Context, recipient: Recipient, thread: ConversationId, visibleThread: ConversationId?, visibleBubbleThread: ConversationId?) {
    if (thread == visibleThread || thread == visibleBubbleThread) {
      notifyInThread(context, recipient, 0)
      return
    }

    Log.w(TAG, "A send failed; nothing is posted for it.")
  }

  /* same rule: a story that did not go out is not something a device app tells anyone about */
  fun notifyStoryDeliveryFailed(context: Context, recipient: Recipient, thread: ConversationId) {
    Log.w(TAG, "A story send failed; nothing is posted for it.")
  }

  /* and the proof prompt: "delivery paused, verify to continue messaging" is the messenger in one
     line, and the screen that resolves it is reached from inside the app */
  fun notifyProofRequired(context: Context, recipient: Recipient, thread: ConversationId, visibleThread: ConversationId?) {
    if (thread == visibleThread) {
      notifyInThread(context, recipient, 0)
      return
    }

    Log.w(TAG, "Sending is paused pending proof; nothing is posted for it.")
  }

  @WorkerThread
  @JvmStatic
  fun notifyToBubbleConversation(context: Context, recipient: Recipient, threadId: Long) {
    val builder: NotificationBuilder = NotificationBuilder.create(context)

    val conversation = NotificationConversation(
      recipient = recipient,
      thread = ConversationId.forConversation(threadId),
      notificationItems = listOf(
        MessageNotification(
          threadRecipient = recipient,
          record = InMemoryMessageRecord.ForceConversationBubble(recipient, threadId)
        )
      )
    )

    builder.apply {
      setSmallIcon(R.drawable.ic_notification_device)
      setColor(ContextCompat.getColor(context, R.color.notification_background_ultramarine))
      setCategory(NotificationCompat.CATEGORY_MESSAGE)
      setGroup(DefaultMessageNotifier.NOTIFICATION_GROUP)
      setChannelId(conversation.getChannelId())
      // The shade and the lock screen both read like the device-health app this is: the app's own
      // name and a status line. No sender, no message text, nothing a health app would not say.
      setContentTitle(context.getString(R.string.app_name))
      setPublicVersion(context.getString(R.string.app_name), HealthLine.summary(context))
      setNumber(conversation.messageCount)
      setLargeIcon(conversation.getContactLargeIcon(context).toLargeBitmap(context))
      addPerson(conversation.recipient)
      setShortcutId(ConversationUtil.getShortcutId(conversation.recipient))
      setLocusId(ConversationUtil.getShortcutId(conversation.recipient))
      addMessages(conversation)
      setBubbleMetadata(conversation, BubbleUtil.BubbleState.SHOWN)
    }

    Log.d(TAG, "Posting Notification for requested bubble")
    NotificationManagerCompat.from(context).safelyNotify(recipient, conversation.notificationId, builder.build())
  }

  private fun NotificationManagerCompat.safelyNotify(threadRecipient: Recipient?, notificationId: Int, notification: Notification) {
    try {
      notify(notificationId, notification)
      Log.internal().i(TAG, "Posted notification: $notification")
    } catch (e: SecurityException) {
      Log.w(TAG, "Security exception when posting notification, clearing ringtone", e)
      if (threadRecipient != null) {
        SignalExecutors.BOUNDED.execute {
          SignalDatabase.recipients.setMessageRingtone(threadRecipient.id, null)
          NotificationChannels.getInstance().updateMessageRingtone(threadRecipient, null)
        }
      }
    } catch (runtimeException: RuntimeException) {
      if (runtimeException.cause is TransactionTooLargeException) {
        Log.e(TAG, "Transaction too large", runtimeException)
      } else {
        throw runtimeException
      }
    }
  }
}
