/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.network.api

import org.signal.core.util.logging.Log
import org.signal.libsignal.net.RequestResult
import org.signal.libsignal.protocol.ServiceId
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import org.signal.network.websocket.WebSocketRequestMessage
import org.signal.network.websocket.WebsocketResponse
import org.signal.network.websocket.put
import org.whispersystems.signalservice.api.push.SignedPreKeyEntity
import org.whispersystems.signalservice.api.websocket.SignalWebSocket
import org.whispersystems.signalservice.internal.push.KyberPreKeyEntity
import org.whispersystems.signalservice.internal.push.PreKeyEntity
import org.whispersystems.signalservice.internal.push.PreKeyState
import java.io.IOException

/**
 * The four `KeysApiV2` setters, moved off libsignal-net's gRPC keys service and onto the
 * request-shaped path the bridge serves: `PUT /v2/keys?identity={aci|pni}` with a `PreKeyState`.
 *
 * Design: `android/BRIDGE-DESIGN.md` §2.2 and §3.4. The entity conversion is the one
 * `KeysApi.kt:50-92` already does for the Kotlin twin, so the JSON is Signal's:
 *
 * ```json
 * { "signedPreKey":       { "keyId": 1, "publicKey": "<b64>", "signature": "<b64>" },
 *   "preKeys":            [ { "keyId": 100, "publicKey": "<b64>" } ],
 *   "pqLastResortPreKey": { "keyId": 1, "publicKey": "<b64>", "signature": "<b64>" },
 *   "pqPreKeys":          [ { "keyId": 100, "publicKey": "<b64>", "signature": "<b64>" } ] }
 * ```
 *
 * Keys and signatures are base64 without padding: `PreKeyEntity`, `SignedPreKeyEntity` and
 * `KyberPreKeyEntity` serialise themselves that way, so the entities are used as-is.
 *
 * `KeysApiV2` is final, so its four setters delegate here from one-line bodies. See `PATCHES.md`.
 */
object WorkerKeyUploads {

  private val TAG = Log.tag(WorkerKeyUploads::class)

  private const val KEYS_PATH = "/v2/keys"

  /**
   * `PUT /v2/keys?identity={aci|pni}`, `identity=aci` for the ACI identity and `identity=pni` for
   * the PNI one. The server replaces the one-time prekeys it holds for that identity and upserts
   * whatever signed and last-resort prekey came with the call.
   */
  suspend fun setOneTimeEcPreKeys(
    authWebSocket: SignalWebSocket.AuthenticatedWebSocket,
    serviceIdType: ServiceId.Kind,
    preKeys: List<PreKeyRecord>
  ): RequestResult<Unit, Nothing> {
    val oneTimeKeys = preKeys.map { record -> PreKeyEntity(record.id.toLong(), record.keyPair.publicKey) }

    return upload(authWebSocket, PreKeyState(oneTimeEcPreKeys = oneTimeKeys), serviceIdType, "one-time EC prekeys (${oneTimeKeys.size})")
  }

  suspend fun setOneTimeKemPreKeys(
    authWebSocket: SignalWebSocket.AuthenticatedWebSocket,
    serviceIdType: ServiceId.Kind,
    preKeys: List<KyberPreKeyRecord>
  ): RequestResult<Unit, Nothing> {
    val oneTimeKeys = preKeys.map { record -> KyberPreKeyEntity(record.id.toLong(), record.keyPair.publicKey, record.signature) }

    return upload(authWebSocket, PreKeyState(oneTimeKyberKeys = oneTimeKeys), serviceIdType, "one-time KEM prekeys (${oneTimeKeys.size})")
  }

  suspend fun setSignedEcPreKey(
    authWebSocket: SignalWebSocket.AuthenticatedWebSocket,
    serviceIdType: ServiceId.Kind,
    preKey: SignedPreKeyRecord
  ): RequestResult<Unit, Nothing> {
    val signedPreKey = SignedPreKeyEntity(preKey.id.toLong(), preKey.keyPair.publicKey, preKey.signature)

    return upload(authWebSocket, PreKeyState(signedPreKey = signedPreKey), serviceIdType, "signed EC prekey (${preKey.id})")
  }

  suspend fun setLastResortKemPreKey(
    authWebSocket: SignalWebSocket.AuthenticatedWebSocket,
    serviceIdType: ServiceId.Kind,
    preKey: KyberPreKeyRecord
  ): RequestResult<Unit, Nothing> {
    val lastResortKey = KyberPreKeyEntity(preKey.id.toLong(), preKey.keyPair.publicKey, preKey.signature)

    return upload(authWebSocket, PreKeyState(lastResortKyberKey = lastResortKey), serviceIdType, "last-resort KEM prekey (${preKey.id})")
  }

  private suspend fun upload(
    authWebSocket: SignalWebSocket.AuthenticatedWebSocket,
    state: PreKeyState,
    serviceIdType: ServiceId.Kind,
    what: String
  ): RequestResult<Unit, Nothing> {
    val identity = when (serviceIdType) {
      ServiceId.Kind.ACI -> "aci"
      ServiceId.Kind.PNI -> "pni"
    }

    val request = WebSocketRequestMessage.put("$KEYS_PATH?identity=$identity", state)

    val response: WebsocketResponse = try {
      authWebSocket.requestSuspend(request)
    } catch (e: IOException) {
      Log.w(TAG, "Upload of $what for $identity failed in transport", e)
      return RequestResult.RetryableNetworkError(e)
    }

    return when (response.status) {
      200 -> {
        Log.i(TAG, "Uploaded $what for $identity")
        RequestResult.Success(Unit)
      }

      401 -> {
        Log.w(TAG, "Upload of $what for $identity was rejected: bad credentials")
        RequestResult.ApplicationError(IllegalStateException("The bridge rejected our credentials for a prekey upload"))
      }

      else -> {
        Log.w(TAG, "Upload of $what for $identity failed with status ${response.status}")
        RequestResult.ApplicationError(IllegalStateException("Unexpected prekey upload status ${response.status}"))
      }
    }
  }
}
