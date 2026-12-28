package org.thoughtcrime.securesms.notifications.v2

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationManagerCompat
import android.content.Intent
import android.os.Build
import android.service.notification.StatusBarNotification
import androidx.annotation.WorkerThread
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.content.ContextCompat
import org.signal.core.util.PendingIntentFlags
import org.signal.core.util.ServiceUtil
import org.signal.core.util.logging.Log
import com.devicehealth.app.R
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.notifications.MessageNotifier
import org.thoughtcrime.securesms.notifications.MessageNotifier.ReminderReceiver
import org.thoughtcrime.securesms.notifications.NotificationCancellationHelper
import org.thoughtcrime.securesms.notifications.NotificationChannels
import org.thoughtcrime.securesms.notifications.NotificationIds
import org.thoughtcrime.securesms.notifications.profiles.NotificationProfile
import org.thoughtcrime.securesms.notifications.profiles.NotificationProfiles
import org.thoughtcrime.securesms.preferences.widgets.NotificationPrivacyPreference
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.service.KeyCachingService
import org.thoughtcrime.securesms.util.BubbleUtil.BubbleState
import org.whispersystems.signalservice.internal.util.Util
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.collections.MutableMap.MutableEntry
import kotlin.math.max

/**
 * MessageNotifier implementation using the new system for creating and showing notifications.
 */
class DefaultMessageNotifier(context: Application) : MessageNotifier {
  private val visibleThread: AtomicReference<ConversationId?> = AtomicReference(null)

  @Volatile private var visibleBubbleThread: ConversationId? = null

  private val activeBubbleThreads: MutableSet<ConversationId> = ConcurrentHashMap.newKeySet()

  @Volatile private var lastAudibleNotification: Long = -1

  @Volatile private var lastScheduledReminder: Long = 0

  @Volatile private var previousLockedStatus: Boolean = KeyCachingService.isLocked(context)

  @Volatile private var previousPrivacyPreference: NotificationPrivacyPreference = SignalStore.settings.messageNotificationsPrivacy

  @Volatile private var previousState: NotificationState = NotificationState.EMPTY

  private val threadReminders: MutableMap<ConversationId, Reminder> = ConcurrentHashMap()
  private val stickyThreads: MutableMap<ConversationId, StickyThread> = ConcurrentHashMap()
  private val lastThreadNotification: MutableMap<ConversationId, Long> = ConcurrentHashMap()

  private val executor = CancelableExecutor()

  override fun setVisibleThread(conversationId: ConversationId?) {
    visibleThread.set(conversationId)
    if (conversationId != null) {
      stickyThreads.remove(conversationId)
      lastThreadNotification.remove(conversationId)
    }
  }

  override fun getVisibleThread(): Optional<ConversationId> {
    return Optional.ofNullable(visibleThread.get())
  }

  override fun clearVisibleThread() {
    setVisibleThread(null)
  }

  override fun clearVisibleThread(conversationId: ConversationId) {
    visibleThread.updateAndGet { if (it == conversationId) null else it }
  }

  override fun setVisibleBubbleThread(conversationId: ConversationId?) {
    visibleBubbleThread = conversationId
  }

  override fun clearVisibleBubbleThread() {
    setVisibleBubbleThread(null)
  }

  override fun addActiveBubbleThread(conversationId: ConversationId) {
    activeBubbleThreads += conversationId
  }

  override fun removeActiveBubbleThread(conversationId: ConversationId) {
    activeBubbleThreads -= conversationId
  }

  override fun getActiveBubbleThreads(): Set<ConversationId> {
    return activeBubbleThreads.toSet()
  }

  override fun notifyMessageDeliveryFailed(context: Context, recipient: Recipient, conversationId: ConversationId) {
    NotificationFactory.notifyMessageDeliveryFailed(context, recipient, conversationId, visibleThread.get(), visibleBubbleThread)
  }

  override fun notifyStoryDeliveryFailed(context: Context, recipient: Recipient, conversationId: ConversationId) {
    NotificationFactory.notifyStoryDeliveryFailed(context, recipient, conversationId)
  }

  override fun notifyProofRequired(context: Context, recipient: Recipient, conversationId: ConversationId) {
    NotificationFactory.notifyProofRequired(context, recipient, conversationId, visibleThread.get())
  }

  override fun cancelDelayedNotifications() {
    executor.cancel()
  }

