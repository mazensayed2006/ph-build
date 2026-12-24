/* OURS: what a passkey ceremony came back with, in the two shapes a screen needs.

   The screens are Java and framework views, so this is a plain object with getters rather than a
   sealed hierarchy: a screen asks `getOk()`, and when it is not ok it asks for the failure and hands
   it to PasskeyText. A successful sign-in also carries the session, which the screen stores the same
   way the password sign-in does. */
package com.devicehealth.app.passkey

/** The result of one ceremony. */
class PasskeyOutcome private constructor(
  private val ok: Boolean,
  private val failure: PasskeyFailure?,
  private val session: String?,
  private val code: String?
) {

  fun getOk(): Boolean = ok

  /** Why it did not work, or null when it did. */
  fun getFailure(): PasskeyFailure? = failure

  /** The session `login/verify` handed back, for a sign-in that worked. */
  fun getSession(): String? = session

  /** The server's own code, when the refusal carried one. */
  fun getCode(): String? = code

  companion object {

    @JvmStatic
    fun success(session: String?): PasskeyOutcome = PasskeyOutcome(true, null, session, null)

    @JvmStatic
    @JvmOverloads
    fun failed(failure: PasskeyFailure, code: String? = null): PasskeyOutcome =
      PasskeyOutcome(false, failure, null, code)
  }
}

/** What the account screen's row says: whether the account has a passkey, and whether it could. */
class PasskeyState private constructor(
  private val registered: Boolean,
  private val supported: Boolean
) {

  fun getRegistered(): Boolean = registered

  fun getSupported(): Boolean = supported

  companion object {
    @JvmStatic
    fun of(registered: Boolean, supported: Boolean): PasskeyState = PasskeyState(registered, supported)
  }
}

/** How the account screen hears the answer to [Passkeys.status]. Called on the main thread. */
interface PasskeyStateCallback {
  fun onState(state: PasskeyState)
}

/** How a screen hears about a ceremony it started. Called on the main thread. */
interface PasskeyCallback {
  fun onResult(outcome: PasskeyOutcome)
}
