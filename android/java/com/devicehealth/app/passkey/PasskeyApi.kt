/* OURS: the four passkey routes, called the way bridge/PASSKEY-API.md describes them.

   The base is the app's own origin, not the stored `base` the page keeps: a passkey is scoped to
   the relying party it was created for, and the routes that verify it are the ones on that origin.
   It used to be the bridge worker, which held the credentials in a different database from the one
   that holds the accounts; the routes are on the app's worker now, over its own database.

   Only `register/options` carries a bearer, and it must: a passkey cannot be created for an account
   that has not proved itself first. The other three are anonymous by design, the challenge handle
   being the proof that the options were issued here. */
package com.devicehealth.app.passkey

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** A refusal this client can name: the failure, and the server's own code when it sent one. */
class PasskeyRefusal(
  val failure: PasskeyFailure,
  val code: String?,
  message: String
) : Exception(message)

class PasskeyApi(
  private val baseUrl: String,
  private val client: OkHttpClient = OkHttpClient()
) {

  companion object {
    const val REGISTER_OPTIONS = "/v1/passkey/register/options"
    const val REGISTER_VERIFY = "/v1/passkey/register/verify"
    const val LOGIN_OPTIONS = "/v1/passkey/login/options"
    const val LOGIN_VERIFY = "/v1/passkey/login/verify"
    const val STATUS = "/v1/passkey/status"
    const val LIST = "/v1/passkey/list"
    const val REMOVE = "/v1/passkey/remove"

    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val EMPTY = "{}"
  }

  /** What a provider needs to create a credential for this account. Needs a session. */
  fun registerOptions(token: String?): PasskeyOptions {
    if (token.isNullOrBlank()) {
      throw PasskeyRefusal(PasskeyFailure.NO_SESSION, null, "registering needs a session")
    }
    return PasskeyProtocol.parseOptions(post(REGISTER_OPTIONS, EMPTY, token))
  }

  /** Hands the completed registration back, returning the credential id the server assigned. */
  fun registerVerify(body: String): String? {
    return PasskeyProtocol.credentialIdFrom(post(REGISTER_VERIFY, body, null))
  }

  /** What a provider needs to assert an existing credential. Anonymous. */
  fun loginOptions(): PasskeyOptions {
    return PasskeyProtocol.parseOptions(post(LOGIN_OPTIONS, EMPTY, null))
  }

  /** Hands the completed assertion back, returning the session the app carries afterwards. */
  fun loginVerify(body: String): String {
    return PasskeyProtocol.sessionFrom(post(LOGIN_VERIFY, body, null))
  }

  /**
   * Whether this account already has a passkey, which is what the account screen's row shows.
   *
   * Read through the app and not from the page: the routes live on the bridge origin and the page
   * runs on another, so a call from the page would be a cross-origin request carrying a session it
   * does not own.
   */
  fun status(token: String?): Boolean {
    if (token.isNullOrBlank()) {
      throw PasskeyRefusal(PasskeyFailure.NO_SESSION, null, "the status route needs a session")
    }
    return PasskeyProtocol.registeredFrom(get(STATUS, token))
  }

  /**
   * The passkeys this account holds, for the sheet that can take one away.
   *
   * The account this app ran on ended up with two credentials - the phone ignored
   * `excludeCredentials` and nothing on the server refused a second - and there was no way to see
   * that, let alone undo it. This is that way, and it is the same session the rest of the screen
   * already holds.
   */
  fun list(token: String?): String {
    if (token.isNullOrBlank()) {
      throw PasskeyRefusal(PasskeyFailure.NO_SESSION, null, "the list route needs a session")
    }
    return get(LIST, token)
  }

  /** Removes one of this account's own passkeys, answering how many are left. */
  fun remove(token: String?, credentialId: String): Int {
    if (token.isNullOrBlank()) {
      throw PasskeyRefusal(PasskeyFailure.NO_SESSION, null, "removing a passkey needs a session")
    }
    return PasskeyProtocol.remainingFrom(post(REMOVE, PasskeyProtocol.removeBody(credentialId), token))
  }

  private fun get(path: String, token: String?): String {
    val builder = Request.Builder()
      .url(baseUrl.trimEnd('/') + path)
      .header("Accept", "application/json")
      .get()
    if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer " + token)
    return answer(builder.build())
  }

  private fun post(path: String, body: String, token: String?): String {
    val builder = Request.Builder()
      .url(baseUrl.trimEnd('/') + path)
      .header("Accept", "application/json")
      .header("Content-Type", "application/json")
      .post(body.toRequestBody(JSON))
    if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer " + token)

    return answer(builder.build())
  }

  private fun answer(request: Request): String {
    val response = try {
      client.newCall(request).execute()
    } catch (e: IOException) {
      throw PasskeyRefusal(PasskeyFailure.NETWORK, null, "the passkey route did not answer")
    }

    response.use {
      val text = try {
        it.body?.string().orEmpty()
      } catch (e: IOException) {
        throw PasskeyRefusal(PasskeyFailure.NETWORK, null, "the answer to the passkey route never arrived")
      }
      if (!it.isSuccessful) {
        val code = PasskeyProtocol.refusalCode(text)
        throw PasskeyRefusal(PasskeyFailure.of(it.code, code), code, "the passkey route refused the call")
      }
      if (text.isBlank()) {
        throw PasskeyRefusal(PasskeyFailure.MALFORMED, null, "the passkey route answered with nothing")
      }
      return text
    }
  }
}