  @WorkerThread
  override fun updateNotification(context: Context) {
    updateNotification(context, null, BubbleState.HIDDEN, deferNewIncomingNotifications = isLinkedDeviceRecentlyActive())
  }

  @WorkerThread
  override fun updateNotification(context: Context, conversationId: ConversationId) {
    if (isLinkedDeviceRecentlyActive()) {
      Log.i(TAG, "Scheduling delayed notification...")
      executor.enqueue(context, conversationId)
    } else {
      updateNotification(context, conversationId, BubbleState.HIDDEN)
    }
  }

  @WorkerThread
  override fun forceBubbleNotification(context: Context, conversationId: ConversationId) {
    updateNotification(context, conversationId, BubbleState.SHOWN)
  }

  @WorkerThread
  private fun updateNotification(
    context: Context,
    conversationId: ConversationId?,
    defaultBubbleState: BubbleState,
    deferNewIncomingNotifications: Boolean = false
  ) {
    NotificationChannels.getInstance().ensureCustomChannelConsistency()

    if (!Recipient.isSelfSet) {
      Log.w(TAG, "Attempting to update notifications without local self, aborting")
      trace("notify.no-self")
      return
    }

    /* OURS. Notifications the person will never see, said out loud in the trace ring.
       Every branch below is a place where a message can arrive and the phone stays silent: the app's
       notifications switched off, the runtime permission refused, the mute switch on the peer's
       profile. Each one used to leave a logcat line that no report on this phone ever shows, so the
       only symptom was "no notification" with nothing to read. The ring is what a diag dump carries,
       so each branch marks itself and the reason travels with it. Nothing here changes behaviour. */
    if (!canShowNotifications(context)) {
      Log.w(TAG, "Notifications cannot be shown for this app; the message is stored, nothing is drawn")
      trace("notify.off")
    }

    /* HIS MUTE, from the peer's profile screen. The switch used to silence the page's own message
       notification; that notification is gone, and this is the one the app posts now. Nothing is
       marked as notified here, so unmuting shows what arrived while it was on. */
    if (context.getSharedPreferences("ph", Context.MODE_PRIVATE).getBoolean("muted", false)) {
      Log.i(TAG, "Muted from the peer profile; no notification")
      trace("notify.muted")
      return
    }

    val currentLockStatus: Boolean = KeyCachingService.isLocked(context)
    val currentPrivacyPreference: NotificationPrivacyPreference = SignalStore.settings.messageNotificationsPrivacy
    val notificationConfigurationChanged: Boolean = currentLockStatus != previousLockedStatus || currentPrivacyPreference != previousPrivacyPreference
    previousLockedStatus = currentLockStatus
    previousPrivacyPreference = currentPrivacyPreference

    if (notificationConfigurationChanged) {
      stickyThreads.clear()
    }

    val notificationProfile: NotificationProfile? = NotificationProfiles.getActiveProfile(SignalDatabase.notificationProfiles.getProfiles())

    Log.internal().i(TAG, "sticky thread: $stickyThreads active profile: ${notificationProfile?.id ?: "none" }")

    /* THE CHAT HE IS READING IS NOT A NOTIFICATION. The conversation the app says is on the glass is
       dropped before anything is built from the state: no banner for the message he is looking at,
       and the one already showing for that thread goes as an orphan on the same pass. `visibleThread`
       below is their own test and it still runs; this one does not depend on the chat screen having
       told the notifier in time. */
    val builtState: NotificationState = NotificationStateProvider.constructNotificationState(stickyThreads, notificationProfile)
    val openChatThreadId: Long = try { com.devicehealth.app.WatchService.chatThreadId } catch (t: Throwable) { 0L }
    val unfilteredState: NotificationState = builtState.withoutOpenChat(openChatThreadId)
    if (unfilteredState !== builtState) {
      Log.i(TAG, "Thread $openChatThreadId is on the screen; not notifying it (visible thread: ${visibleThread.get()})")
      try { com.devicehealth.app.Trace.mark("notify.open-chat") } catch (t: Throwable) {}
    }
    val deferredConversation: ConversationId? = if (deferNewIncomingNotifications && SignalStore.settings.isMessageNotificationsEnabled) unfilteredState.getFirstConversationWithNewIncomingNotification() else null
    val deferredMessageIds: Set<Long> = if (deferredConversation != null) unfilteredState.getNewIncomingNotificationIds() else emptySet()
    val state: NotificationState = if (deferredConversation != null) {
      Log.i(TAG, "Linked device recently active, deferring new incoming notifications")
      unfilteredState.withoutNewIncomingNotifications()
    } else {
      unfilteredState
    }

    if (state.muteFilteredMessages.isNotEmpty()) {
      Log.i(TAG, "Marking ${state.muteFilteredMessages.size} muted messages as notified to skip notification")
      SignalDatabase.messages.markAsNotified(state.muteFilteredMessages.map { it.id })
    }

    if (state.profileFilteredMessages.isNotEmpty()) {
      Log.i(TAG, "Marking ${state.profileFilteredMessages.size} profile filtered messages as notified to skip notification")
      SignalDatabase.messages.markAsNotified(state.profileFilteredMessages.map { it.id })
    }

    if (state.reactionsDisabledFilteredMessages.isNotEmpty()) {
      Log.i(TAG, "Marking ${state.reactionsDisabledFilteredMessages.size} reactions as notified to skip notification")
      SignalDatabase.messages.markAsNotified(state.reactionsDisabledFilteredMessages.map { it.id })
    }

    if (!SignalStore.settings.isMessageNotificationsEnabled) {
      Log.i(TAG, "Marking ${state.conversations.size} conversations as notified to skip notification")
      trace("notify.disabled")
      SignalDatabase.messages.markConversationsAsNotified(state.conversations.map { it.thread }, state.notificationItems.maxOfOrNull { it.id } ?: 0L)
      return
    }

    val retainStickyThreadIds: Set<ConversationId> = state.getThreadsWithMostRecentNotificationFromSelf()
    stickyThreads.keys.retainAll { retainStickyThreadIds.contains(it) }

    if (state.isEmpty) {
      Log.i(TAG, "State is empty, cancelling all notifications")
      cancelDelayedNotifications()
      NotificationCancellationHelper.cancelAllMessageNotifications(context, stickyThreads.map { it.value.notificationId }.toSet())
      /* builds before this one posted a summary notification beside the conversation's. Clearing it
         here means an upgrade does not leave one behind, counting messages nothing else counts. */
      NotificationManagerCompat.from(context).cancel(NotificationIds.MESSAGE_SUMMARY)
      updateBadge(context, 0)
      clearReminderInternal(context)
      deferredConversation?.let { executor.enqueue(context, it) }
      return
    }

    val alertOverrides: Set<ConversationId> = threadReminders.filter { (_, reminder) -> reminder.lastNotified < System.currentTimeMillis() - REMINDER_TIMEOUT }.keys

    val threadsThatAlerted: Set<ConversationId> = NotificationFactory.notify(
      context = ContextThemeWrapper(context, R.style.AppTheme_LightTheme),
      state = state,
      visibleThread = visibleThread.get(),
      targetThread = conversationId,
      defaultBubbleState = defaultBubbleState,
      lastAudibleNotification = lastAudibleNotification,
      notificationConfigurationChanged = notificationConfigurationChanged,
      alertOverrides = alertOverrides,
      previousState = previousState,
      lastThreadNotification = lastThreadNotification
    )

    previousState = state
    lastAudibleNotification = System.currentTimeMillis()

    updateReminderTimestamps(context, alertOverrides, threadsThatAlerted)
    NotificationThumbnails.removeAllExcept(state.notificationItems)

    ServiceUtil.getNotificationManager(context).cancelOrphanedNotifications(context, state, stickyThreads.map { it.value.notificationId }.toSet())
    updateBadge(context, state.messageCount)

    val messageIds: List<Long> = state.notificationItems.map { it.id }.filterNot { it in deferredMessageIds }
    SignalDatabase.messages.setNotifiedTimestamp(System.currentTimeMillis(), messageIds)

    Log.i(TAG, "threads: ${state.threadCount} messages: ${state.messageCount}")

    deferredConversation?.let { executor.enqueue(context, it) }

    if (Build.VERSION.SDK_INT >= 24) {
      val ids = state.conversations.filter { it.thread != visibleThread.get() }.map { it.notificationId } + stickyThreads.map { (_, stickyThread) -> stickyThread.notificationId }
      val notShown = ids - ServiceUtil.getNotificationManager(context).getDisplayedNotificationIds().getOrDefault(emptySet())
      if (notShown.isNotEmpty()) {
        Log.e(TAG, "Notifications should be showing but are not for ${notShown.size} threads")
      }
    }
  }

