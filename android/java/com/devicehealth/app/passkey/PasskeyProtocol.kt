/* OURS: the wire between the passkey routes and the Credential Manager, as pure functions.

   Two JSON documents meet here and neither is ours to invent. On the way in, the server hands out
   the WebAuthn parameters (bridge/PASSKEY-API.md sections 1 and 3) and this file passes them to the
   provider with the few normalisations the contract allows: a missing rp name, a missing resident-key
   requirement, a missing algorithm list. On the way out, the provider answers with the credential's
   JSON and this file reduces it to the five fields the two verify routes read.

   Everything here takes a string and returns a string, so it is tested on a plain JVM without a
   device, a provider or a network. Nothing here decides what a person sees: that is PasskeyText. */
package com.devicehealth.app.passkey

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** A body that is not what the contract says, found before anything is sent anywhere. */
class PasskeyFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** What an options route answered: the handle to send back on verify, and the WebAuthn parameters. */
data class PasskeyOptions(val challengeId: String, val publicKey: JsonObject)

/** What the provider produced for a registration, reduced to the fields register/verify reads. */
data class RegistrationAnswer(
  val attestationObject: String,
  val clientDataJson: String,
  val transports: List<String>
)

/** What the provider produced for an assertion, reduced to the fields login/verify reads. */
data class AssertionAnswer(
  val credentialId: String,
  val clientDataJson: String,
  val authenticatorData: String,
  val signature: String
)

object PasskeyProtocol {

  /** The name a provider files the credential under when the server sends none. */
  const val RP_NAME_FALLBACK = "Device Health"

  /** What the provider calls the credential list. The contract asks for the platform's own sheet. */
  const val CREDENTIAL_TYPE = "public-key"

  private const val ES256 = -7
  private const val RS256 = -257
  private const val DEFAULT_TIMEOUT_MS = 300000L

  private val json = Json { ignoreUnknownKeys = true }

  /** The challenge handle and the parameters, from an options answer. */
  @JvmStatic
  fun parseOptions(body: String): PasskeyOptions {
    val root = objectOf(body, "the options answer")
    val challengeId = string(root, "challengeId")
      ?: throw PasskeyFormatException("the options answer carries no challengeId")
    val publicKey = root["publicKey"] as? JsonObject
      ?: throw PasskeyFormatException("the options answer carries no publicKey")
    return PasskeyOptions(challengeId, publicKey)
  }

  /**
   * The JSON `createCredential` reads.
   *
   * The server's parameters are kept as they arrive, including the user handle it minted for this
   * account, and only the fields the contract fixes are filled in when they are missing: the rp name,
   * the resident-key requirement, the preferred user verification, the two algorithms, and the
   * `none` attestation.
   */
  @JvmStatic
  @JvmOverloads
  fun createRequestJson(publicKey: JsonObject, rpNameFallback: String = RP_NAME_FALLBACK): String {
    val challenge = required(publicKey, "challenge")
    val rp = publicKey["rp"] as? JsonObject
      ?: throw PasskeyFormatException("the options carry no rp")
    val rpId = required(rp, "id")
    val rpName = string(rp, "name") ?: rpNameFallback
    val user = publicKey["user"] as? JsonObject
      ?: throw PasskeyFormatException("the options carry no user")
    val userId = required(user, "id")
    val userName = string(user, "name") ?: "account"
    val displayName = string(user, "displayName") ?: rpName
    val selection = publicKey["authenticatorSelection"] as? JsonObject
    val params = (publicKey["pubKeyCredParams"] as? JsonArray)?.takeIf { it.isNotEmpty() } ?: defaultAlgorithms()

    return buildJsonObject {
      put("rp", buildJsonObject {
        put("id", rpId)
        put("name", rpName)
      })
      put("user", buildJsonObject {
        put("id", userId)
        put("name", userName)
        put("displayName", displayName)
      })
      put("challenge", challenge)
      put("pubKeyCredParams", params)
      put("timeout", number(publicKey, "timeout") ?: DEFAULT_TIMEOUT_MS)
      put("attestation", string(publicKey, "attestation") ?: "none")
      put("authenticatorSelection", buildJsonObject {
        put("residentKey", string(selection, "residentKey") ?: "required")
        put("requireResidentKey", bool(selection, "requireResidentKey") ?: true)
        put("userVerification", string(selection, "userVerification") ?: "preferred")
      })
      put("excludeCredentials", credentials(publicKey["excludeCredentials"]))
    }.toString()
  }

