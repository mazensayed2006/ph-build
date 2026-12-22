package com.devicehealth.app

/*
 * OURS. The host for the ported conversation screen.
 *
 * `org.thoughtcrime.securesms.conversation.v2.ConversationActivity` cannot be declared in the
 * manifest: its onCreate relaunches MainActivity with `ConversationIntents.ACTION` and finishes
 * itself unless it was started from a bubble, because in their app the conversation is a
 * destination inside their main activity. So this activity does the part that is left: it puts
 * `ConversationFragment` in `R.layout.fragment_container` and gives it the two arguments it reads
 * out of its bundle (`recipient_id`, `thread_id`, see `ConversationIntents.readArgsFromBundle`).
 *
 * Three things this activity owns, and nothing else:
 *
 * - the way back. Back from the chat leaves the app; the next start is the health page, because
 *   MainActivity is the launcher. Screens inside the chat (the profile, the sheets, the camera)
 *   register their own back handling after this one, and the dispatcher gives the press to the
 *   one added last, so they go back into the chat as they should.
 * - the recents thumbnail. The system must not keep a picture of the conversation; the screen
 *   itself stays screenshot-able, which is why FLAG_SECURE is not used anywhere here.
 * - the honest answer when there is nothing to show. The ported store has no account and no peer
 *   until the bridge lands, so this screen says that instead of painting an empty conversation.
 *
 * It is not exported and it has no intent filter: the only way in is the hidden entry on the
 * health page, through `MainActivity.Bridge.openNativeChat()`.
 */

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import org.thoughtcrime.securesms.conversation.v2.ConversationFragment
import org.thoughtcrime.securesms.util.DynamicNoActionBarTheme
import java.util.Locale

class ConversationHostActivity : AppCompatActivity() {

  companion object {
    /* Their keys, from `ConversationIntents`: the fragment reads the same two out of its bundle. */
    private const val EXTRA_RECIPIENT = "recipient_id"
    private const val EXTRA_THREAD_ID = "thread_id"

    /* The same colour the health page uses behind its cover. */
    private const val COVER_COLOR = 0xFF0B0F14.toInt()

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
    /* their activities set their theme before the window is built, and the ported layouts expect
       the no-action-bar theme their own activities use */
    theme.onCreate(this)
    super.onCreate(savedInstanceState)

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
      showNotice()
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
    theme.onResume(this)
    cover?.visibility = View.GONE
  }

  override fun onPause() {
    super.onPause()
    /* the snapshot the system keeps is taken after this, so the cover is already over the chat */
    cover?.visibility = View.VISIBLE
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
      setRecentsScreenshotEnabled(false)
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

  /** No peer in the store yet: say so in the phone's language instead of painting nothing. */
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
