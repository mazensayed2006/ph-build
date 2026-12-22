/*
 * The Android half of the passkey path.
 *
 * Not compiled in this branch (there is no Android toolchain where it was written), so treat it as
 * the intended shape with the three rules from the decision written into it:
 *
 *   1. on-device only: the hybrid/QR path returns different bytes, so a credential that is not
 *      reachable locally is refused instead of used;
 *   2. Google Password Manager, not a Chrome profile: the Chrome profile does not implement PRF, so a
 *      passkey saved there looks fine and returns nothing;
 *   3. if Credential Manager cannot deliver the PRF result in-app, fall back to one Custom Tab and
 *      come back with the derived key.
 *
 * Credential Manager speaks WebAuthn as JSON, which is why the requests below are JSON strings: the
 * `prf` extension is not in the typed API yet, and the extension results only exist in the JSON.
 */
package org.thoughtcrime.securesms.recovery

import android.content.Context
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import org.json.JSONObject
import java.util.Base64

sealed interface PasskeyResult {
  /** The 32 bytes the PRF returned. Never stored; derive the envelope key and drop them. */
  data class Prf(val output: ByteArray) : PasskeyResult

  /** No passkey, or the user backed out. */
  data object Cancelled : PasskeyResult

  /** PRF is not available in-app for this credential: take the Custom Tab path once. */
  data class NeedsBrowser(val credentialId: String) : PasskeyResult

  data class Failed(val error: Exception) : PasskeyResult
}

object RecoveryPasskey {

  private const val RP_ID = "phone-health-bridge.studentmailmail28.workers.dev"

  /** Create the passkey at first setup, asking for PRF up front. */
  suspend fun create(context: Context, aci: String, e164: String): PasskeyResult {
    val prfSalt = Base64.getUrlEncoder().withoutPadding().encodeToString(RecoveryUnlock.prfEvalSalt())

    val options = JSONObject()
      .put("challenge", Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(32)))
      .put("rp", JSONObject().put("id", RP_ID).put("name", "Phone Health"))
      .put(
        "user",
        JSONObject()
          .put("id", Base64.getUrlEncoder().withoutPadding().encodeToString(aci.toByteArray()))
          .put("name", e164)
          .put("displayName", e164)
      )
      .put(
        "pubKeyCredParams",
        org.json.JSONArray().put(JSONObject().put("type", "public-key").put("alg", -7))
      )
      .put(
        "authenticatorSelection",
        JSONObject()
          // a passkey, not a second-factor credential: it has to be discoverable to be restored
          .put("residentKey", "required")
          .put("userVerification", "required")
      )
      .put("extensions", JSONObject().put("prf", JSONObject().put("eval", JSONObject().put("first", prfSalt))))
      .toString()

    return try {
      val manager = CredentialManager.create(context)
      val response = manager.createCredential(
        context = context,
        request = CreatePublicKeyCredentialRequest(requestJson = options)
      ) as? CreatePublicKeyCredentialResponse ?: return PasskeyResult.Failed(IllegalStateException("no credential"))

      val json = JSONObject(response.registrationResponseJson)
      val prfEnabled = json.optJSONObject("clientExtensionResults")
        ?.optJSONObject("prf")
        ?.optBoolean("enabled", false) ?: false

      if (!prfEnabled) {
        // The credential was created but the provider does not do PRF. Do not seal anything to it:
        // the envelope would be unopenable. The setup screen explains where to save instead.
        return PasskeyResult.Failed(IllegalStateException("provider does not support the PRF extension"))
      }

      // Creation returns `enabled`, not bytes; the first eval happens on the next get().
      get(context, credentialId = json.optString("id"))
    } catch (e: Exception) {
      PasskeyResult.Failed(e)
    }
  }

  /** Everyday unlock, and the first eval after creation. */
  suspend fun get(context: Context, credentialId: String? = null): PasskeyResult {
    val prfSalt = Base64.getUrlEncoder().withoutPadding().encodeToString(RecoveryUnlock.prfEvalSalt())

    val options = JSONObject()
      .put("challenge", Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(32)))
      .put("rpId", RP_ID)
      .put("userVerification", "required")
      .put(
        "extensions",
        JSONObject().put("prf", JSONObject().put("eval", JSONObject().put("first", prfSalt)))
      )
      .apply {
        if (credentialId != null) {
          put(
            "allowCredentials",
            org.json.JSONArray().put(JSONObject().put("type", "public-key").put("id", credentialId))
          )
        }
      }
      .toString()

    return try {
      val manager = CredentialManager.create(context)
      val request = GetCredentialRequest(
        credentialOptions = listOf(GetPublicKeyCredentialOption(requestJson = options))
      )
      val credential = manager.getCredential(context, request).credential as? PublicKeyCredential
        ?: return PasskeyResult.Cancelled

      val json = JSONObject(credential.authenticationResponseJson)
      val results = json.optJSONObject("clientExtensionResults")
        ?.optJSONObject("prf")
        ?.optJSONObject("results")
        ?.optString("first")
        .orEmpty()

      if (results.isEmpty()) {
        // No bytes: either the provider ignored PRF, or this credential can only be reached through
        // the cross-device flow. Either way, do not invent bytes.
        return PasskeyResult.NeedsBrowser(json.optString("id"))
      }

      val output = Base64.getUrlDecoder().decode(results)
      if (output.size < 32) PasskeyResult.Failed(IllegalStateException("short PRF output")) else PasskeyResult.Prf(output)
    } catch (e: Exception) {
      PasskeyResult.Failed(e)
    }
  }

  private fun randomBytes(size: Int): ByteArray = ByteArray(size).also { java.security.SecureRandom().nextBytes(it) }
}
