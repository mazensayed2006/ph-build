/* OURS: the failures a passkey ceremony can end in, one per thing a person can act on.

   The server names four of them in its own words (bridge/PASSKEY-API.md section 4): `expired` is the
   only one it spells out inside a 401, and `already registered` and `bad request` carry their own
   codes. `counter regression` and `unknown credential` are answered as a plain 401 on purpose, so
   they can only be reached here when the device itself can tell the two apart; the mapping exists so
   that a caller which does know has one place to say so.

   Nothing in this file reads or prints a phone value: there are none in the passkey flow. */
package com.devicehealth.app.passkey

enum class PasskeyFailure {
  /** The user dismissed the provider's sheet. Not an error, and nothing is shown. */
  CANCELED,

  /** This device cannot run a ceremony at all: below API 28, or no provider installed. */
  UNSUPPORTED,

  /** The device holds no passkey this account can use. */
  NO_CREDENTIAL,

  /** 401 with no code, or a code we do not know: the passkey did not work. */
  UNAUTHORIZED,

  /** 401 with `code: expired`: the challenge outlived its five minutes. */
  EXPIRED,

  /** 409: that credential id is already on an account. */
  ALREADY_REGISTERED,

  /** 400: the request did not read as the contract's. */
  BAD_REQUEST,

  /** The signature count went backwards: the credential looks copied. */
  COUNTER_REGRESSION,

  /** The device presented a credential the server has no row for. */
  UNKNOWN_CREDENTIAL,

  /** The call did not reach the server, or the answer never came back. */
  NETWORK,

  /** An answer that is not the JSON this client reads. */
  MALFORMED,

  /** Registering needs a session and none was stored. */
  NO_SESSION,

  /** The provider refused the ceremony's origin: the server's asset links are not in place yet. */
  ORIGIN_NOT_ALLOWED,

  /** The ceremony ran and produced nothing this client can hand to the server. */
  CEREMONY_FAILED;

  companion object {

    /** `counter regression`, as the contract writes it. */
    const val CODE_COUNTER_REGRESSION = "counter regression"

    /** `unknown credential`, as the contract writes it. */
    const val CODE_UNKNOWN_CREDENTIAL = "unknown credential"

    /**
     * The failure behind an answer. [code] is the server's `code` when it sends one, else its
     * `error` text; the status is the fallback when neither says anything usable.
     */
    @JvmStatic
    fun of(status: Int, code: String?): PasskeyFailure {
      when (code) {
        "expired" -> return EXPIRED
        "already registered" -> return ALREADY_REGISTERED
        "bad request" -> return BAD_REQUEST
        CODE_COUNTER_REGRESSION -> return COUNTER_REGRESSION
        CODE_UNKNOWN_CREDENTIAL -> return UNKNOWN_CREDENTIAL
        "unauthorized" -> return UNAUTHORIZED
      }
      return when (status) {
        401 -> UNAUTHORIZED
        409 -> ALREADY_REGISTERED
        400 -> BAD_REQUEST
        else -> if (status in 200..299) MALFORMED else NETWORK
      }
    }
  }
}