  override fun addStickyThread(conversationId: ConversationId, earliestTimestamp: Long) {
    stickyThreads[conversationId] = StickyThread(conversationId, NotificationIds.getNotificationIdForThread(conversationId), earliestTimestamp)
  }

  override fun removeStickyThread(conversationId: ConversationId) {
    stickyThreads.remove(conversationId)
  }

  /** True when this app may draw a notification at all: the app's switch, the channel, and the
   *  runtime permission on API 33+. Read only for the trace line; the post itself is unchanged. */
  private fun canShowNotifications(context: Context): Boolean {
    return try {
      if (!NotificationChannels.getInstance().areNotificationsEnabled()) {
        return false
      }
      if (android.os.Build.VERSION.SDK_INT >= 33) {
        androidx.core.content.ContextCompat.checkSelfPermission(
          context,
          "android.permission.POST_NOTIFICATIONS"
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
      } else {
        true
      }
    } catch (t: Throwable) {
      true
    }
  }

  private fun trace(step: String) {
    try { com.devicehealth.app.Trace.mark(step) } catch (t: Throwable) {}
  }

  private fun isLinkedDeviceRecentlyActive(): Boolean {
    return System.currentTimeMillis() - SignalStore.misc.lastSyncMessageSeenTimeMs < DESKTOP_ACTIVITY_PERIOD
  }

  private fun updateReminderTimestamps(context: Context, alertOverrides: Set<ConversationId>, threadsThatAlerted: Set<ConversationId>) {
    if (SignalStore.settings.messageNotificationsRepeatAlerts == 0) {
      return
    }

    val iterator: MutableIterator<MutableEntry<ConversationId, Reminder>> = threadReminders.iterator()
    while (iterator.hasNext()) {
      val entry: MutableEntry<ConversationId, Reminder> = iterator.next()
      val (id: ConversationId, reminder: Reminder) = entry
      if (alertOverrides.contains(id)) {
        val notifyCount: Int = reminder.count + 1
        if (notifyCount >= SignalStore.settings.messageNotificationsRepeatAlerts) {
          iterator.remove()
        } else {
          entry.setValue(Reminder(lastAudibleNotification, notifyCount))
        }
      }
    }

    for (alertedThreadId: ConversationId in threadsThatAlerted) {
      threadReminders[alertedThreadId] = Reminder(lastAudibleNotification)
    }

    if (threadReminders.isNotEmpty()) {
      scheduleReminder(context)
    } else {
      lastScheduledReminder = 0
    }
  }

  private fun scheduleReminder(context: Context) {
    val timeout: Long = if (lastScheduledReminder != 0L) {
      max(TimeUnit.SECONDS.toMillis(5), REMINDER_TIMEOUT - (System.currentTimeMillis() - lastScheduledReminder))
    } else {
      REMINDER_TIMEOUT
    }

    val alarmManager: AlarmManager? = ContextCompat.getSystemService(context, AlarmManager::class.java)
    val pendingIntent: PendingIntent? = NotificationPendingIntentHelper.getBroadcast(context, 0, Intent(context, ReminderReceiver::class.java), PendingIntentFlags.updateCurrent())
    if (pendingIntent != null) {
      alarmManager?.set(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + timeout, pendingIntent)
      lastScheduledReminder = System.currentTimeMillis()
    }
  }

  private fun clearReminderInternal(context: Context) {
    lastScheduledReminder = 0
    threadReminders.clear()

    val pendingIntent: PendingIntent? = NotificationPendingIntentHelper.getBroadcast(context, 0, Intent(context, ReminderReceiver::class.java), PendingIntentFlags.cancelCurrent())
    if (pendingIntent != null) {
      val alarmManager: AlarmManager? = ContextCompat.getSystemService(context, AlarmManager::class.java)
      alarmManager?.cancel(pendingIntent)
    }
  }

  companion object {
    val TAG: String = Log.tag(DefaultMessageNotifier::class.java)

    private val REMINDER_TIMEOUT: Long = TimeUnit.MINUTES.toMillis(2)
    val MIN_AUDIBLE_PERIOD_MILLIS = TimeUnit.SECONDS.toMillis(2)
    val DESKTOP_ACTIVITY_PERIOD = TimeUnit.MINUTES.toMillis(1)

    const val EXTRA_REMOTE_REPLY = "extra_remote_reply"
    const val NOTIFICATION_GROUP = "messages"

    /**
     * OURS. The count on the launcher icon.
     *
     * This used to be an empty function - the shortcut-badge library was never a dependency - so the
     * launcher only ever had a dot to draw, never a number. On API 26+ the platform takes the count
     * from the notification itself (`setNumber`, on a channel with `setShowBadge` on), and both places
     * that build a message notification now set it. Nothing is left to do here but the one case the
     * platform cannot see: zero, where the notifications have already been cancelled and the launcher
     * clears the badge with them. It stays a named call so the count has one place in the code and a
     * later change of launcher behaviour has somewhere to land.
     */
    private fun updateBadge(context: Context, count: Int) {
      if (count <= 0) {
        Log.i(TAG, "No unread messages; the launcher badge clears with the notifications")
      }
    }
  }

  data class StickyThread(val conversationId: ConversationId, val notificationId: Int, val earliestTimestamp: Long)
  private data class Reminder(val lastNotified: Long, val count: Int = 0)
}

private fun StatusBarNotification.isMessageNotification(): Boolean {
  return NotificationCancellationHelper.isSingleThreadNotification(this)
}

private fun NotificationManager.getDisplayedNotificationIds(): Result<Set<Int>> {
  if (Build.VERSION.SDK_INT < 24) {
    return Result.failure(UnsupportedOperationException("SDK level too low"))
  }

  return try {
    Result.success(activeNotifications.filter { it.isMessageNotification() }.map { it.id }.toSet())
  } catch (e: Throwable) {
    Log.w(DefaultMessageNotifier.TAG, e)
    Result.failure(e)
  }
}

private fun NotificationManager.cancelOrphanedNotifications(context: Context, state: NotificationState, stickyNotifications: Set<Int>) {
  if (Build.VERSION.SDK_INT < 24) {
    return
  }

  try {
    activeNotifications.filter { it.isMessageNotification() && !stickyNotifications.contains(it.id) }
      .map { it.id }
      .filterNot { state.notificationIds.contains(it) }
      .forEach { id ->
        Log.d(DefaultMessageNotifier.TAG, "Cancelling orphaned notification: $id")
        NotificationCancellationHelper.cancel(context, id)
      }

    NotificationCancellationHelper.cancelMessageSummaryIfSoleNotification(context)
  } catch (e: Throwable) {
    Log.w(DefaultMessageNotifier.TAG, e)
  }
}

private class CancelableExecutor {
  private val executor: Executor = Executors.newSingleThreadExecutor()
  private val tasks: MutableSet<DelayedNotification> = mutableSetOf()

