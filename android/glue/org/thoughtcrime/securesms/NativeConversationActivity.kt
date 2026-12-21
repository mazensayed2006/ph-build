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
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.bridge.AccountSeedTarget
import org.thoughtcrime.securesms.bridge.BridgeAccountSeeder
import org.thoughtcrime.securesms.bridge.BridgeSession
import org.thoughtcrime.securesms.bridge.SeededAccount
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

  /**
   * The seeded account this build runs as. The password is never in a committed file: it arrives as a
   * generated string resource from `local.properties` (patch 5), which is not in the repository.
   */
  private fun seededAccount(): SeededAccount {
    return SeededAccount(
      aci = BuildConfig.BRIDGE_ACI,
      pni = BuildConfig.BRIDGE_PNI,
      e164 = BuildConfig.BRIDGE_E164,
      password = getString(R.string.bridge_password)
    )
  }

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
      val starter = registrationStarter ?: { context: Context -> context.startActivity(NativeRegistrationActivity.intent(context)) }
      if (seedTarget?.isRegistered() != true) {
        starter(this)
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

  private fun seedIfNeeded() {
    val target = seedTarget
    if (target == null) {
      Log.w(TAG, "No account seed target yet; the store's account API is not ported")
      return
    }

    try {
      BridgeAccountSeeder.seed(seededAccount(), target)
    } catch (e: RuntimeException) {
      Log.w(TAG, "Could not seed the bridge account", e)
    }
  }

  private fun verifySession() {
    val account = seededAccount()

    lifecycleScope.launch {
      when (val check = BridgeSession.verify(BuildConfig.SIGNAL_URL, account)) {
        is BridgeSession.Check.Valid -> Log.i(TAG, "Bridge session is valid: ${check.aci} / ${check.e164}")
        is BridgeSession.Check.Unauthorized -> Log.w(TAG, "The Worker rejected the seeded password; every send will 401")
        is BridgeSession.Check.Failed -> Log.w(TAG, "Could not reach the Worker", check.error)
      }
    }
  }

  private fun showNotice(message: String) {
    val view = TextView(this).apply {
      text = message
      gravity = Gravity.CENTER
      setPadding(48, 48, 48, 48)
    }

    setContentView(view)
  }
}
