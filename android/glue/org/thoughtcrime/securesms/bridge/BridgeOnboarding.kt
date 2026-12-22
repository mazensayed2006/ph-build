/*
 * OURS. The half of setting the chat up that the identity route cannot do by itself.
 *
 * A creation returns an account with no device row and no keys, so `whoami` answers 401 until the
 * phone registers its own keys (BRIDGE-IDENTITY-CONTRACT.md §3.1). This is that step, and it is the
 * call the app already knows - `BridgeRegistration`, unchanged: it drives the ported registration
 * data layer, which POSTs `/v1/registration` with the identity keys, signs the prekeys, and writes the
 * account into the store (`registerAccountLocally`).
 *
 * The order is fixed and each step is a refusal, not a retry:
 *
 * 1. the password the identity call made the account with, from the store - no password, no setup;
 * 2. the registration itself, with the number the link named;
 * 3. the store compared against the link (`BridgeAccountSeeder`): a different account is a mismatch,
 *    nothing is written and the chat stays on the page;
 * 4. `whoami` once. A 200 is the proof the device row exists; anything else is "not ready yet" and
 *    the page's chat takes the tap.
 *
 * Nothing here loops: every step runs once per attempt, and an attempt is one tap on the hidden entry.
 */

package org.thoughtcrime.securesms.bridge

import android.content.Context
import org.signal.core.util.logging.Log

object BridgeOnboarding {

  private val TAG = Log.tag(BridgeOnboarding::class)

  /**
   * The bridge sends no SMS: a code is whatever the user was told out of band, and it accepts any
   * 4 to 8 digits (`BridgeRegistration.submitCode`'s own note). This is that code, written down in
   * one place so it is obvious that no person is being asked for it.
   */
  private const val AUTOMATED_CODE = "000000"

  sealed interface Result {
    /** Keys registered, store matches the link, `whoami` answers 200. */
    data object Ready : Result

    data class NotReady(val step: String) : Result
  }

  suspend fun complete(context: Context, session: IdentitySession, baseUrl: String): Result {
    val password = StoreAccount.password()

    if (password == null) {
      Log.w(TAG, "The store has no account password; nothing can be registered")
      return Result.NotReady("password")
    }

    val number = session.account.e164

    if (number.isBlank()) {
      Log.w(TAG, "The link names no number; there is nothing to register")
      return Result.NotReady("number")
    }

    /* one registration: the ported flow, with the password this phone made the account with, so the
       link it was made by stays the same owner finishing its own setup (§3.1) */
    val registered = when (val started = BridgeRegistration.start(context, number, password)) {
      is BridgeRegistration.Step.CodeSent -> BridgeRegistration.submitCode(
        context, started.sessionId, number, password, AUTOMATED_CODE
      )

      is BridgeRegistration.Step.Registered -> started
      is BridgeRegistration.Step.Failed -> started
    }

    if (registered !is BridgeRegistration.Step.Registered) {
      Log.w(TAG, "The keys were not registered; the chat stays on the page")
      return Result.NotReady("registration")
    }

    /* the store the transport will read, compared against the account the server linked */
    val seeded = try {
      BridgeAccountSeeder.seed(session.account, StoreAccount.password(), SignalStoreAccountSeedTarget())
    } catch (t: Throwable) {
      Log.w(TAG, "The store could not be read after registration", t)
      SeedResult.NoProof
    }

    if (seeded == SeedResult.IdentityMismatch) {
      Log.w(TAG, "The store holds a different account than the link; nothing was written")
      return Result.NotReady("mismatch")
    }

    val account = SeededAccount(
      aci = session.account.aci,
      pni = session.account.pni,
      e164 = session.account.e164,
      password = password,
      deviceId = session.account.deviceId
    )

    if (!BridgeSession.whoamiOk(baseUrl, account)) {
      Log.w(TAG, "whoami still refuses the account; the chat stays on the page")
      return Result.NotReady("whoami")
    }

    Log.i(TAG, "The account has its keys, its device row and a valid session")
    return Result.Ready
  }
}