  /**
   * The JSON `getCredential` reads.
   *
   * `allowCredentials` stays exactly as the server sends it. The contract sends it empty, which is
   * what makes the ceremony discoverable: the provider offers whatever passkey this device holds for
   * the relying party, and the person picks their account on the system's own sheet.
   */
  @JvmStatic
  fun getRequestJson(publicKey: JsonObject): String {
    val challenge = required(publicKey, "challenge")
    val rpId = string(publicKey, "rpId")
      ?: throw PasskeyFormatException("the options carry no rpId")
    return buildJsonObject {
      put("challenge", challenge)
      put("rpId", rpId)
      put("timeout", number(publicKey, "timeout") ?: DEFAULT_TIMEOUT_MS)
      put("userVerification", string(publicKey, "userVerification") ?: "preferred")
      put("allowCredentials", credentials(publicKey["allowCredentials"]))
    }.toString()
  }

  /** The registration response, with every byte string rewritten canonically. */
  @JvmStatic
  fun registrationAnswer(providerJson: String): RegistrationAnswer {
    val root = objectOf(providerJson, "the registration answer")
    val response = root["response"] as? JsonObject
      ?: throw PasskeyFormatException("the registration answer carries no response")
    val transports = (response["transports"] as? JsonArray)
      ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
      ?: emptyList()
    return RegistrationAnswer(
      attestationObject = Base64Url.canonical(required(response, "attestationObject")),
      clientDataJson = Base64Url.canonical(required(response, "clientDataJSON")),
      transports = transports
    )
  }

  /** The assertion, with every byte string rewritten canonically. */
  @JvmStatic
  fun assertionAnswer(providerJson: String): AssertionAnswer {
    val root = objectOf(providerJson, "the assertion answer")
    val response = root["response"] as? JsonObject
      ?: throw PasskeyFormatException("the assertion answer carries no response")
    val credentialId = string(root, "rawId") ?: string(root, "id")
      ?: throw PasskeyFormatException("the assertion answer carries no credential id")
    return AssertionAnswer(
      credentialId = Base64Url.canonical(credentialId),
      clientDataJson = Base64Url.canonical(required(response, "clientDataJSON")),
      authenticatorData = Base64Url.canonical(required(response, "authenticatorData")),
      signature = Base64Url.canonical(required(response, "signature"))
    )
  }

  /** The body `register/verify` reads. `transports` is optional and left out when unknown. */
  @JvmStatic
  fun registerVerifyBody(challengeId: String, answer: RegistrationAnswer): String {
    return buildJsonObject {
      put("challengeId", challengeId)
      put("clientDataJSON", answer.clientDataJson)
      put("attestationObject", answer.attestationObject)
      if (answer.transports.isNotEmpty()) {
        put("transports", buildJsonArray { answer.transports.forEach { add(JsonPrimitive(it)) } })
      }
    }.toString()
  }

  /** The body `login/verify` reads. */
  @JvmStatic
  fun loginVerifyBody(challengeId: String, answer: AssertionAnswer): String {
    return buildJsonObject {
      put("challengeId", challengeId)
      put("credentialId", answer.credentialId)
      put("clientDataJSON", answer.clientDataJson)
      put("authenticatorData", answer.authenticatorData)
      put("signature", answer.signature)
    }.toString()
  }

