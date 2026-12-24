/*
 * The chat, as this build's main screen.
 *
 * `ConversationActivity` cannot be declared in the manifest: its `onCreate` relaunches `MainActivity`
 * with `ConversationIntents.ACTION` and finishes itself unless it was started from a bubble
 * (`ConversationActivity.kt:76-92`). So this activity does the one thing that activity does after that
 * check — host `ConversationFragment` in `R.layout.fragment_container` — for the single conversation
 * this build has.
 *
 * It also owns the session: on first launch it seeds the one bridge account into the store, and it
 * checks that account against the Worker before the chat opens. `android/BRIDGE-DESIGN.md` §3.3, §9 B6.
 *
 * Two things it needs from the rest of the app, both patches in `PATCHES.md` because they touch
 * existing files or classes that are still being ported:
 *
 * - [seedTarget]: the store's account API (`AccountValues`). Without it the seed is skipped.
 * - [targetProvider]: the one peer's recipient id and thread id from the ported store. Without it the
 *   screen says so instead of showing an empty conversation.
 */

package org.thoughtcrime.securesms

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.devicehealth.app.R
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.bridge.AccountSeedTarget
import org.thoughtcrime.securesms.bridge.BridgeAccountSeeder
import org.thoughtcrime.securesms.bridge.BridgeIdentityFlow
import org.thoughtcrime.securesms.bridge.Identity
import org.thoughtcrime.securesms.bridge.SeedResult
import org.thoughtcrime.securesms.bridge.StoreAccount
import org.thoughtcrime.securesms.conversation.v2.ConversationFragment
import org.thoughtcrime.securesms.util.DynamicNoActionBarTheme

class NativeConversationActivity : PassphraseRequiredActivity() {

  companion object {
    private val TAG = Log.tag(NativeConversationActivity::class.java)

    /** Keys `ConversationIntents.readArgsFromBundle` reads out of the fragment's arguments. */
    private const val EXTRA_RECIPIENT = "recipient_id"
    private const val EXTRA_THREAD_ID = "thread_id"

    /**
     * The one conversation this build shows. Set from `ApplicationContext.onCreate` (patch 9) once the
     * recipient table is ported; until then the screen reports that it has no peer.
     */
    @JvmStatic
    var targetProvider: ((Context) -> ChatTarget?)? = null

    /** The store's account API. Set from `ApplicationContext.onCreate` (patch 6) once `AccountValues` lands. */
    @JvmStatic
    var seedTarget: AccountSeedTarget? = null

    /**
     * Starts the ported registration flow when there is no account to run as. The registration UI is
     * already compiled (`registration-port` is in `srcDirs`), so this is one intent once the Worker
     * serves the four verification-session endpoints; until then it stays null and the screen says so.
     */
    @JvmStatic
    var registrationStarter: ((Context) -> Unit)? = null

    @JvmStatic
    fun intent(context: Context): android.content.Intent = android.content.Intent(context, NativeConversationActivity::class.java)

  }

  data class ChatTarget(val recipientId: String, val threadId: Long)

  private val theme = DynamicNoActionBarTheme()

  override fun onPreCreate() {
    theme.onCreate(this)
  }

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    if (savedInstanceState != null) {
      setContentView(R.layout.fragment_container)
      return
    }

    val target = targetProvider?.invoke(this)

    if (target == null) {
      /* The registration-by-number screen this used to start is gone (his decision: an account is
         made by signing in, never by a number), so the one thing left to say is that the store has
         no account to run as. The chat entry in the app does not come through here. */
      val starter = registrationStarter
      if (seedTarget?.isRegistered() != true) {
        if (starter != null) {
          starter(this)
        } else {
          showNotice(
            "This phone has no chat account yet.\n\n" +
              "Sign in from the app, and the account is made from that session."
          )
        }
        finish()
        return
      }

      showNotice(
        "The chat is not wired to a peer yet.\n\n" +
          "The ported recipient and thread tables are not in the tree, so there is no conversation to open."
      )
      return
    }

    seedIfNeeded()
    verifySession()

    setContentView(R.layout.fragment_container)

    val args = Bundle().apply {
      putString(EXTRA_RECIPIENT, target.recipientId)
      putLong(EXTRA_THREAD_ID, target.threadId)
    }

    supportFragmentManager
      .beginTransaction()
      .replace(R.id.fragment_container, ConversationFragment().apply { arguments = args })
      .disallowAddToBackStack()
      .commitNowAllowingStateLoss()
  }

  override fun onResume() {
    super.onResume()
    theme.onResume(this)
  }

  /**
   * The account the store runs as, checked against the one the server linked - never against this
   * build. BRIDGE-IDENTITY-CONTRACT.md §6.1 and §6.4: a store holding a different account is a
   * mismatch, and nothing is written.
   */
  private fun seedIfNeeded() {
    val target = seedTarget
    if (target == null) {
      Log.w(TAG, "No account seed target yet; the store's account API is not ported")
      return
    }

    val identity = runBlocking { BridgeIdentityFlow.resolve(this@NativeConversationActivity) }
    val session = (identity as? Identity.Linked)?.session

    if (session == null) {
      Log.w(TAG, "There is no link to seed from; the store is left as it is")
      return
    }

    try {
      when (BridgeAccountSeeder.seed(session.account, StoreAccount.password(this), target)) {
        SeedResult.IdentityMismatch -> Log.w(TAG, "The store holds a different account than the link; nothing was written")
        SeedResult.NoProof -> Log.w(TAG, "The store has no password to run as; nothing was written")
        SeedResult.Seeded -> Log.i(TAG, "The linked account was written into the store")
        SeedResult.AlreadyMatches -> Log.i(TAG, "The store already holds the linked account")
      }
    } catch (e: RuntimeException) {
      Log.w(TAG, "Could not seed the linked account", e)
    }
  }

  private fun verifySession() {
    lifecycleScope.launch {
      when (val identity = BridgeIdentityFlow.resolve(this@NativeConversationActivity)) {
        is Identity.Linked -> Log.i(TAG, "The identity is linked; the peer is ${if (identity.session.peer != null) "named" else "missing"}")
        Identity.Revoked -> Log.w(TAG, "The link was revoked; the chat stays closed")
        Identity.NotLinked -> Log.w(TAG, "Nothing is linked for this account yet")
        Identity.NoSession -> Log.w(TAG, "No app session on this phone")
        Identity.PasswordRequired -> Log.w(TAG, "The bridge account needs its password before it can be linked")
        is Identity.Failed -> Log.w(TAG, "The identity answered ${identity.code}")
      }
    }
  }

  private fun showNotice(message: String) {
    val view = TextView(this).apply {
      text = message
      gravity = Gravity.CENTER
      setPaddingRelative(48, 48, 48, 48)
    }

    setContentView(view)
  }
}
