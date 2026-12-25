/* OURS: the two ceremonies, from the button to the answer.

   A registration is four steps and a sign-in is four steps, and every one of them can end in a
   different thing a person has to be told (bridge/PASSKEY-API.md): the options route refuses, the
   provider's sheet is dismissed, the device has no provider, the provider refuses the origin, the
   verify route refuses the answer. This file runs the steps in order, turns each of those into one
   PasskeyFailure, and hands the result back on the main thread. Nothing here builds a view or picks
   a word: the screen does both.

   No account is chosen here and none is passed. The parameters come from the server, which minted
   them for the session that asked, and the provider shows the device's own accounts so the person
   picks one. `user.id` is the handle the server issued, never something this client invents.

   The PRF extension is not part of this version. When it is, it is one more key in the create and get
   options and one more field in the answer, and it belongs here rather than in the protocol file. */
package com.devicehealth.app.passkey

import android.app.Activity
import android.util.Log
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialNoCreateOptionException
import androidx.credentials.exceptions.CreateCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.exceptions.publickeycredential.CreatePublicKeyCredentialDomException
import androidx.credentials.exceptions.publickeycredential.GetPublicKeyCredentialDomException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.thoughtcrime.securesms.BuildConfig
import java.io.IOException

object Passkeys {

  private const val TAG = "Passkeys"

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  /** Whether the screens should offer a passkey at all. */
  @JvmStatic
  fun isSupported(activity: Activity): Boolean = PasskeySupport.isSupported(activity)

  /**
   * Adds a passkey to the account [token] belongs to.
   *
   * The token is passed in rather than read from a store: the account screen already holds the
   * page's own session, and a second copy of it is a second session waiting to drift.
   */
  @JvmStatic
  fun register(activity: Activity, token: String?, callback: PasskeyCallback) {
    scope.launch {
      callback.onResult(runRegister(activity, token))
    }
  }

  /** Signs in with any passkey this device holds for the relying party, and returns the session. */
  @JvmStatic
  fun signIn(activity: Activity, callback: PasskeyCallback) {
    scope.launch {
      callback.onResult(runSignIn(activity))
    }
  }

  /**
   * Whether the account [token] belongs to already holds a passkey.
   *
   * The row asks this on open. A device that cannot run a ceremony answers `supported = false` and
   * the row says so instead of vanishing, and a call that fails leaves `registered` false rather
   * than putting an error on a screen nobody asked a question of.
   */
  @JvmStatic
  fun status(activity: Activity, token: String?, callback: PasskeyStateCallback) {
    val supported = PasskeySupport.isSupported(activity)
    scope.launch {
      var registered = false
      if (supported && !token.isNullOrBlank()) {
        registered = try {
          withContext(Dispatchers.IO) { PasskeyApi(BuildConfig.BRIDGE_URL).status(token) }
        } catch (e: PasskeyRefusal) {
          false
        } catch (e: PasskeyFormatException) {
          false
        } catch (e: IOException) {
          false
        }
      }
      callback.onState(PasskeyState.of(registered, supported))
    }
  }

  private suspend fun runRegister(activity: Activity, token: String?): PasskeyOutcome {
    if (!PasskeySupport.isSupported(activity)) return PasskeyOutcome.failed(PasskeyFailure.UNSUPPORTED)
    if (token.isNullOrBlank()) return PasskeyOutcome.failed(PasskeyFailure.NO_SESSION)

    return try {
      val api = PasskeyApi(BuildConfig.BRIDGE_URL)
      val options = withContext(Dispatchers.IO) { api.registerOptions(token) }
      val answer = create(activity, options)
      val body = PasskeyProtocol.registerVerifyBody(options.challengeId, answer)
      withContext(Dispatchers.IO) { api.registerVerify(body) }
      PasskeyOutcome.success(null)
    } catch (e: PasskeyRefusal) {
      outcome(e)
    } catch (e: PasskeyFormatException) {
      Log.w(TAG, "The registration answer was not what the contract describes.")
      PasskeyOutcome.failed(PasskeyFailure.MALFORMED)
    } catch (e: IOException) {
      PasskeyOutcome.failed(PasskeyFailure.NETWORK)
    }
  }

  private suspend fun runSignIn(activity: Activity): PasskeyOutcome {
    if (!PasskeySupport.isSupported(activity)) return PasskeyOutcome.failed(PasskeyFailure.UNSUPPORTED)

    return try {
      val api = PasskeyApi(BuildConfig.BRIDGE_URL)
      val options = withContext(Dispatchers.IO) { api.loginOptions() }
      val answer = assert(activity, options)
      val body = PasskeyProtocol.loginVerifyBody(options.challengeId, answer)
      val session = withContext(Dispatchers.IO) { api.loginVerify(body) }
      PasskeyOutcome.success(session)
    } catch (e: PasskeyRefusal) {
      outcome(e)
    } catch (e: PasskeyFormatException) {
      Log.w(TAG, "The sign-in answer was not what the contract describes.")
      PasskeyOutcome.failed(PasskeyFailure.MALFORMED)
    } catch (e: IOException) {
      PasskeyOutcome.failed(PasskeyFailure.NETWORK)
    }
  }