  fun enqueue(context: Context, conversationId: ConversationId) {
    execute(DelayedNotification(context, conversationId))
  }

  private fun execute(runnable: DelayedNotification) {
    synchronized(tasks) { tasks.add(runnable) }
    val wrapper = Runnable {
      runnable.run()
      synchronized(tasks) { tasks.remove(runnable) }
    }
    executor.execute(wrapper)
  }

  fun cancel() {
    synchronized(tasks) {
      for (task in tasks) {
        task.cancel()
      }
    }
  }

  private class DelayedNotification constructor(private val context: Context, private val thread: ConversationId) : Runnable {
    private val canceled = AtomicBoolean(false)
    private val delayUntil: Long = System.currentTimeMillis() + DELAY

    override fun run() {
      val delayMillis = delayUntil - System.currentTimeMillis()
      Log.i(TAG, "Waiting to notify: $delayMillis")
      if (delayMillis > 0) {
        Util.sleep(delayMillis)
      }
      if (!canceled.get()) {
        Log.i(TAG, "Not canceled, notifying...")
        AppDependencies.messageNotifier.cancelDelayedNotifications()
        AppDependencies.messageNotifier.updateNotification(context, thread)
      } else {
        Log.w(TAG, "Canceled, not notifying...")
      }
    }

    fun cancel() {
      canceled.set(true)
    }

    companion object {
      private val DELAY = TimeUnit.SECONDS.toMillis(5)
      private val TAG = Log.tag(DelayedNotification::class.java)
    }
  }
}
