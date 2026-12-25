/* OURS: the two JSON documents, checked where they can be checked without a device.

   The input on the way in is what the options routes send (bridge/PASSKEY-API.md sections 1 and 3),
   the input on the way out is what the Credential Manager answers, and the output is what the verify
   routes read. Nothing here is a guess about the shapes: each sample is the contract's own example. */
package com.devicehealth.app.passkey

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PasskeyProtocolTest {

  private val challenge = "Y2hhbGxlbmdlLWZvci10aGUtcGFzc2tleQ"
  private val userHandle = "dXNlci1oYW5kbGU"
  private val credentialId = "Y3JlZGVudGlhbC1pZA"

  private fun registerOptions(
    rpName: String? = "Device Health",
    userHandleValue: String? = userHandle,
    withAlgorithms: Boolean = true,
    withSelection: Boolean = true
  ): String {
    val name = if (rpName == null) "" else "\"name\":\"" + rpName + "\","
    val user = if (userHandleValue == null) {
      "{\"name\":\"account\",\"displayName\":\"Device Health\"}"
    } else {
      "{\"id\":\"" + userHandleValue + "\",\"name\":\"account\",\"displayName\":\"Device Health\"}"
    }
    val algorithms = if (withAlgorithms) {
      "\"pubKeyCredParams\":[{\"type\":\"public-key\",\"alg\":-7},{\"type\":\"public-key\",\"alg\":-257}],"
    } else {
      ""
    }
    val selection = if (withSelection) {
      "\"authenticatorSelection\":{\"residentKey\":\"required\",\"requireResidentKey\":true,\"userVerification\":\"preferred\"},"
    } else {
      ""
    }
    return "{\"challengeId\":\"opaque-handle\",\"publicKey\":{" +
      "\"challenge\":\"" + challenge + "\"," +
      "\"rp\":{" + name + "\"id\":\"rp.example\"}," +
      "\"user\":" + user + "," +
      algorithms + selection +
      "\"timeout\":300000,\"attestation\":\"none\"," +
      "\"excludeCredentials\":[{\"type\":\"public-key\",\"id\":\"" + credentialId + "\"}]}}"
  }

  private fun loginOptions(allow: String = "[]"): String {
    return "{\"challengeId\":\"handle\",\"publicKey\":{" +
      "\"challenge\":\"" + challenge + "\",\"rpId\":\"rp.example\",\"timeout\":300000," +
      "\"userVerification\":\"preferred\",\"allowCredentials\":" + allow + "}}"
  }

  private fun publicKeyOf(body: String) = PasskeyProtocol.parseOptions(body).publicKey

  @Test
  fun parseOptionsReadsTheHandleAndTheParameters() {
    val options = PasskeyProtocol.parseOptions(registerOptions())
    assertEquals("opaque-handle", options.challengeId)
    assertEquals("rp.example", options.publicKey["rp"]!!.jsonObject["id"]!!.jsonPrimitive.content)
  }

  @Test
  fun parseOptionsRefusesAnAnswerWithoutAHandle() {
    assertThrows(PasskeyFormatException::class.java) {
      PasskeyProtocol.parseOptions("{\"publicKey\":{}}")
    }
  }

  @Test
  fun parseOptionsRefusesSomethingThatIsNotJson() {
    assertThrows(PasskeyFormatException::class.java) { PasskeyProtocol.parseOptions("not json") }
  }

  @Test
  fun createRequestKeepsTheServersUserHandle() {
    val json = Json.parseToJsonElement(PasskeyProtocol.createRequestJson(publicKeyOf(registerOptions()))).jsonObject
    assertEquals(userHandle, json["user"]!!.jsonObject["id"]!!.jsonPrimitive.content)
    assertEquals(challenge, json["challenge"]!!.jsonPrimitive.content)
    assertEquals("rp.example", json["rp"]!!.jsonObject["id"]!!.jsonPrimitive.content)
  }

  @Test
  fun createRequestFallsBackForAMissingRelyingPartyName() {
    val json = Json.parseToJsonElement(PasskeyProtocol.createRequestJson(publicKeyOf(registerOptions(rpName = null)))).jsonObject
    assertEquals(PasskeyProtocol.RP_NAME_FALLBACK, json["rp"]!!.jsonObject["name"]!!.jsonPrimitive.content)
  }

  @Test
  fun createRequestAsksForADiscoverableCredentialWithPreferredVerification() {
    val json = Json.parseToJsonElement(PasskeyProtocol.createRequestJson(publicKeyOf(registerOptions()))).jsonObject
    val selection = json["authenticatorSelection"]!!.jsonObject
    assertEquals("required", selection["residentKey"]!!.jsonPrimitive.content)
    assertEquals("true", selection["requireResidentKey"]!!.jsonPrimitive.content)
    assertEquals("preferred", selection["userVerification"]!!.jsonPrimitive.content)
    assertEquals("none", json["attestation"]!!.jsonPrimitive.content)
  }

  @Test
  fun createRequestFillsInTheAlgorithmListAndTheSelection() {
    val json = Json.parseToJsonElement(
      PasskeyProtocol.createRequestJson(publicKeyOf(registerOptions(withAlgorithms = false, withSelection = false)))
    ).jsonObject
    assertEquals(2, json["pubKeyCredParams"]!!.let { (it as kotlinx.serialization.json.JsonArray).size })
    assertEquals("required", json["authenticatorSelection"]!!.jsonObject["residentKey"]!!.jsonPrimitive.content)
  }

  @Test
  fun createRequestRefusesParametersWithoutAUserHandle() {
    assertThrows(PasskeyFormatException::class.java) {
      PasskeyProtocol.createRequestJson(publicKeyOf(registerOptions(userHandleValue = null)))
    }
  }

  @Test
  fun getRequestLeavesAnEmptyAllowListEmpty() {
    val json = Json.parseToJsonElement(PasskeyProtocol.getRequestJson(publicKeyOf(loginOptions()))).jsonObject
    val allow = json["allowCredentials"] as kotlinx.serialization.json.JsonArray
    assertTrue(allow.isEmpty())
    assertEquals("rp.example", json["rpId"]!!.jsonPrimitive.content)
  }

  @Test
  fun getRequestKeepsTheIdsTheServerNamed() {
    val one = "[{\"type\":\"public-key\",\"id\":\"" + credentialId + "\"}]"
    val json = Json.parseToJsonElement(PasskeyProtocol.getRequestJson(publicKeyOf(loginOptions(one)))).jsonObject
    val allow = json["allowCredentials"] as kotlinx.serialization.json.JsonArray
    assertEquals(1, allow.size)
    assertEquals(credentialId, (allow[0] as kotlinx.serialization.json.JsonObject)["id"]!!.jsonPrimitive.content)
  }

  @Test
  fun registrationAnswerCanonicalisesTheByteStrings() {
    val provider = "{\"id\":\"" + credentialId + "\",\"rawId\":\"" + credentialId + "\",\"type\":\"public-key\"," +
      "\"response\":{\"clientDataJSON\":\"Y2xpZW50\",\"attestationObject\":\"YXR0ZXN0\",\"transports\":[\"internal\",\"hybrid\"]}}"
    val answer = PasskeyProtocol.registrationAnswer(provider)
    assertEquals("Y2xpZW50", answer.clientDataJson)
    assertEquals("YXR0ZXN0", answer.attestationObject)
    assertEquals(listOf("internal", "hybrid"), answer.transports)
  }

  @Test
  fun registrationAnswerRefusesAnAnswerWithNothingInIt() {
    assertThrows(PasskeyFormatException::class.java) {
      PasskeyProtocol.registrationAnswer("{\"response\":{\"clientDataJSON\":\"Y2xpZW50\"}}")
    }
  }

  @Test
  fun assertionAnswerPrefersTheRawId() {
    val provider = "{\"id\":\"a\",\"rawId\":\"" + credentialId + "\",\"type\":\"public-key\"," +
      "\"response\":{\"clientDataJSON\":\"Y2xpZW50\",\"authenticatorData\":\"YXV0aA\",\"signature\":\"c2ln\"}}"
    val answer = PasskeyProtocol.assertionAnswer(provider)
    assertEquals(credentialId, answer.credentialId)
    assertEquals("YXV0aA", answer.authenticatorData)
    assertEquals("c2ln", answer.signature)
  }

  @Test
  fun verifyBodiesCarryTheContractsKeys() {
    val registration = PasskeyProtocol.registerVerifyBody(
      "handle",
      RegistrationAnswer("YXR0ZXN0", "Y2xpZW50", listOf("internal"))
    )
    val registerJson = Json.parseToJsonElement(registration).jsonObject
    assertEquals("handle", registerJson["challengeId"]!!.jsonPrimitive.content)
    assertEquals("YXR0ZXN0", registerJson["attestationObject"]!!.jsonPrimitive.content)
    assertEquals("Y2xpZW50", registerJson["clientDataJSON"]!!.jsonPrimitive.content)
    assertTrue(registration.contains("transports"))

    val login = PasskeyProtocol.loginVerifyBody(
      "handle",
      AssertionAnswer(credentialId, "Y2xpZW50", "YXV0aA", "c2ln")
    )
    val loginJson = Json.parseToJsonElement(login).jsonObject
    assertEquals(credentialId, loginJson["credentialId"]!!.jsonPrimitive.content)
    assertEquals("YXV0aA", loginJson["authenticatorData"]!!.jsonPrimitive.content)
    assertEquals("c2ln", loginJson["signature"]!!.jsonPrimitive.content)
    assertFalse(login.contains("transports"))
  }

  @Test
  fun sessionAndCredentialIdComeOutOfTheVerifyAnswers() {
    assertEquals("session-token", PasskeyProtocol.sessionFrom("{\"ok\":true,\"session\":\"session-token\"}"))
    assertEquals(credentialId, PasskeyProtocol.credentialIdFrom("{\"ok\":true,\"credentialId\":\"" + credentialId + "\"}"))
    assertThrows(PasskeyFormatException::class.java) { PasskeyProtocol.sessionFrom("{\"ok\":true}") }
  }

  @Test
  fun refusalCodePrefersTheCodeAndFallsBackToTheErrorText() {
    assertEquals("expired", PasskeyProtocol.refusalCode("{\"error\":\"unauthorized\",\"code\":\"expired\"}"))
    assertEquals("already registered", PasskeyProtocol.refusalCode("{\"error\":\"already registered\"}"))
    assertNull(PasskeyProtocol.refusalCode("not json"))
  }

  @Test
  fun failuresFollowTheStatusAndTheCode() {
    assertEquals(PasskeyFailure.EXPIRED, PasskeyFailure.of(401, "expired"))
    assertEquals(PasskeyFailure.UNAUTHORIZED, PasskeyFailure.of(401, "unauthorized"))
    assertEquals(PasskeyFailure.UNAUTHORIZED, PasskeyFailure.of(401, null))
    assertEquals(PasskeyFailure.ALREADY_REGISTERED, PasskeyFailure.of(409, "already registered"))
    assertEquals(PasskeyFailure.BAD_REQUEST, PasskeyFailure.of(400, "bad request"))
    assertEquals(PasskeyFailure.COUNTER_REGRESSION, PasskeyFailure.of(401, "counter regression"))
    assertEquals(PasskeyFailure.UNKNOWN_CREDENTIAL, PasskeyFailure.of(401, "unknown credential"))
    assertEquals(PasskeyFailure.NETWORK, PasskeyFailure.of(502, null))
  }
}