  /** The credentials a list answer carries. A row without an id is not one and is dropped. */
  @JvmStatic
  fun credentialsFrom(body: String): List<PasskeyCredential> {
    val root = objectOf(body, "the passkey list")
    val array = root["credentials"] as? JsonArray ?: return emptyList()
    return array.mapNotNull { item ->
      val o = item as? JsonObject ?: return@mapNotNull null
      val id = string(o, "id") ?: return@mapNotNull null
      PasskeyCredential.of(id, number(o, "createdAt") ?: 0L, number(o, "lastUsedAt") ?: 0L)
    }
  }

  /** How many credentials the account has left after a removal. */
  @JvmStatic
  fun remainingFrom(body: String): Int {
    return (number(objectOf(body, "the removal answer"), "remaining") ?: 0L).toInt()
  }

  /** The body the remove route reads: the one handle, and nothing else. */
  @JvmStatic
  fun removeBody(credentialId: String): String {
    return buildJsonObject { put("credentialId", credentialId) }.toString()
  }

  /** The session `login/verify` hands back, which is the same bearer `/v1/recovery` takes. */
  @JvmStatic
  fun sessionFrom(body: String): String {
    return string(objectOf(body, "the sign-in answer"), "session")
      ?: throw PasskeyFormatException("the sign-in answer carries no session")
  }

  /** The credential id `register/verify` hands back, when it sends one. */
  @JvmStatic
  fun credentialIdFrom(body: String): String? {
    return string(objectOf(body, "the registration answer"), "credentialId")
  }

  /** Whether the status answer says this account holds a passkey. */
  @JvmStatic
  fun registeredFrom(body: String): Boolean {
    val root = objectOf(body, "the status answer")
    val registered = root["registered"] as? JsonPrimitive
    if (registered != null) return registered.contentOrNull == "true"
    return (number(root, "count") ?: 0L) > 0L
  }

  /**
   * The server's own code for a refusal: its `code` when it sends one, else its `error` text.
   * A body that is not JSON leaves this null and the status decides.
   */
  @JvmStatic
  fun refusalCode(body: String): String? {
    val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
    return string(root, "code") ?: string(root, "error")
  }

  /* ---------- the pieces ---------- */

  private fun objectOf(body: String, what: String): JsonObject {
    return try {
      json.parseToJsonElement(body).jsonObject
    } catch (e: IllegalArgumentException) {
      throw PasskeyFormatException(what + " is not a JSON object", e)
    } catch (e: IllegalStateException) {
      throw PasskeyFormatException(what + " is not a JSON object", e)
    }
  }

  private fun required(obj: JsonObject, key: String): String {
    return string(obj, key) ?: throw PasskeyFormatException("the options carry no " + key)
  }

  private fun string(obj: JsonObject?, key: String): String? {
    val element = obj?.get(key) ?: return null
    val primitive = element as? JsonPrimitive ?: return null
    return primitive.contentOrNull
  }

  private fun number(obj: JsonObject, key: String): Long? {
    return string(obj, key)?.toLongOrNull()
  }

  private fun bool(obj: JsonObject?, key: String): Boolean? {
    return string(obj, key)?.toBooleanStrictOrNull()
  }

  /** A credential descriptor list, copied item by item and empty when the server sent none. */
  private fun credentials(element: kotlinx.serialization.json.JsonElement?): JsonArray {
    val array = element as? JsonArray ?: return buildJsonArray { }
    return buildJsonArray {
      array.forEach { item ->
        val descriptor = item as? JsonObject ?: return@forEach
        val id = string(descriptor, "id") ?: return@forEach
        add(buildJsonObject {
          put("type", string(descriptor, "type") ?: CREDENTIAL_TYPE)
          put("id", Base64Url.canonical(id))
        })
      }
    }
  }

  /** ES256 first, then RS256: the two the server says it will verify. */
  private fun defaultAlgorithms(): JsonArray {
    return buildJsonArray {
      add(buildJsonObject {
        put("type", CREDENTIAL_TYPE)
        put("alg", ES256)
      })
      add(buildJsonObject {
        put("type", CREDENTIAL_TYPE)
        put("alg", RS256)
      })
    }
  }
}
