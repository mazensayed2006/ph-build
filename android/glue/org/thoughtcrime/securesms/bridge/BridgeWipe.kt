/*
 * OURS. The phone's half of signing out: what has to go before another account can run here.
 *
 * The page's sign-out dropped two keys and nothing else (src/app.js logoutLocal), because the page
 * kept everything it knew in one localStorage. The native app keeps it in three places, and a
 * sign-out that clears only the session leaves the other two behind:
 *
 *   - "ph" / "token": the watch service's older copy of the session;
 *   - "ph" / "ph_pin_local": the chat's PIN record (PinStore), which is the account's lock;
 *   - the Signal store's account row: the aci, the pni, the number and the bridge password, which
 *     is what the transport authenticates with and what the seeder compares against the link.
 *
 * The first two are cleared by the caller (NativeSignOut wipes the app's own preferences). This file
 * clears the third, in the one order that leaves nothing half-written: the account is marked
 * unregistered (which is what makes the next open register keys again), its number and PNI are
 * dropped, and the service password is emptied so the identity call generates a new one and sets it
 * on the link this session owns - the same path a reinstall takes.
 *
 * The aci cannot be removed through AccountValues (there is no setter for "no account"), and it does
 * not have to be: the next registration writes the linked account's aci over it
 * (RegistrationRepository.registerAccountLocally -> SignalStore.account.setAci), and that
 * registration is what makes the store agree with the link again.
 *
 * Nothing here runs on a mismatch. A mismatch is the store refusing to be overwritten by an account
 * the person did not choose (BRIDGE-IDENTITY-CONTRACT.md §6.4); this is only ever the person's own
 * sign-out, which is the decision the contract leaves to them.
 */

package org.thoughtcrime.securesms.bridge

import android.content.Context
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.keyvalue.SignalStore

object BridgeWipe {

  private val TAG = Log.tag(BridgeWipe::class)

  /**
   * Forgets the account this store runs as. Null when it worked, otherwise the reason - the screen
   * says it instead of leaving a silent half-wipe behind.
   */
  @JvmStatic
  fun forgetAccount(context: Context?): String? {
    return try {
      val account = SignalStore.account
      account.setRegistered(false)
      account.clearE164AndPni()
      /* no password: the identity call generates one and sets it on the link this session owns, and
         the registration then runs with it. An empty string is "this phone has none", which is
         exactly the state a reinstall leaves behind. */
      account.setServicePassword("")
      null
    } catch (t: Throwable) {
      Log.w(TAG, "the store's account could not be cleared", t)
      StoreAccount.describe(t)
    }
  }
}
