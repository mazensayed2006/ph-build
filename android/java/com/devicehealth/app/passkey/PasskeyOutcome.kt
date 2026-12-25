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
  private val code: String?,
  private val detail: String?
) {

  fun getOk(): Boolean = ok

  /** Why it did not work, or null when it did. */
  fun getFailure(): PasskeyFailure? = failure

  /** The session `login/verify` handed back, for a sign-in that worked. */
  fun getSession(): String? = session

  /** The server's own code, when the refusal carried one. */
  fun getCode(): String? = code

  /**
   * The one sentence that says what actually happened, when there is one: the provider's own error
   * name, the field a malformed answer was missing, the exception that escaped. It is what turns
   * "Something went wrong" into something a person can act on, and it is what the trace keeps.
   */
  fun getDetail(): String? = detail

  companion object {

    @JvmStatic
    fun success(session: String?): PasskeyOutcome = PasskeyOutcome(true, null, session, null, null)

    @JvmStatic
    @JvmOverloads
    fun failed(failure: PasskeyFailure, code: String? = null, detail: String? = null): PasskeyOutcome =
      PasskeyOutcome(false, failure, null, code, detail)
  }
}

/** What the account screen's row says: whether the account has a passkey, and whether it could. */
class PasskeyState private constructor(
  private val registered: Boolean,
  private val supported: Boolean,
  private val known: Boolean
) {

  fun getRegistered(): Boolean = registered

  fun getSupported(): Boolean = supported

  /**
   * Whether the answer came from the server at all.
   *
   * A status call that failed used to arrive here as `registered = false`, and the row drew that as
   * "Set up" - the same word a fresh account gets. A passkey that was just added therefore came
   * back looking as if it had never been added whenever the one call behind the row did not answer.
   * Unknown is its own answer now: the row keeps its dash instead of claiming either.
   */
  fun getKnown(): Boolean = known

  companion object {
    @JvmStatic
    @JvmOverloads
    fun of(registered: Boolean, supported: Boolean, known: Boolean = true): PasskeyState =
      PasskeyState(registered, supported, known)
  }
}

/** One passkey the account holds, as the list route answers it. */
class PasskeyCredential private constructor(
  private val id: String,
  private val createdAt: Long,
  private val lastUsedAt: Long
) {

  /** The handle that removes it. Not a secret: the phone presents it on every sign-in. */
  fun getId(): String = id

  fun getCreatedAt(): Long = createdAt

  /** Zero when it has never been used, which is the normal state of a passkey added a minute ago. */
  fun getLastUsedAt(): Long = lastUsedAt

  companion object {
    @JvmStatic
    fun of(id: String, createdAt: Long, lastUsedAt: Long): PasskeyCredential =
      PasskeyCredential(id, createdAt, lastUsedAt)
  }
}

/** How the manage sheet hears the account's own credentials. Called on the main thread. */
interface PasskeyListCallback {

  /**
   * @param credentials the account's passkeys, oldest first, or null when the list could not be
   *   read - then [failure] says why and [detail] is the sentence that names it.
   */
  fun onList(credentials: List<PasskeyCredential>?, failure: PasskeyFailure?, detail: String?)
}

/** How the manage sheet hears about one removal. Called on the main thread. */
interface PasskeyRemoveCallback {

  /** @param remaining how many passkeys the account has left. */
  fun onRemoved(ok: Boolean, remaining: Int, failure: PasskeyFailure?, detail: String?)
}

/** How the account screen hears the answer to [Passkeys.status]. Called on the main thread. */
interface PasskeyStateCallback {
  fun onState(state: PasskeyState)
}

/** How a screen hears about a ceremony it started. Called on the main thread. */
interface PasskeyCallback {
  fun onResult(outcome: PasskeyOutcome)
}
