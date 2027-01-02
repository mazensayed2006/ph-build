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
 * Five things this activity owns, and nothing else:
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
 * - the empty chat. When the link is active and nobody has paired yet, this screen opens with the
 *   words for that, the two ways to pair, and the composer switched off - and it stays native. He
 *   said it plainly: no tap inside the app goes back to the page (his decision: the chat opens
 *   native, and the page is not a fallback).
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
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import org.thoughtcrime.securesms.bridge.ChatEntry
import org.thoughtcrime.securesms.bridge.Identity
import org.thoughtcrime.securesms.bridge.Route
import org.thoughtcrime.securesms.components.settings.conversation.ConversationSettingsNavHostFragment
import org.thoughtcrime.securesms.components.settings.conversation.ConversationSettingsNavHostFragment.Companion.setConversationSettingsAnimations
import org.thoughtcrime.securesms.conversation.v2.ConversationFragment
import org.thoughtcrime.securesms.main.MainDetailRoute
import org.thoughtcrime.securesms.main.MainNavigationEventSink
import org.thoughtcrime.securesms.main.MainNavigationEvents
import org.thoughtcrime.securesms.util.DynamicNoActionBarTheme
import java.util.Locale

class ConversationHostActivity : AppCompatActivity(), MainNavigationEventSink,
  org.thoughtcrime.securesms.components.voice.VoiceNoteMediaControllerOwner {

  companion object {
    private const val TAG = "ConversationHost"

    /** one warning per launch, not one per chat open */
    private val peerKeyWarned = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * True while a conversation screen exists in this task.
     *
     * The door asks this before it opens the chat: a second instance started on top of the health
     * screen is a conversation that begins from nothing, and the one below it - with his draft, his
     * place in the thread and any editor he had open above it - was being abandoned rather than
     * returned to. When it is true the door closes the health screen instead and the task comes back
     * to where he was.
     */
    @Volatile private var alive = false

    @JvmStatic fun isAlive(): Boolean = alive

    /** How often the waiting chat asks the bridge whether the other phone has linked. */
    /*
     * Five seconds was one request per screen per five seconds, for as long as the empty chat was in
     * front, and nothing on the other phone answers in five seconds: the pairing is a code one person
     * reads out and the other types. Fifteen seconds is still "it opens by itself" to the person
     * waiting, and it is a third of the traffic.
     */
    private const val PAIRING_POLL_MS = 15000L

    /* NOTE: there is no "asked" marker any more. It was written before the dialog was answered, so
       one dismissal silenced the notice for good while the phone stayed on a key nobody accepted.
       The record of a refusal lives in `KeyCarrier.refusePeerKey`, per account, and the state stays
       CHANGED until the key is accepted. */

    /* Their keys, from `ConversationIntents`: the fragment reads the same two out of its bundle. */
    private const val EXTRA_RECIPIENT = "recipient_id"
    private const val EXTRA_THREAD_ID = "thread_id"

    /* NO NETWORK, AND THE CONVERSATION STILL OPENS. The rows are on the phone; a chat that will not
       draw them because a server call failed is the phone hiding what it already has. This extra
       says the screen was opened from the store alone, so it draws the conversation and a strip at
       the top that says there is no connection - not the "unreachable" page. */
    private const val EXTRA_OFFLINE = "offline"

    /* The same colour the health page uses behind its cover. */
    private const val COVER_COLOR = 0xFF0B0F14.toInt()

    /* A screen that is not a conversation: the chat is closed and says why. One extra, one value -
       the reason is a key, and the words for it live in this file, never in an intent. */
    private const val EXTRA_NOTICE = "notice"
    const val NOTICE_LINK_REVOKED = "link_revoked"

    /* The worker did not answer. Not a closed chat and not a page: the same screen with one sentence
       and one button that asks again. */
    const val NOTICE_UNREACHABLE = "unreachable"

    /* The worker DID answer, with something this app cannot open the chat on (a 403, a 409, a 200
       it cannot read). A retry asks the same question and gets the same sentence, so the screen
       shows the status and the code, and offers the page's chat, which is the path that can still
       fix it. One extra, one value: "<status> <code>", made by ChatEntry, never by the server. */
    const val NOTICE_REFUSED = "refused"

    /* 401 app_session_invalid: the session is gone. The one way on is the sign-in, so this screen
       says that and opens it - not the page's chat, and not "cannot reach the server". */
    const val NOTICE_SESSION_ENDED = "session_ended"

    /* The link is fine and this install cannot run the chat yet: the keys were not registered, or
       the store holds another account. One extra, one value: the step that stopped, a word from
       ChatEntry, never a sentence from a server. */
    const val NOTICE_NOT_READY = "not_ready"
    private const val EXTRA_NOTICE_DETAIL = "notice_detail"

    /* The bridge account exists and nothing links it yet: only that account's own password proves
       it. The screen asks for it, and the answer is the POST that links the account. One extra,
       none - the password is typed on the screen and is never carried in an intent. */
    const val NOTICE_PASSWORD_REQUIRED = "password_required"

    /* The link is active and nobody has paired yet: the chat opens empty and says so. One extra, one
       value - the server's own word for why there is nobody on the other end. */
    private const val EXTRA_WAITING = "waiting"

    /* Where the screen is after a rotation: a conversation that was painted stays a conversation,
       even though the intent that started it still says "waiting". */
    private const val STATE_CONVERSATION = "conversation"

    /** The closed chat, with the reason on it. Started by `ChatEntry` when the server revoked the link. */
    fun noticeIntent(context: Context, notice: String, detail: String? = null): Intent {
      val intent = Intent(context, ConversationHostActivity::class.java).putExtra(EXTRA_NOTICE, notice)
      if (detail != null) intent.putExtra(EXTRA_NOTICE_DETAIL, detail)
      return intent
    }

    /** The conversation, on the rows `ChatEntry` made for the one peer. */
    fun intent(context: Context, recipientId: String, threadId: Long): Intent {
      return Intent(context, ConversationHostActivity::class.java)
        .putExtra(EXTRA_RECIPIENT, recipientId)
        .putExtra(EXTRA_THREAD_ID, threadId)
    }

    /** The conversation, opened from the store alone because there is no network. */
    fun offlineIntent(context: Context, recipientId: String, threadId: Long): Intent {
      return Intent(context, ConversationHostActivity::class.java)
        .putExtra(EXTRA_RECIPIENT, recipientId)
        .putExtra(EXTRA_THREAD_ID, threadId)
        .putExtra(EXTRA_OFFLINE, true)
    }

    /** The same screen with nobody to talk to yet: the link is active, the peer has not linked. */
    fun waitingIntent(context: Context, peerState: String): Intent {
      return Intent(context, ConversationHostActivity::class.java).putExtra(EXTRA_WAITING, peerState)
    }
  }

  private val theme = DynamicNoActionBarTheme()
  private var root: FrameLayout? = null

  /** Only built below API 33, where the platform has no switch for the recents thumbnail. */
  private var cover: View? = null

  /* the line above the conversation that says the other phone's key is not verified, and opens the
     dialog; null until the conversation is on screen */
  private var unverifiedBarView: View? = null

  /** The two lines of the empty chat, kept so a pairing can change them without rebuilding the screen. */
  private var waitingTitle: TextView? = null
  private var waitingBody: TextView? = null

  /** True once the conversation itself is on screen; saved so a rotation does not undo a pairing. */
  private var showingConversation = false

    /** the conversation this screen is drawing; -1 until paint() or the intent has one */
    private var drawnThreadId = -1L

  /**
   * OURS: whether this screen is in front of him right now.
   *
   * The read mark is asked for twice - at `onResume`, and again when `showConversation` learns which
   * conversation it is drawing - and the second one must only count if the screen is still the thing
   * he is looking at. A paint that lands while the app is in the background is not a read.
   */
  private var screenResumed = false

  /** The one button on the "could not reach the server" screen, off while a retry is in flight. */
  private var retry: Button? = null

  /** True while the waiting chat is on screen and asking the bridge again. */
  private var polling = false

  /* The voice-note player asks its activity for a controller: the fragment does
     requireListener<VoiceNoteMediaControllerOwner>() on its first render, which casts the activity.
     This activity did not implement the interface, so opening the chat died every time with
     "ClassCastException: ConversationHostActivity cannot be cast to VoiceNoteMediaControllerOwner".
     Their ConversationActivity carries the same field, created the same way - postponed, because
     nothing plays a voice note until he taps one. */
  override val voiceNoteMediaController: org.thoughtcrime.securesms.components.voice.VoiceNoteMediaController by lazy {
    org.thoughtcrime.securesms.components.voice.VoiceNoteMediaController(this, true)
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    Perf.begin("chat.open")
    Perf.screen(this, "nav.chat")
    com.devicehealth.app.Trace.mark("chat.screen")
    alive = true

    /* the media key: this phone's identity blob against the other phone's published key. Off the
       main thread, and only a preparation - a chat with no key yet still opens, and a picture sent
       before it lands fails with a reason instead of going up in the clear. */
    try { com.devicehealth.app.attach.MediaPipeline.prepare(this) } catch (t: Throwable) {
      Log.w(TAG, "the media key was not prepared", t)
    }
    /* OURS: the other phone's picture. It is on the account as a media key (`/api/me` -> peer.avatar)
       and nothing ever fetched it, so the header drew a letter on a phone whose account had one.
       Off the main thread, once per open, and skipped when the key has not changed. */
    try { com.devicehealth.app.PeerAvatar.refresh(this) } catch (t: Throwable) {
      Log.w(TAG, "the other phone's picture was not fetched", t)
    }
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
      showNotice()
      return
    }

    if (!themed) {
      showNotice()
      return
    }

    /* the rule: back from the chat leaves the app, and opening it again lands on the health page.
       MainActivity is the launcher, so finishing the task is the whole of it. Added once, for every
       shape this screen takes below.
     *
     * THE ONE THING THIS SCREEN PUTS OVER ITSELF COMES OFF FIRST. The conversation's settings - the
     * other party's profile, and every screen inside it - is a fragment on this activity's own back
     * stack, not an activity on top of it. This callback used to finish the whole task without
     * looking, so back from the profile left the app instead of returning to the chat; and because a
     * finish here kills every activity in the task, nothing below got a chance. Now the back stack
     * is consulted first: a sheet comes off, the chat stays, and only the chat itself leaves the app.
     * (A nav host inside that sheet registers its own callback later than this one, so its internal
     * steps still pop before this runs.) */
    onBackPressedDispatcher.addCallback(this) {
      if (supportFragmentManager.backStackEntryCount > 0) {
        supportFragmentManager.popBackStack()
        return@addCallback
      }
      /* Standing on the chat, back takes the app off the screen - that part has not changed. What
         changed is that the task survives it: finishAffinity() destroyed the conversation, so every
         return rebuilt it from nothing and his draft, his place in the thread and a half-finished
         edit went with it. The task now goes to the back instead, and the health screen is what he
         sees next time (PhoneHealthApp's return rule), with the conversation still alive underneath.
         The recents thumbnail is already covered (hideFromRecents), so nothing of the chat shows. */
      moveTaskToBack(true)
    }

    val notice = intent.getStringExtra(EXTRA_NOTICE)

    if (notice != null) {
      when (notice) {
        NOTICE_LINK_REVOKED -> showClosedChat()
        NOTICE_UNREACHABLE -> showUnreachable()
        NOTICE_REFUSED -> showRefused(intent.getStringExtra(EXTRA_NOTICE_DETAIL).orEmpty())
        NOTICE_SESSION_ENDED -> showSessionEnded()
        NOTICE_NOT_READY -> showNotReady(intent.getStringExtra(EXTRA_NOTICE_DETAIL).orEmpty())
        NOTICE_PASSWORD_REQUIRED -> showPasswordRequired()
        else -> showNotice()
      }
      return
    }

    val waiting = intent.getStringExtra(EXTRA_WAITING)
    val restored = savedInstanceState?.getBoolean(STATE_CONVERSATION) == true

    try {
      if (waiting != null && !restored) showWaiting(waiting) else build(savedInstanceState)
    } catch (t: Throwable) {
      /* their screen threw while it was being put together: this screen says so in words
         instead of the app closing on him */
      Log.e(TAG, "the conversation screen did not build", t)
      showNotice()
    }
  }

  override fun onSaveInstanceState(outState: Bundle) {
    super.onSaveInstanceState(outState)
    outState.putBoolean(STATE_CONVERSATION, showingConversation)
  }

  private fun build(savedInstanceState: Bundle?) {
    val container = FrameLayout(this)
    /* THE STRIP IS A STATE. The extra is still honoured for the screens that were opened while the
       phone knew it was offline, but the answer now comes from the outbox: a row waiting for the
       network says so on any screen, and a network that is back says nothing. */
    /* MEASURED, NOT CHANGED (Main, 2/1). chat.open rose from 95.5 to 149 ms between 1.4.2 and 167
       and this line is the one piece of synchronous work the open path gained in between: it reads a
       preference and asks the connectivity service before the first draw. The number decides whether
       it is the cause; nothing about the answer changes here, and the short-circuit above it stays
       exactly as it was. */
    val stripT0 = android.os.SystemClock.elapsedRealtime()
    val offline = intent.getBooleanExtra(EXTRA_OFFLINE, false) ||
      com.devicehealth.app.chat.OfflineStrip.on(this)
    Perf.note("chat.strip", android.os.SystemClock.elapsedRealtime() - stripT0, always = true)
    if (offline) {
      /* THE STRIP THAT SAYS WHY NOTHING IS LEAVING. Above the conversation, in its own row, so the
         messages the phone already has are drawn underneath it rather than replaced by a page that
         says the server cannot be reached. */
      val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
      column.addView(offlineBanner())
      column.addView(
        layoutInflater.inflate(R.layout.fragment_container, column, false),
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
      )
      container.addView(column, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    } else {
      container.addView(layoutInflater.inflate(R.layout.fragment_container, container, false))
    }
    root = container
    setContentView(container)

    hideFromRecents()

    /* a recreated activity gets its fragments back from the fragment manager; replacing again
       would put a second conversation on top of the restored one */
    if (savedInstanceState != null) {
      showingConversation = true
      return
    }

    val recipientId = intent.getStringExtra(EXTRA_RECIPIENT)
    val threadId = intent.getLongExtra(EXTRA_THREAD_ID, -1L)

    if (recipientId == null || threadId <= 0L) {
      /* no peer in the ported store (the bridge has not seeded the account). The conversation
         cannot be painted from nothing, and a notice is a dead end for him, so this screen says
         what happened in one sentence. The reason is logged. */
      Log.w(TAG, "no conversation to show yet: recipient=$recipientId thread=$threadId")
      showNotice()
      return
    }

    showConversation(recipientId, threadId)
  }

  /**
   * The conversation itself, in the container this screen already has - or in a new one when the
   * screen was showing the empty chat a moment ago.
   */
  private fun showConversation(recipientId: String, threadId: Long) {
    stopPolling()
    if (root?.findViewById<View>(R.id.fragment_container) == null) {
      /* the bar goes above the conversation, inside the same root, so it is on screen for as long as
         the key is unaccepted - not a notice that was shown once */
      val container = FrameLayout(this)
      val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
      unverifiedBarView = unverifiedBar()
      column.addView(unverifiedBarView, LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
      column.addView(layoutInflater.inflate(R.layout.fragment_container, column, false))
      container.addView(column)
      root = container
      cover = null
      setContentView(container)
      hideFromRecents()
    }

    showingConversation = true
    waitingTitle = null
    waitingBody = null
    /* OURS: the id this screen is drawing, and the intent it was opened with now agree. Everything
       that reads the intent later (onResume's read mark, the visible thread, a recreated activity)
       was getting -1 on a chat that was painted rather than opened. */
    drawnThreadId = threadId
    intent.putExtra(EXTRA_THREAD_ID, threadId)

    /* OURS: THE OPEN THAT WAS PAINTED, NOT OPENED.
     *
     * `onResume` has already run by the time a cold open knows which conversation it is drawing - the
     * route is resolved after the first resume - so it asked for the read mark with -1, and nothing
     * asked again for that open. Every cold open therefore ended with no read mark at all: the other
     * phone's second tick was never earned, and the only trace was a skipped call. The id is known
     * here, so the mark is asked for here too.
     *
     * `seen` is idempotent: the stored mark only moves forward, and the worker ignores an id it has
     * already marked. It is only asked for when the screen is in front of him, because a paint that
     * lands in the background is not a read. */
    if (screenResumed) {
      try {
        com.devicehealth.app.chat.ReadMarks.seen(this, threadId)
      } catch (t: Throwable) {
        Log.w(TAG, "the read mark was not sent after the conversation was painted", t)
      }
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

    refreshUnverifiedBar()
    startSync(threadId)
  }

  /**
   * OURS: the other phone's key moved and nobody has answered.
   *
   * This is the visible half of the audit's second point. The dialog alone was one-shot: a person
   * who dismissed it once had a phone sealed to a key it never accepted, with nothing on any screen
   * saying so. The bar is drawn whenever a key is waiting, it opens the same dialog, and it goes
   * away only when the key is accepted (the screen is rebuilt then) or the published key comes back
   * to the one this phone holds.
   */
  private fun unverifiedBar(): View {
    return TextView(this).apply {
      setBackgroundColor(getColor(R.color.native_dash_error))
      setTextColor(getColor(R.color.native_on_accent))
      text = getString(R.string.chat_peer_key_unverified_bar)
      textSize = 13f
      setPadding(dp(16), dp(10), dp(16), dp(10))
      visibility = View.GONE
      setOnClickListener {
        val key = com.devicehealth.app.chat.KeyCarrier.pendingKey(applicationContext)
        if (key.isNotEmpty()) askChangedKey(key)
      }
    }
  }

  /** Shown or hidden from what the carrier holds, so it survives a trip to the account screen. */
  private fun refreshUnverifiedBar() {
    val bar = unverifiedBarView ?: return
    val pending = try {
      com.devicehealth.app.chat.KeyCarrier.pendingKey(applicationContext)
    } catch (t: Throwable) {
      ""
    }
    bar.visibility = if (pending.isEmpty()) View.GONE else View.VISIBLE
  }

  /**
   * The conversation's own sync, for as long as this screen is in front.
   *
   * `repeatOnLifecycle(STARTED)` is the whole of the lifecycle handling: the loop is cancelled when
   * the chat goes to the background and started again when it comes back, so no timer outlives the
   * screen and nothing has to be cancelled by hand on the way out.
   */
  /**
   * OURS: the other phone has published no key - say it now, not when the first photo fails.
   *
   * Every file this app sends needs the other phone's public half, and nothing else in the app asks
   * whether it is there: a picture was picked, edited, confirmed, uploaded, and only then answered
   * "the other phone is not linked yet". One check when the chat opens, once per launch, and only
   * when the key really is missing - a chat with no key still opens, it just says why files will
   * not go until the other phone publishes.
   */
  private fun warnIfPeerKeyMissing() {
    if (!peerKeyWarned.compareAndSet(false, true)) return
    Thread({
      val api = com.devicehealth.app.net.HttpWorkerApi.forApp(applicationContext)
      /* The worker answers two different nothings and the app used to show one sentence for both.
         `/api/keys` sends `pub: null` with no `id` when this account is not paired at all, and
         `pub: null` with the peer's `id` when it is paired and the other phone simply has not
         published its key yet. `paired` from `/api/me` is the same answer said plainly, so ask that
         instead of reading a null. */
      var paired = true
      var pub: String? = null
      try {
        // main-thread-ok: this runs on the thread started just above, never on the caller's
        paired = kotlinx.coroutines.runBlocking { api.me() }.paired
      } catch (t: Throwable) {
        com.devicehealth.app.Trace.mark("peer.key.me-failed")
      }
      try {
        // main-thread-ok: as above, this thread, never the UI
        pub = kotlinx.coroutines.runBlocking { api.peerPublic() }
      } catch (t: Throwable) {
        com.devicehealth.app.Trace.mark("peer.key.call-failed")
        /* a session that ended reads the same as a key that was never published, and the row says
           which one it was */
        val why = if (t is com.devicehealth.app.net.WorkerException.Unauthorized) "unauthorized" else "call-failed"
        try {
          // main-thread-ok: inside the thread this function started, never the UI
          kotlinx.coroutines.runBlocking {
            api.diagClient("pair", why, org.json.JSONObject().put("paired", paired))
          }
        } catch (e: Throwable) {
          /* best effort */
        }
        return@Thread
      }
      /* OURS: the question is not "is there a key" but "is it the same key".

         A phone that has been in use has an identity of its own, so it answered "present" for ever
         and never asked for the other phone's key - and the two keys stayed different while every
         picture, the profile picture and every sealed body refused to open here (his report,
         251107551). Comparing the published halves is the only way to see it from this side. */
      /* OURS: two accounts hold two identities, so "is my key the peer's key?" answered "different"
         for every pair - and the chat refused to open on `pair mismatch` while the server said the
         link was active and both published halves were valid points (21:04:59 diag row:
         `{"paired":true,"differ":true}`). What is worth noticing is a *changed* peer key: the one
         published now against the one this phone last accepted. Two identities are normal; one that
         moved is a thing to show, not a door to close. */
      val peerKeyState = com.devicehealth.app.chat.KeyCarrier.peerKeyState(applicationContext, pub)
      val differ = peerKeyState == com.devicehealth.app.chat.KeyCarrier.PeerKeyState.CHANGED
      val state = when {
        differ -> "key-changed"
        !pub.isNullOrEmpty() -> "present"
        !paired -> "unpaired"
        else -> "paired-no-key"
      }
      /* one row in the worker's diag table: a failure that stops a send never reaches the upload
         path, so without this the only trace of it is a sentence on his screen */
      try {
        // main-thread-ok: inside the thread this function started, never the UI
        kotlinx.coroutines.runBlocking {
          api.diagClient("pair", state, org.json.JSONObject().put("paired", paired).put("differ", differ))
        }
      } catch (t: Throwable) {
        /* best effort */
      }
      if (state == "key-changed") {
        /* non-null on this branch: the state is only chosen when the published half is not empty */
        val peerPub = pub ?: ""
        /* every open, until it is answered: a notice that can be dismissed for good is how a phone
           ends up sealed to a key its owner refused. The chat still opens - a changed key is shown,
           not a door to close - and the account screen's key row is the second way back here. */
        runOnUiThread { askChangedKey(peerPub) }
      }
      /* OURS: this phone's own key has to be up for the other side to take it.

         The wrap happened only after a sign-in, and a phone that was already signed in before the
         escrow existed never had one - so the account had no blob on the worker, and the other side
         typed a correct password into an empty space and was told it was wrong (his report,
         251120431). The blob this phone made earlier is put up here without the password; when it
         never made one, the password is the only thing that can, and it is asked for once. */
      /* OURS: this used to branch on "no-blob" and ask for the account's password. The key is not
         carried by a password any more (KeyCarrier's header): it is carried by the 24 words, so
         `ensureUploaded` cannot answer "no-blob" at all and the branch could never run. What it can
         answer is that there is no code to carry the key - and that is said on the recovery screen,
         which is where a code is made. */
      val upload = com.devicehealth.app.chat.KeyCarrier.ensureUploaded(applicationContext)
      if (upload == "no-code" || upload == "no-account" || upload == "no-identity") {
        com.devicehealth.app.Trace.mark("carrier.upload." + upload)
      }
      if (state == "present") return@Thread
      val text = if (state == "unpaired") R.string.chat_peer_unlinked else R.string.chat_peer_key_missing
      runOnUiThread {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show()
      }
    }, "peer-key-check").start()
  }

  /**
   * The other phone's key moved: the shared dialog puts the safety number in front of the person and
   * lets them accept it. Every open, until it is answered - a notice that can be dismissed for good
   * is how a phone ends up sealed to a key its owner refused.
   */
  private fun askChangedKey(peerPub: String) {
    com.devicehealth.app.KeyNotice.showChangedKey(this, peerPub,
      com.devicehealth.app.KeyNotice.Accepted {
        /* every row, the header picture and the media that would not open were sealed to the old
           key, so the screen is rebuilt and its sync derives again */
        recreate()
      })
  }

  /**
   * OURS: this phone's key was never wrapped, so ask for the account's own password once.
   *
   * The password is the one secret the app does not keep; without it nothing can be wrapped, and
   * without a wrapped key the other phone has nothing to take. It is typed into the dialog, used for
   * that one call, and emptied. Asked once per launch, and only when the worker holds no blob.
   */
  private fun startSync(threadId: Long) {
    /* OURS: the other phone can only derive the conversation key if this one has published its
       public half. Only the deleted page ever did, so a phone that never opened it left the worker
       with no key at all - and every sealed message and file failed with "the key is not ready". */
    try {
      com.devicehealth.app.chat.KeyPublish.ensure(applicationContext)
      warnIfPeerKeyMissing()
    } catch (t: Throwable) {
      Log.w(TAG, "the public key was not published", t)
    }

    try {
      lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.STARTED) {
          /* OURS: the pass reads the thread over HTTP and writes rows into their database. On the
             main dispatcher that is a frozen screen - one stalled request held the UI for four and
             a half minutes (the stall report on the worker, 15:12). It belongs on IO. */
          kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            /* PRESENCE FOLLOWS THE SCREEN, NOT THE CLOCK (30/12). Started means the conversation is
               on screen in front of him; the moment it is not - another screen, the home button, the
               app in the background - this block is cancelled and the `finally` says so. The off
               signal is sent NonCancellable, because a cancelled coroutine would drop it. */
            com.devicehealth.app.chat.ChatSync.presenceOn(applicationContext)
            try {
              com.devicehealth.app.chat.ChatSync.loop(applicationContext, threadId)
            } finally {
              com.devicehealth.app.chat.ChatSync.presenceOff(applicationContext)
            }
          }
        }
      }
    } catch (t: Throwable) {
      /* a chat that cannot sync still opens: the messages that are here stay here */
      Log.w(TAG, "the message sync did not start", t)
    }
  }

  /**
   * The chat with nobody on the other end yet.
   *
   * Everything on it is native: the two pairing buttons open the same dialogs the dashboard opens,
   * the composer is switched off rather than throwing an error when he taps it, the menu at the top
   * opens the app's own settings, and one row under it - «الحساب», the same name the chat's settings
   * use - opens the account screen, without a WebView anywhere on the way. That last part is the
   * whole point: he reaches his account from the chat screen, and nothing he taps lands back on the
   * page.
   */
  private fun showWaiting(peerState: String) {
    startPolling()
    val container = FrameLayout(this)
    root = container
    container.addView(waitingPage(peerState))
    setContentView(container)
    hideFromRecents()
  }

  private fun waitingPage(peerState: String): View {
    val bg = getColor(R.color.native_dash_bg)
    val card = getColor(R.color.native_dash_card)
    val textColor = getColor(R.color.native_dash_text)
    val subColor = getColor(R.color.native_dash_sub)
    val field = getColor(R.color.native_dash_field)
    val border = getColor(R.color.native_dash_border)
    val error = getColor(R.color.native_dash_error)
    val accent = getColor(R.color.native_accent)
    val onAccent = getColor(R.color.native_on_accent)

    val page = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setBackgroundColor(bg)
      setPaddingRelative(dp(20), dp(16), dp(20), dp(16))
    }

    page.addView(menuRow(textColor))

    /* «الحساب», the same row the chat's settings carry and under the same name. The chat with
       nobody on the other end is still the chat he opens, so the way into his account cannot depend
       on a conversation existing - and it is one row, not a second dashboard button, and no page in
       the path (his decision, 225459419). */
    if (NativeDash.ENABLED) {
      page.addView(accountRow(textColor, subColor, card, border), gap(6))
    }

    page.addView(View(this), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

    waitingTitle = TextView(this).apply {
      setText(if (peerState == Identity.PEER_NOT_LINKED) R.string.native_chat_waiting_title else R.string.native_chat_empty_title)
      textSize = 18f
      setTextColor(textColor)
      gravity = Gravity.CENTER
    }
    page.addView(waitingTitle)

    waitingBody = TextView(this).apply {
      setText(if (peerState == Identity.PEER_NOT_LINKED) R.string.native_chat_waiting_body else R.string.native_chat_empty_body)
      textSize = 14f
      setTextColor(subColor)
      gravity = Gravity.CENTER
      setPaddingRelative(0, dp(10), 0, dp(24))
    }
    page.addView(waitingBody)

    /* ONE of the two ways to pair, and which one is the server's answer, not this screen's guess: an
       invite code is the owner's (/api/peer/invite answers owner_only to every other account), and a
       code is entered by the account that was invited (a code carries a pairing, never an ownership).
       Both buttons used to be drawn for both roles, so one of them always failed: the owner's "enter
       code" could only answer self_invite, and the other phone's "invite" could only answer
       owner_only. The role comes from /api/me, asked once off the main thread; until it answers (a
       phone with no network) both stay, because either might be the right one. */
    if (NativeDash.ENABLED) {
      val token = NativeProfile.token(this)
      val colors = NativeDashSections.Colors(card, textColor, subColor, border, error, accent, field)
      val ways = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
      page.addView(ways)

      val invite = button(R.string.native_inv_invite, accent, onAccent) {
        NativeDashSections.showInvite(this@ConversationHostActivity, colors, token) { repaint() }
      }

      val enter = button(R.string.native_inv_enter, field, accent) {
        NativeDashSections.showEnterCode(this@ConversationHostActivity, colors, token) { repaint() }
      }

      fun showTheOneWay(owner: Boolean?) {
        ways.removeAllViews()
        if (owner == null) {
          ways.addView(invite, gap(10))
          ways.addView(enter, gap(10))
          return
        }
        ways.addView(if (owner) invite else enter, gap(10))
      }

      showTheOneWay(null)
      Thread {
        val me = try { NativeProfile.me(token) } catch (t: Throwable) { null }
        val user = if (me != null && me.kind == NativeProfile.OK && me.json != null) {
          me.json.optJSONObject("user")
        } else {
          null
        }
        val owner: Boolean? = user?.optBoolean("isOwner")
        runOnUiThread { showTheOneWay(owner) }
      }.start()
    }

    page.addView(View(this), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

    page.addView(composerRow(field, subColor))

    return page
  }

  /** The app's settings: native, and no page in the path. */
  private fun menuRow(textColor: Int): View {
    val head = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
    }

    head.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))

    head.addView(TextView(this).apply {
      text = "\u22ee"
      textSize = 22f
      setTextColor(textColor)
      gravity = Gravity.CENTER
      setPaddingRelative(dp(14), dp(4), dp(6), dp(10))
      contentDescription = getString(R.string.native_chat_settings)
      setOnClickListener { NativeSettings.startIfEnabled(this@ConversationHostActivity) }
    })

    return head
  }

  /**
   * One row, «الحساب», drawn like the settings screen's rows: the small icon, the name, a chevron.
   * It opens the account screen itself, and the screen closes itself when it is not the owner's.
   */
  private fun accountRow(textColor: Int, subColor: Int, card: Int, border: Int): View {
    val row = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPaddingRelative(dp(16), dp(12), dp(16), dp(12))
      background = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(14).toFloat()
        setColor(card)
        setStroke(dp(1), border)
      }
      setOnClickListener { NativeOwnerDashActivity.open(this@ConversationHostActivity) }
    }

    row.addView(ImageView(this).apply {
      setImageResource(R.drawable.symbol_person_circle_24)
      setColorFilter(subColor)
      layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(12) }
    })

    row.addView(TextView(this).apply {
      setText(R.string.native_dash_title)
      textSize = 15f
      setTextColor(textColor)
    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

    row.addView(TextView(this).apply {
      text = "\u2039"
      textSize = 20f
      setTextColor(subColor)
      setPaddingRelative(dp(8), 0, 0, 0)
    })

    return row
  }

  /**
   * What every failure screen carries under its sentence: the code he can read out, and the button
   * that puts the whole failure on the clipboard in one paste. One helper, so a failure screen
   * added later cannot quietly leave them out - every failure is diagnosed the same way.
   *
   * [what] is the failure itself: the step for a chat that is not ready, a plain name for the
   * screens that have no step to name.
   */
  private fun diagLines(page: LinearLayout, what: String, accent: Int) {
    page.addView(TextView(this).apply {
      setText(getString(R.string.native_chat_code, Diag.code(what)))
      textSize = 13f
      setTextColor(getColor(R.color.native_dash_sub))
      gravity = Gravity.CENTER
    }, gap(14))

    /* the commit, on the screen: a failure that names no build cannot be told apart from the same
       failure on the build before it */
    page.addView(TextView(this).apply {
      setText(getString(R.string.native_chat_build, Diag.build()))
      textSize = 12f
      setTextColor(getColor(R.color.native_dash_sub))
      gravity = Gravity.CENTER
    }, gap(4))

    page.addView(button(R.string.native_chat_copy_details, getColor(R.color.native_dash_bg), accent) {
      val copied = Diag.copy(this, Diag.details(this, what))
      Toast.makeText(this, if (copied) R.string.native_chat_copied else R.string.native_chat_copy_failed, Toast.LENGTH_SHORT).show()
    }, gap(6))
  }

  private fun button(label: Int, fill: Int, labelColor: Int, onClick: () -> Unit): Button {
    return Button(this).apply {
      setText(label)
      setTextColor(labelColor)
      backgroundTintList = ColorStateList.valueOf(fill)
      setOnClickListener { onClick() }
    }
  }

  /**
   * The composer, switched off. It is not a message that a send failed: the field cannot be typed
   * in and the button does not answer until there is somebody to send to.
   */
  private fun composerRow(field: Int, subColor: Int): View {
    val row = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
    }

    row.addView(EditText(this).apply {
      isEnabled = false
      isFocusable = false
      hint = getString(R.string.native_chat_send_locked)
      textSize = 14f
      setTextColor(subColor)
      setHintTextColor(subColor)
      setBackgroundColor(field)
      setPaddingRelative(dp(14), dp(12), dp(14), dp(12))
    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

    row.addView(ImageButton(this).apply {
      setImageResource(R.drawable.ic_send_24)
      isEnabled = false
      alpha = 0.35f
      contentDescription = getString(R.string.native_chat_send)
    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
      marginStart = dp(10)
    })

    return row
  }

  /**
   * The chat asks the server and the store once more, in the background, and paints whatever the
   * answer is now: the conversation when the pairing went through, the same empty chat when it did
   * not. This is the whole of "it updates by itself" - no reopening, no restart, no page.
   */
  /**
   * The waiting chat asks again by itself, every few seconds, until the pairing lands.
   *
   * The screen says the chat opens by itself the moment the other phone links, and it only re-read
   * the identity when *this* phone pressed invite or accept: the other phone linking changed
   * nothing here, so the sentence was a promise the screen did not keep. This is the timer that
   * keeps it, and it stops the moment the conversation is on screen.
   */
  private val poll = Handler(Looper.getMainLooper())

  private val pollAgain = object : Runnable {
    override fun run() {
      if (!polling) return
      repaint()
      poll.postDelayed(this, PAIRING_POLL_MS)
    }
  }

  private fun startPolling() {
    if (polling) return
    polling = true
    poll.removeCallbacks(pollAgain)
    poll.postDelayed(pollAgain, PAIRING_POLL_MS)
  }

  private fun stopPolling() {
    polling = false
    poll.removeCallbacks(pollAgain)
  }

  private fun repaint() {
    retry?.isEnabled = false

    /* OURS: THE RETRY BUTTON FLUSHES THE QUEUE AND READS THE STORE, IT DOES NOT RE-ASK THE SERVER.
       On this page the only control used to run `route()` again - a call to the server - so with no
       connection it could only ever fail, and the sentence he was looking at said "check the
       connection and try again" while trying again was impossible. Signal's shape: the queue is the
       state, so the button pushes it and the screen is rebuilt from what the phone holds. The server
       is asked again only when there is no thread on the phone at all. */
    try {
      com.devicehealth.app.net.NetWatch.flush(applicationContext)
    } catch (t: Throwable) {
      Log.w(TAG, "the outbox could not be flushed from the retry button", t)
    }
    val local = org.thoughtcrime.securesms.bridge.ChatEntry.mostRecentThread(applicationContext)
    if (local != null) {
      com.devicehealth.app.Trace.mark("chat.retry.local")
      startActivity(intent(this, local.first, local.second))
      finish()
      return
    }
    com.devicehealth.app.Trace.mark("chat.retry.no-thread")

    Thread {
      val route = try {
        org.thoughtcrime.securesms.bridge.ChatEntry.route(applicationContext)
      } catch (t: Throwable) {
        Log.w(TAG, "the chat could not re-read the identity", t)
        Route.Unreachable
      }

      runOnUiThread { paint(route) }
    }.start()
  }

  private fun paint(route: Route) {
    when (route) {
      is Route.Conversation -> {
        retry = null
        showConversation(route.recipientId, route.threadId)
      }

      is Route.Waiting -> {
        retry = null
        if (waitingTitle == null) showWaiting(route.peerState) else updateWaiting(route.peerState)
      }

      Route.Revoked -> {
        retry = null
        showClosedChat()
      }

      /* the screen it was already showing, rebuilt with the button switched on again */
      Route.Unreachable -> showUnreachable()

      /* the worker answered and this app has no way on: the status and the code on the screen */
      is Route.Refused -> {
        retry = null
        showRefused(route.status.toString() + " " + route.code)
      }

      /* the link is fine, this install is not: the step that stopped, and the same question again */
      is Route.NotReady -> {
        retry = null
        showNotReady(route.step)
      }

      /* 401: the session is gone, and the sign-in is the way on */
      Route.SessionEnded -> {
        retry = null
        showSessionEnded()
      }

      /* the account exists and owes its password: the screen that asks for it */
      Route.PasswordRequired -> {
        retry = null
        showPasswordRequired()
      }
    }
  }

  private fun updateWaiting(peerState: String) {
    val waiting = peerState == Identity.PEER_NOT_LINKED
    waitingTitle?.setText(if (waiting) R.string.native_chat_waiting_title else R.string.native_chat_empty_title)
    waitingBody?.setText(if (waiting) R.string.native_chat_waiting_body else R.string.native_chat_empty_body)
  }

  private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

  private fun gap(vertical: Int): LinearLayout.LayoutParams {
    return LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
      topMargin = dp(vertical)
    }
  }

  override fun onDestroy() {
    stopPolling()
    alive = false
    super.onDestroy()
  }

  /**
   * The chat is already on the screen and something asked for it again (the door, the retry button).
   * The intent is taken so a different conversation is still honoured, but the conversation that is
   * showing is NOT rebuilt: its fragment holds his draft, his scroll position and the settings sheet
   * he left open, and rebuilding is what threw all of it away.
   */
  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    val previous = this.intent
    setIntent(intent)
    val sameRecipient = previous?.getStringExtra(EXTRA_RECIPIENT) == intent.getStringExtra(EXTRA_RECIPIENT)
    val sameThread = previous?.getLongExtra(EXTRA_THREAD_ID, -1L) == intent.getLongExtra(EXTRA_THREAD_ID, -1L)
    if (!sameRecipient || !sameThread) {
      showingConversation = false
      build(null)
    }
  }

  override fun onResume() {
    Perf.end("chat.open")
    super.onResume()
    screenResumed = true
    Recents.show(this)
    /* OURS: the conversation is open, so the other phone's second tick is earned here - the one
       moment this app shows a chat. It runs off the main thread and only moves forward. */
    val intentThreadId = intent.getLongExtra(EXTRA_THREAD_ID, -1L)
    val openThreadId = com.devicehealth.app.chat.readThreadId(drawnThreadId, intentThreadId)
    /* OURS: WHAT WAS LOOKED UP, not only what came of it. A `read.seen thread=-1` on its own says the
       mark was skipped and nothing about why - the screen's own id and the intent's are the two
       answers this line had to choose between, and on a cold open both of them are -1 until the
       conversation is painted. */
    com.devicehealth.app.Trace.mark(
      "read.thread drawn=" + drawnThreadId + " intent=" + intentThreadId + " -> " + openThreadId
    )
    try {
      com.devicehealth.app.chat.ReadMarks.seen(this, openThreadId)
    } catch (t: Throwable) {
      Log.w(TAG, "the read mark was not sent", t)
    }
    try { theme.onResume(this) } catch (t: Throwable) { Log.w(TAG, "the conversation theme did not resume", t) }
    cover?.visibility = View.GONE
    /* the chat is the thing he is looking at: no notification for the message on the screen, and
       the one already posted goes when the chat opens - the same two things MainActivity does for
       the page's own chat */
    try {
      WatchService.appVisible = true
      WatchService.chatOpen = true
      /* the id, not just the fact: this is the half the notification layer reads, and it is set
         before anything below can fail */
      WatchService.chatThreadId = openThreadId
    } catch (t: Throwable) {
      Log.w(TAG, "the chat could not mark itself as open", t)
    }
    /* OURS, and the half of the sentence above that was only a comment until now.

       `WatchService.chatOpen` is the page's flag and the notification layer never reads it. The layer
       reads `setVisibleThread`, which is how it knows which conversation is on screen: with it set, a
       message in this thread is not notified (the notifier plays the in-chat sound instead), and the
       notification already posted for the thread is cancelled once the rows are marked read.

       Marking read is the other half. Nothing in this app ever set READ=1 on an incoming row, so the
       notification's own state never emptied: the notification stayed after the chat was opened, and
       the unread count behind it never went down. It is done off the main thread - it is a write, and
       the notifier reads the whole thread after it. */
    if (openThreadId > 0L) {
      try {
        org.thoughtcrime.securesms.dependencies.AppDependencies.messageNotifier.setVisibleThread(
          org.thoughtcrime.securesms.notifications.v2.ConversationId.forConversation(openThreadId)
        )
      } catch (t: Throwable) {
        Log.w(TAG, "the notification layer was not told which chat is open", t)
      }
      try {
        org.signal.core.util.concurrent.SignalExecutors.BOUNDED.execute {
          try {
            org.thoughtcrime.securesms.database.SignalDatabase.messages.setMessagesReadSince(openThreadId, 0L)
            org.thoughtcrime.securesms.dependencies.AppDependencies.messageNotifier.updateNotification(
              applicationContext,
              org.thoughtcrime.securesms.notifications.v2.ConversationId.forConversation(openThreadId)
            )
          } catch (t: Throwable) {
            Log.w(TAG, "the thread could not be marked read", t)
          }
        }
      } catch (t: Throwable) {
        Log.w(TAG, "the read mark was not scheduled", t)
      }
    }
  }

  override fun onPause() {
    super.onPause()
    screenResumed = false
    Recents.hide(this)
    /* the snapshot the system keeps is taken after this, so the cover is already over the chat */
    cover?.visibility = View.VISIBLE
    try { WatchService.chatOpen = false } catch (t: Throwable) {}
    try { WatchService.chatThreadId = 0L } catch (t: Throwable) {}
    try { WatchService.appVisible = false } catch (t: Throwable) {}
    /* the chat is no longer on screen, so a message that arrives from now on is notified again */
    try {
      org.thoughtcrime.securesms.dependencies.AppDependencies.messageNotifier.clearVisibleThread()
    } catch (t: Throwable) {
      Log.w(TAG, "the notification layer still thinks the chat is open", t)
    }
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
   * The worker did not answer: one sentence, one button, and the same native screen.
   *
   * Not the page - a tap inside the app that lands on the WebView because a request timed out is
   * exactly what he asked us to stop. The button asks the same question again, and whatever the
   * answer is now decides what the screen becomes.
   */
  /** The no-connection strip: one line, the same words in both languages the app already speaks. */
  private fun offlineBanner(): View {
    val accent = getColor(R.color.native_accent)
    return TextView(this).apply {
      setText(R.string.native_chat_no_connection)
      textSize = 14f
      setTextColor(accent)
      gravity = Gravity.CENTER
      setBackgroundColor(getColor(R.color.native_dash_bg))
      setPaddingRelative(dp(12), dp(10), dp(12), dp(10))
      com.devicehealth.app.Trace.mark("chat.offline.banner")
    }
  }

  private fun showUnreachable() {
    val bg = getColor(R.color.native_dash_bg)
    val textColor = getColor(R.color.native_dash_text)
    val accent = getColor(R.color.native_accent)
    val onAccent = getColor(R.color.native_on_accent)

    val page = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER
      setBackgroundColor(bg)
      setPaddingRelative(dp(28), dp(28), dp(28), dp(28))
    }

    page.addView(TextView(this).apply {
      setText(R.string.native_chat_unreachable_body)
      textSize = 16f
      setTextColor(textColor)
      gravity = Gravity.CENTER
    })

    val again = button(R.string.native_chat_retry, accent, onAccent) { repaint() }
    retry = again
    page.addView(again, gap(18))
    diagLines(page, "unreachable", accent)

    val container = FrameLayout(this)
    root = container
    waitingTitle = null
    waitingBody = null
    container.addView(page)
    setContentView(container)
    hideFromRecents()
  }

  /**
   * The bridge account exists and nothing links it yet: only that account's own password proves it
   * (`identity_proof_invalid`). One field, one button, and the same POST with the password in it,
   * which is the call that writes the link. A wrong password comes back as the same answer, so the
   * field says so and stays open; a right one paints the conversation in place.
   */
  private fun showPasswordRequired() {
    val bg = getColor(R.color.native_dash_bg)
    val textColor = getColor(R.color.native_dash_text)
    val subColor = getColor(R.color.native_dash_sub)
    val field = getColor(R.color.native_dash_field)
    val error = getColor(R.color.native_dash_error)
    val accent = getColor(R.color.native_accent)
    val onAccent = getColor(R.color.native_on_accent)

    val page = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER
      setBackgroundColor(bg)
      setPaddingRelative(dp(28), dp(28), dp(28), dp(28))
    }

    page.addView(TextView(this).apply {
      setText(R.string.native_chat_password_title)
      textSize = 20f
      setTextColor(textColor)
      gravity = Gravity.CENTER
    })

    page.addView(TextView(this).apply {
      setText(R.string.native_chat_password_body)
      textSize = 15f
      setTextColor(subColor)
      gravity = Gravity.CENTER
    }, gap(10))

    val input = EditText(this).apply {
      setSingleLine(true)
      inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
      setTextColor(textColor)
      setBackgroundColor(field)
      setPaddingRelative(dp(12), dp(10), dp(12), dp(10))
      hint = getString(R.string.native_chat_password_label)
    }
    page.addView(input, gap(14))

    val wrong = TextView(this).apply {
      setText(R.string.native_chat_password_wrong)
      textSize = 13f
      setTextColor(error)
      gravity = Gravity.CENTER
      visibility = View.GONE
    }
    page.addView(wrong, gap(10))

    val send = button(R.string.native_chat_password_ok, accent, onAccent) {}
    send.setOnClickListener {
      val typed = input.text.toString()
      if (typed.isEmpty()) return@setOnClickListener
      input.setText("")
      send.isEnabled = false
      wrong.visibility = View.GONE
      Thread {
        /* main-thread-ok: this is a worker thread; the call parks it, never the frame */
        val answer = try {
          kotlinx.coroutines.runBlocking {
            org.thoughtcrime.securesms.bridge.BridgeIdentityFlow.relink(applicationContext, typed)
          }
        } catch (t: Throwable) {
          Log.w(TAG, "the password could not be sent", t)
          Identity.Failed("password")
        }
        runOnUiThread {
          send.isEnabled = true
          if (answer is Identity.PasswordRequired) {
            wrong.visibility = View.VISIBLE
            return@runOnUiThread
          }
          repaint()
        }
      }.start()
    }
    page.addView(send, gap(18))
    diagLines(page, "password", accent)

    val container = FrameLayout(this)
    root = container
    waitingTitle = null
    waitingBody = null
    retry = null
    container.addView(page)
    setContentView(container)
    hideFromRecents()
  }

  /**
   * The chat is not ready yet, and the reason is a step this app can name: keys that were not
   * registered, a store holding another account. One sentence, the step, and the same question
   * again - this is the one case where asking twice is the right button.
   */
  private fun showNotReady(step: String) {
    val bg = getColor(R.color.native_dash_bg)
    val textColor = getColor(R.color.native_dash_text)
    val accent = getColor(R.color.native_accent)
    val onAccent = getColor(R.color.native_on_accent)

    val page = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER
      setBackgroundColor(bg)
      setPaddingRelative(dp(28), dp(28), dp(28), dp(28))
    }

    page.addView(TextView(this).apply {
      setText(R.string.native_chat_not_ready_title)
      textSize = 20f
      setTextColor(textColor)
      gravity = Gravity.CENTER
    })

    page.addView(TextView(this).apply {
      /* OURS: the setup failure is the one a new install sees first, and "(setup)" read like a
         crash. It says what is happening in plain words instead; the other steps keep the sentence
         that names them, because there the step is the useful part. */
      setText(
        if (step.startsWith("setup")) getString(R.string.native_chat_not_ready_setup)
        else getString(R.string.native_chat_not_ready_body, step)
      )
      textSize = 16f
      setTextColor(textColor)
      gravity = Gravity.CENTER
    }, gap(10))

    val again = button(R.string.native_chat_retry, accent, onAccent) {
      try { org.thoughtcrime.securesms.bridge.ChatEntry.open(this) } catch (t: Throwable) {
        Log.w(TAG, "the chat entry could not be asked again", t)
      }
      finish()
    }
    retry = again
    page.addView(again, gap(18))

    /* A store holding another account is the one step with no way forward from here: asking again
       answers the same thing, because the store IS the answer. The only honest way on is the
       person's own decision to sign this phone out - which is the wipe that clears the account the
       store is holding - and then sign in as the account this phone runs as. */
    if (step == "store") {
      val out = button(
        R.string.native_dash_signout_row,
        getColor(R.color.native_dash_field),
        getColor(R.color.native_dash_error)
      ) {}
      out.setOnClickListener {
        out.isEnabled = false
        Thread {
          /* main-thread-ok: this is a worker thread; the sign-out call parks it, never the frame */
          val why = try {
            NativeSignOut.now(applicationContext)
          } catch (t: Throwable) {
            Log.w(TAG, "the sign-out did not finish", t)
            t.javaClass.simpleName
          }
          runOnUiThread {
            out.isEnabled = true
            if (why != null) {
              Toast.makeText(this, getString(R.string.native_dash_signout_server, why), Toast.LENGTH_LONG).show()
            }
            finishAffinity()
          }
        }.start()
      }
      page.addView(out, gap(10))
    }

    diagLines(page, step, accent)

    val container = FrameLayout(this)
    root = container
    waitingTitle = null
    waitingBody = null
    container.addView(page)
    setContentView(container)
    hideFromRecents()
  }

  /**
   * The session is gone: expired, signed out, or revoked on the server. One sentence and the sign-in.
   *
   * The distinction matters to him: "Cannot reach the server" means the connection, and this means
   * the account. Showing the wrong one sends him to the wrong place - he checks his network when the
   * answer was to sign in again.
   */
  private fun showSessionEnded() {
    val bg = getColor(R.color.native_dash_bg)
    val textColor = getColor(R.color.native_dash_text)
    val accent = getColor(R.color.native_accent)
    val onAccent = getColor(R.color.native_on_accent)

    val page = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER
      setBackgroundColor(bg)
      setPaddingRelative(dp(28), dp(28), dp(28), dp(28))
    }

    page.addView(TextView(this).apply {
      setText(R.string.native_chat_session_ended_title)
      textSize = 20f
      setTextColor(textColor)
      gravity = Gravity.CENTER
    })

    page.addView(TextView(this).apply {
      setText(R.string.native_chat_session_ended_body)
      textSize = 16f
      setTextColor(textColor)
      gravity = Gravity.CENTER
    }, gap(10))

    val signIn = button(R.string.native_chat_sign_in, accent, onAccent) {
      /* the app's own sign-in screen, and this screen steps out of its way: a sign-in that lands
         behind a dead chat is a screen that looks like it did nothing */
      try { NativeLogin.startIfEnabled(this) } catch (t: Throwable) {
        Log.w(TAG, "the sign-in screen did not open", t)
      }
      finish()
    }
    page.addView(signIn, gap(18))
    diagLines(page, "session ended", accent)

    val container = FrameLayout(this)
    root = container
    waitingTitle = null
    waitingBody = null
    retry = null
    container.addView(page)
    setContentView(container)
    hideFromRecents()
  }

  /**
   * The worker answered and this app has no way on: the status and the code, and the one path that
   * still works.
   *
   * Not "cannot reach the server": that sentence was shown for a 403 the worker sent on purpose, and
   * it sent him looking at his connection while the real answer was in the body. The numbers are on
   * the screen so the next report can say which answer it was without a logcat.
   */
  private fun showRefused(detail: String) {
    val bg = getColor(R.color.native_dash_bg)
    val textColor = getColor(R.color.native_dash_text)
    val accent = getColor(R.color.native_accent)
    val onAccent = getColor(R.color.native_on_accent)

    val page = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER
      setBackgroundColor(bg)
      setPaddingRelative(dp(28), dp(28), dp(28), dp(28))
    }

    page.addView(TextView(this).apply {
      setText(getString(R.string.native_chat_refused_body, detail))
      textSize = 16f
      setTextColor(textColor)
      gravity = Gravity.CENTER
    })

    /* the way on is another attempt at the same route: it is what carries on when the reason was
       a server that had not answered yet. The page is not offered anywhere any more. */
    val open = button(R.string.native_chat_try_again, accent, onAccent) {
      try { org.thoughtcrime.securesms.bridge.ChatEntry.open(this) } catch (t: Throwable) {
        Log.w(TAG, "the chat could not be asked again", t)
      }
      finish()
    }
    page.addView(open, gap(18))

    val container = FrameLayout(this)
    root = container
    waitingTitle = null
    waitingBody = null
    retry = null
    container.addView(page)
    setContentView(container)
    hideFromRecents()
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
    val relink = if (arabic) "اربط من جديد" else "Link it again"
    val relinkNote = if (arabic) {
      "الربط بيتفتح تاني على نفس الحساب اللي كان مربوط، بنفس المفاتيح ونفس المحادثة. مفيش حاجة بتتنسى."
    } else {
      "The link reopens on the same account it named, with the same keys and the same conversation. Nothing is lost."
    }

    val layout = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER
      setPaddingRelative(48, 48, 48, 48)
    }

    layout.addView(TextView(this).apply {
      text = title
      textSize = 18f
      gravity = Gravity.CENTER
    })

    layout.addView(TextView(this).apply {
      text = body
      gravity = Gravity.CENTER
      setPaddingRelative(0, 24, 0, 24)
    })

    /* The way on, and it is the server's own: POST /v1/identity/session with no password reopens the
       link that was revoked on the account it named (the same aci, the same keys, the same
       conversation). Asking the chat entry again would only paint this same screen, which is why
       that button was a loop with nothing at the end of it. */
    layout.addView(TextView(this).apply {
      text = relinkNote
      gravity = Gravity.CENTER
      setPaddingRelative(0, 0, 0, 16)
    })

    val again = Button(this).apply { text = relink }
    again.setOnClickListener {
      again.isEnabled = false
      Thread {
        /* main-thread-ok: this is a worker thread; the call parks it, never the frame */
        try {
          kotlinx.coroutines.runBlocking {
            org.thoughtcrime.securesms.bridge.BridgeIdentityFlow.relink(applicationContext, null)
          }
        } catch (t: Throwable) {
          Log.w(TAG, "the link could not be reopened", t)
        }
        runOnUiThread {
          again.isEnabled = true
          repaint()
        }
      }.start()
    }
    layout.addView(again)

    val container = FrameLayout(this)
    root = container
    waitingTitle = null
    waitingBody = null
    retry = null
    container.addView(layout)
    setContentView(container)
    hideFromRecents()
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
      setPaddingRelative(48, 48, 48, 48)
    })
  }

}
