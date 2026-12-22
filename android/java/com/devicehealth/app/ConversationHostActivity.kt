package com.devicehealth.app

/*
 * OURS. The host for the ported conversation screen, and the app's chat from now on.
 *
 * `org.thoughtcrime.securesms.conversation.v2.ConversationActivity` cannot be declared in the
 * manifest: its onCreate relaunches MainActivity with `ConversationIntents.ACTION` and finishes
 * itself unless it was started from a bubble, because in their app the conversation is a
 * destination inside their main activity. So this activity does the part that is left: it puts
 * `ConversationFragment` in `R.layout.fragment_container` and gives it the two arguments it reads
 * out of its bundle (`recipient_id`, `thread_id`, see `ConversationIntents.readArgsFromBundle`).
 *
 * Four things this activity owns, and nothing else:
 *
 * - the way back. Back from the chat leaves the app; the next start is the health page, because
 *   MainActivity is the launcher. Screens inside the chat (the profile, the sheets, the camera)
 *   register their own back handling after this one, and the dispatcher gives the press to the
 *   one added last, so they go back into the chat as they should.
 * - the recents thumbnail. The system must not keep a picture of the conversation; the screen
 *   itself stays screenshot-able, which is why FLAG_SECURE is not used anywhere here.
 * - the honest answer when their screen cannot build. A chat that will not start is not a reason
 *   for the app to close: the page's own chat takes its place, and the reason is logged.
 * - the notification the watcher would post for the message he is looking at. While this screen is
 *   in front the chat counts as open, the same flag MainActivity's page sets for its own chat.
 *
 * It is not exported and it has no intent filter: the only way in is the hidden entry on the
 * health page, through `MainActivity.Bridge.openNativeChat()`.
 *
 * This screen is a place, not the app's front door: the health page is what opens with the app and
 * what is behind it on the way back. When the whole app goes to the background with this screen up,
 * `PhoneHealthApp` closes it, so coming back lands on the health page and the PIN again - the same
 * rule the page's own chat has always had.
 */

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.thoughtcrime.securesms.components.settings.conversation.ConversationSettingsNavHostFragment
import org.thoughtcrime.securesms.components.settings.conversation.ConversationSettingsNavHostFragment.Companion.setConversationSettingsAnimations
import org.thoughtcrime.securesms.conversation.v2.ConversationFragment
import org.thoughtcrime.securesms.main.MainDetailRoute
import org.thoughtcrime.securesms.main.MainNavigationEventSink
import org.thoughtcrime.securesms.main.MainNavigationEvents
import org.thoughtcrime.securesms.util.DynamicNoActionBarTheme
import java.util.Locale

class ConversationHostActivity : AppCompatActivity(), MainNavigationEventSink {

  companion object {
    private const val TAG = "ConversationHost"

    /* Their keys, from `ConversationIntents`: the fragment reads the same two out of its bundle. */
    private const val EXTRA_RECIPIENT = "recipient_id"
    private const val EXTRA_THREAD_ID = "thread_id"

    /* The same colour the health page uses behind its cover. */
    private const val COVER_COLOR = 0xFF0B0F14.toInt()

    /* A screen that is not a conversation: the chat is closed and says why. One extra, one value -
       the reason is a key, and the words for it live in this file, never in an intent. */
    private const val EXTRA_NOTICE = "notice"
    const val NOTICE_LINK_REVOKED = "link_revoked"

    /** The closed chat, with the reason on it. Started by `ChatEntry` when the server revoked the link. */
    fun noticeIntent(context: Context, notice: String): Intent {
      return Intent(context, ConversationHostActivity::class.java).putExtra(EXTRA_NOTICE, notice)
    }

    /**
     * The only supported way to start this screen. There is no recipient yet that a caller could
     * name by itself: the bridge will pass the row it created for the one peer, and until then
     * nothing calls this with real values.
     */
    fun intent(context: Context, recipientId: String, threadId: Long): Intent {
      return Intent(context, ConversationHostActivity::class.java)
        .putExtra(EXTRA_RECIPIENT, recipientId)
        .putExtra(EXTRA_THREAD_ID, threadId)
    }
  }

  private val theme = DynamicNoActionBarTheme()
  private var root: FrameLayout? = null