  /** Step two of a registration: the provider's own sheet, then its answer. */
  private suspend fun create(activity: Activity, options: PasskeyOptions): RegistrationAnswer {
    val requestJson = PasskeyProtocol.createRequestJson(options.publicKey)
    val response = try {
      CredentialManager.create(activity).createCredential(
        context = activity,
        request = CreatePublicKeyCredentialRequest(requestJson = requestJson)
      )
    } catch (e: CreateCredentialException) {
      throw ceremonyFailure(e)
    }

    if (response !is CreatePublicKeyCredentialResponse) {
      Log.w(TAG, "The provider answered a registration with another credential type.")
      throw PasskeyRefusal(PasskeyFailure.CEREMONY_FAILED, null, "the provider answered with another credential type")
    }

    val answer = PasskeyProtocol.registrationAnswer(response.registrationResponseJson)
    val stripped = Attestation.withoutAttestation(Base64Url.decode(answer.attestationObject))
    return answer.copy(attestationObject = Base64Url.encode(stripped))
  }

  /** Step two of a sign-in: the provider offers the passkeys this device holds, and signs. */
  private suspend fun assert(activity: Activity, options: PasskeyOptions): AssertionAnswer {
    val requestJson = PasskeyProtocol.getRequestJson(options.publicKey)
    val response = try {
      CredentialManager.create(activity).getCredential(
        context = activity,
        request = GetCredentialRequest(listOf(GetPublicKeyCredentialOption(requestJson = requestJson)))
      )
    } catch (e: GetCredentialException) {
      throw ceremonyFailure(e)
    }

    val credential = response.credential
    if (credential !is PublicKeyCredential) {
      Log.w(TAG, "The provider answered a sign-in with another credential type.")
      throw PasskeyRefusal(PasskeyFailure.CEREMONY_FAILED, null, "the provider answered with another credential type")
    }

    return PasskeyProtocol.assertionAnswer(credential.authenticationResponseJson)
  }

  /** A provider that turned the ceremony down, said in the one word the screen needs. */
  private fun ceremonyFailure(e: CreateCredentialException): PasskeyRefusal {
    return when (e) {
      is CreateCredentialCancellationException -> PasskeyRefusal(PasskeyFailure.CANCELED, null, "the passkey sheet was dismissed")
      is CreateCredentialNoCreateOptionException -> PasskeyRefusal(PasskeyFailure.UNSUPPORTED, null, "no provider can create a passkey here")
      is CreateCredentialProviderConfigurationException -> PasskeyRefusal(PasskeyFailure.UNSUPPORTED, null, "the provider is not configured")
      is CreatePublicKeyCredentialDomException -> domFailure(e.domError.toString())
      else -> PasskeyRefusal(PasskeyFailure.CEREMONY_FAILED, null, "the registration ceremony failed")
    }
  }

  private fun ceremonyFailure(e: GetCredentialException): PasskeyRefusal {
    return when (e) {
      is GetCredentialCancellationException -> PasskeyRefusal(PasskeyFailure.CANCELED, null, "the passkey sheet was dismissed")
      is NoCredentialException -> PasskeyRefusal(PasskeyFailure.NO_CREDENTIAL, null, "this device holds no passkey for the account")
      is GetPublicKeyCredentialDomException -> domFailure(e.domError.toString())
      else -> PasskeyRefusal(PasskeyFailure.CEREMONY_FAILED, null, "the sign-in ceremony failed")
    }
  }

  /**
   * A DOM exception is the provider refusing on the browser's rules. The one worth telling apart is
   * the origin check: until the bridge serves its asset links for this app's signing certificate, the
   * provider declines every ceremony with NotAllowed, and "try again" would be a lie.
   */
  private fun domFailure(domError: String): PasskeyRefusal {
    Log.w(TAG, "The provider turned the ceremony down: " + domError)
    val origin = domError.contains("NotAllowed", ignoreCase = true) ||
      domError.contains("Security", ignoreCase = true) ||
      domError.contains("origin", ignoreCase = true)
    return if (origin) {
      PasskeyRefusal(PasskeyFailure.ORIGIN_NOT_ALLOWED, null, "the provider refused this origin")
    } else {
      PasskeyRefusal(PasskeyFailure.CEREMONY_FAILED, null, "the ceremony failed")
    }
  }

  private fun outcome(e: PasskeyRefusal): PasskeyOutcome {
    if (e.failure == PasskeyFailure.NETWORK) {
      Log.w(TAG, "A passkey route did not answer.")
    }
    return PasskeyOutcome.failed(e.failure, e.code)
  }
}
