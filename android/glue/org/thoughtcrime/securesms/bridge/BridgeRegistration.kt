/*
 * Headless registration against the bridge Worker.
 *
 * The ported registration *screen* is not in this tree (its activity lives in Signal's
 * `feature/registration` Gradle module, which is neither published nor ported), but the data layer is:
 * `RegistrationRepository` drives session → code → register → write-the-account, and every call it makes
 * is one of the four endpoints the Worker serves (`RegistrationApiV2` paths, checked:
 * `/v1/verification/session`, `…/{id}`, `…/{id}/code`, `/v1/registration`).
 *
 * So this is the whole flow without a screen: two calls, [start] and [submitCode]. It is what replaces
 * the seeded account, and it is the step that gives the app its own identity keys — the seeded row's
 * keys are placeholders.
 *
 * What it does NOT do: generate or store anything itself. `registerAccountLocally` writes the identity
 * keys, prekeys, self recipient row, e164, service password and the registered flag, which is exactly
 * the state `DynamicCredentialsProvider` and `SignalStore.account` read.
 */

package org.thoughtcrime.securesms.bridge

import android.content.Context
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.registration.data.LocalRegistrationMetadataUtil
import org.thoughtcrime.securesms.registration.data.RegistrationData
import org.thoughtcrime.securesms.registration.data.RegistrationRepository
import org.thoughtcrime.securesms.registration.data.network.RegisterAccountResult
import org.thoughtcrime.securesms.registration.data.network.RegistrationSessionCreationResult
import org.thoughtcrime.securesms.registration.data.network.VerificationCodeRequestResult

object BridgeRegistration {

  private val TAG = Log.tag(BridgeRegistration::class)

  sealed interface Step {
    /** A code was "sent" (the Worker sends no SMS; the code is the one the app is told out of band). */
    data class CodeSent(val sessionId: String) : Step

    /** The account exists on the Worker and in the store, with this build's own keys. */
    data class Registered(val aci: String, val pni: String, val e164: String) : Step

    data class Failed(val step: String, val detail: String) : Step
  }

  /**
   * `POST /v1/verification/session` then `POST /v1/verification/session/{id}/code`.
   *
   * @param password the account password this build will keep and authenticate with from now on
   */
  suspend fun start(context: Context, e164: String, password: String, mcc: String? = null, mnc: String? = null): Step {
    val session = RegistrationRepository.createSession(context, e164, password, mcc, mnc)

    if (session !is RegistrationSessionCreationResult.Success) {
      Log.w(TAG, "Session creation failed: ${session.javaClass.simpleName}")
      return Step.Failed("session", session.javaClass.simpleName)
    }

    if (!session.allowedToRequestCode) {
      return Step.Failed("session", "the server will not send a code for this number yet")
    }

    val requested = RegistrationRepository.requestSmsCode(
      context,
      session.sessionId,
      e164,
      password,
      RegistrationRepository.E164VerificationMode.SMS_WITHOUT_LISTENER
    )

    if (requested !is VerificationCodeRequestResult.Success) {
      Log.w(TAG, "Code request failed: ${requested.javaClass.simpleName}")
      return Step.Failed("code-request", requested.javaClass.simpleName)
    }

    return Step.CodeSent(session.sessionId)
  }

  /**
   * `PUT /v1/verification/session/{id}/code`, then `POST /v1/registration`, then the store write.
   *
   * Any 4–8 digit code is accepted by the bridge, so the code is whatever the user was told out of band.
   */
  suspend fun submitCode(context: Context, sessionId: String, e164: String, password: String, code: String): Step {
    val registrationData = RegistrationData(
      code = code,
      e164 = e164,
      password = password,
      registrationId = RegistrationRepository.getRegistrationId(),
      profileKey = RegistrationRepository.getProfileKey(e164),
      fcmToken = RegistrationRepository.getFcmToken(context),
      pniRegistrationId = RegistrationRepository.getPniRegistrationId(),
      recoveryPassword = null
    )

    val verified = RegistrationRepository.submitVerificationCode(context, sessionId, registrationData)

    if (verified !is VerificationCodeRequestResult.Success) {
      Log.w(TAG, "Code submission failed: ${verified.javaClass.simpleName}")
      return Step.Failed("code", verified.javaClass.simpleName)
    }

    val registered = RegistrationRepository.registerAccount(context, sessionId, registrationData)

    if (registered !is RegisterAccountResult.Success) {
      Log.w(TAG, "Registration failed: ${registered.javaClass.simpleName}")
      return Step.Failed("register", registered.javaClass.simpleName)
    }

    /* a token that Firebase delivered before this install had an account was kept on the phone;
       registration just created the account, so it is sent now instead of waiting for a rotation */
    runCatching { org.thoughtcrime.securesms.gcm.BridgeFcmService.flushStoredToken(context) }

    val result = registered.accountRegistrationResult

    // registerAccount() generated the identity keys if the store had none, so they exist by now and are
    // the ones the server just stored. There is no PIN in this build, so no reglock.
    val metadata = LocalRegistrationMetadataUtil.createLocalRegistrationMetadata(
      localAciIdentityKeyPair = SignalStore.account.aciIdentityKey,
      localPniIdentityKeyPair = SignalStore.account.pniIdentityKey,
      registrationData = registrationData,
      remoteResult = result,
      reglockEnabled = false
    )

    RegistrationRepository.registerAccountLocally(context, metadata)

    Log.i(TAG, "Registered the number as ${result.uuid}")
    return Step.Registered(aci = result.uuid, pni = result.pni, e164 = result.number)
  }
}