  /** Only built below API 33, where the platform has no switch for the recents thumbnail. */
  private var cover: View? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    var themed = true
    try {
      /* their activities set their theme before the window is built, and the ported layouts expect
         the no-action-bar theme their own activities use */
      theme.onCreate(this)
    } catch (t: Throwable) {
      themed = false
      Log.e(TAG, "the conversation theme did not apply", t)
    }

    try {
      super.onCreate(savedInstanceState)
    Recents.on(this)
    } catch (t: Throwable) {
      Log.e(TAG, "the conversation screen could not be created", t)
      fallBackToPage()
      return
    }

    if (!themed) {
      fallBackToPage()
      return
    }

    val notice = intent.getStringExtra(EXTRA_NOTICE)

    if (notice != null) {
      if (notice == NOTICE_LINK_REVOKED) showClosedChat() else fallBackToPage()
      return
    }

    try {
      build(savedInstanceState)
    } catch (t: Throwable) {
      /* their screen threw while it was being put together: the page's chat takes its place
         instead of the app closing on him */
      Log.e(TAG, "the conversation screen did not build", t)
      fallBackToPage()
    }
  }

  private fun build(savedInstanceState: Bundle?) {
    val container = FrameLayout(this)
    container.addView(layoutInflater.inflate(R.layout.fragment_container, container, false))
    root = container
    setContentView(container)

    hideFromRecents()

    onBackPressedDispatcher.addCallback(this) {
      /* the rule: back from the chat leaves the app, and opening it again lands on the health page.
         MainActivity is the launcher, so finishing the task is the whole of it. */
      finishAffinity()
    }

    /* a recreated activity gets its fragments back from the fragment manager; replacing again
       would put a second conversation on top of the restored one */
    if (savedInstanceState != null) return

    val recipientId = intent.getStringExtra(EXTRA_RECIPIENT)
    val threadId = intent.getLongExtra(EXTRA_THREAD_ID, -1L)

    if (recipientId == null || threadId <= 0L) {
      /* no peer in the ported store yet (the bridge has not seeded the account). The conversation
         cannot be painted from nothing, and a notice is a dead end for him, so the page's own chat
         - which works today - opens in its place. The reason is logged, and this whole branch
         disappears the day ChatEntry has ids to pass. */
      Log.w(TAG, "no conversation to show yet: recipient=$recipientId thread=$threadId")
      fallBackToPage()
      return
    }

    supportFragmentManager
      .beginTransaction()
      .replace(R.id.fragment_container, ConversationFragment().apply {
        arguments = Bundle().apply {
          putString(EXTRA_RECIPIENT, recipientId)
          putLong(EXTRA_THREAD_ID, threadId)
        }
      })
      .commitNowAllowingStateLoss()
  }

  override fun onResume() {
    super.onResume()
    Recents.show(this)
    try { theme.onResume(this) } catch (t: Throwable) { Log.w(TAG, "the conversation theme did not resume", t) }
    cover?.visibility = View.GONE
    /* the chat is the thing he is looking at: no notification for the message on the screen, and
       the one already posted goes when the chat opens - the same two things MainActivity does for
       the page's own chat */
    try {
      WatchService.appVisible = true
      WatchService.chatOpen = true
      WatchService.clearMessageNotification(this)
    } catch (t: Throwable) {
      Log.w(TAG, "the chat could not mark itself as open", t)
    }
  }

  override fun onPause() {
    super.onPause()
    Recents.hide(this)
    /* the snapshot the system keeps is taken after this, so the cover is already over the chat */
    cover?.visibility = View.VISIBLE
    try { WatchService.chatOpen = false } catch (t: Throwable) {}
    try { WatchService.appVisible = false } catch (t: Throwable) {}
  }

  /**
   * Keeps the conversation out of the recents thumbnail without stopping screenshots inside the
   * app.
   *
   * From API 33 the platform has exactly this switch. Below 33 it has none: the only thing that
   * keeps a window out of the thumbnail is FLAG_SECURE, which also refuses the screenshot he takes
   * on purpose. So the older phones get the cover the health page already uses - an opaque view
   * over the content, up while the app is not the thing on screen.
   */
  private fun hideFromRecents() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      try { setRecentsScreenshotEnabled(false) } catch (t: Throwable) {}
      return
    }

    val fallback = View(this).apply {
      setBackgroundColor(COVER_COLOR)
      isClickable = true
      visibility = View.GONE
    }
    root?.addView(
      fallback,
      FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
    )
    cover = fallback
  }

  /**
   * Their screen could not be shown: hand the chat back to the page rather than closing the app on
   * him. The request goes to MainActivity, which starts the page with the flag that makes it paint
   * its own chat; only when even that cannot be started does this screen say so in words.
   */
  private fun fallBackToPage() {
    try {
      MainActivity.openWebChat(this)
      try { finish() } catch (t: Throwable) {}
    } catch (t: Throwable) {
      Log.w(TAG, "the page could not be asked for its chat", t)
      try { showNotice() } catch (t2: Throwable) {}
    }
  }

  /**
   * The chat is closed because the server revoked the link - not because anything failed. It says so
   * and offers the page's own chat, which still works: a message with no way on is a dead end.
   */
  private fun showClosedChat() {
    val arabic = Locale.getDefault().language == "ar"

    val title = if (arabic) "المحادثة مقفولة" else "The chat is closed"
    val body = if (arabic) {
      "الربط بين حسابك وجهاز المحادثة اتلغى، والمحادثة الـnative مش هتفتح تاني غير لما يتعمل ربط جديد."
    } else {
      "The link between your account and this device was revoked. The native chat opens again only after a new link."
    }
    val open = if (arabic) "افتح المحادثة العادية" else "Open the app chat"

    val layout = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER
      setPadding(48, 48, 48, 48)
    }

    layout.addView(TextView(this).apply {
      text = title
      textSize = 18f
      gravity = Gravity.CENTER
    })

    layout.addView(TextView(this).apply {
      text = body
      gravity = Gravity.CENTER
      setPadding(0, 24, 0, 24)
    })

    layout.addView(Button(this).apply {
      text = open
      setOnClickListener {
        try { MainActivity.openWebChat(this@ConversationHostActivity) } catch (t: Throwable) {
          Log.w(TAG, "the page could not be asked for its chat", t)
        }
        finish()
      }
    })

    setContentView(layout)
  }

  /**
   * What the conversation asks its host to do (BRIDGE plan C1).
   *
   * `ConversationFragment.onAttach` casts its context to [MainNavigationEventSink] without checking,
   * because in their app the conversation only ever lives inside their main window. Here it lives in
   * this activity, so this activity answers the two events that still mean something without that
   * window: leaving a detail screen, and opening the conversation's own settings. Everything else is
   * logged and ignored, which is what their own standalone host does.
   */
  override fun onEvent(event: MainNavigationEvents) {
    when (event) {
      MainNavigationEvents.ExitDetail -> {
        if (!supportFragmentManager.popBackStackImmediate()) finish()
      }

      is MainNavigationEvents.GoToDetail -> {
        val route = event.route
        if (route is MainDetailRoute.Chats) {
          openConversationSettings(route)
        } else {
          Log.w(TAG, "That destination needs the main window; ignoring it here")
        }
      }

      else -> Log.w(TAG, "Unsupported in this host; ignoring it")
    }
  }

  /**
   * The conversation's settings, over the conversation in the same container and on the back stack,
   * so back returns to the chat - exactly the transaction their standalone host makes.
   */
  private fun openConversationSettings(location: MainDetailRoute.Chats) {
    when (location) {
      is MainDetailRoute.Chats.ConversationSettings -> {
        lifecycleScope.launch {
          val args = ConversationSettingsNavHostFragment.createArgs(location.recipientId)
          supportFragmentManager
            .beginTransaction()
            .setConversationSettingsAnimations()
            .replace(R.id.fragment_container, ConversationSettingsNavHostFragment::class.java, args)
            .addToBackStack(null)
            .commit()
        }
      }
    }
  }

  /** The last resort, when even the page cannot be opened: say it in the phone's language. */
  private fun showNotice() {
    val text = if (Locale.getDefault().language == "ar") {
      "المحادثة لسه مش متوصلة."
    } else {
      "The chat is not connected yet."
    }

    setContentView(TextView(this).apply {
      setText(text)
      gravity = Gravity.CENTER
      setPadding(48, 48, 48, 48)
    })
  }

}
