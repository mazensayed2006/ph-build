/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.network.api

import org.json.JSONObject
import org.signal.core.models.ServiceId
import org.signal.core.util.Base64
import org.signal.core.util.logging.Log
import org.signal.libsignal.net.MismatchedDeviceException
import org.signal.libsignal.net.MultiRecipientMessageResponse
import org.signal.libsignal.net.MultiRecipientSendAuthorization
import org.signal.libsignal.net.MultiRecipientSendFailure
import org.signal.libsignal.net.RequestResult
import org.signal.libsignal.net.RequestUnauthorizedException
import org.signal.libsignal.net.SealedSendFailure
import org.signal.libsignal.net.ServiceIdNotFoundException
import org.signal.libsignal.net.SingleOutboundSealedSenderMessage
import org.signal.libsignal.net.SingleOutboundUnsealedMessage
import org.signal.libsignal.net.SyncSendFailure
import org.signal.libsignal.net.UnsealedSendFailure
import org.signal.network.crypto.SealedSenderAccess
import org.signal.network.websocket.WebSocketRequestMessage
import org.signal.network.websocket.WebsocketResponse
import org.signal.network.websocket.put
import org.whispersystems.signalservice.api.websocket.SignalWebSocket
import org.whispersystems.signalservice.internal.push.OutgoingPushMessage
import org.whispersystems.signalservice.internal.push.OutgoingPushMessageList
import java.io.IOException
import java.util.function.Supplier

/**
 * [MessageApiV2] with the three libsignal-native send calls moved onto the request path, so they go
 * over [org.whispersystems.signalservice.internal.websocket.WorkerChatConnection] to the bridge
 * instead of into libsignal-net's Rust transport.
 *
 * Design: `android/BRIDGE-DESIGN.md` §2.2. The bodies are the ones `MessageApi.kt:64` already
 * builds for the Kotlin twin, so the wire shape is Signal's, not ours: the server sees
 * `PUT /v1/messages/{destination}?story=false` with an `OutgoingPushMessageList`.
 *
 * The crypto is untouched: `contents` arrive already encrypted by `SignalServiceCipher`, one entry
 * per destination device. This class only carries the bytes.
 *
 * @param localAci resolves this account's own ACI at send time, for the sync message that the client
 *  sends to itself. It is a [Supplier] because the account is not known when the DI graph is built.
 */
class WorkerMessageApiV2(
  private val authWebSocket: SignalWebSocket.AuthenticatedWebSocket,
  private val unauthWebSocket: SignalWebSocket.UnauthenticatedWebSocket,
  private val localAci: Supplier<ServiceId>
) : MessageApiV2(authWebSocket, unauthWebSocket) {

  companion object {
    private val TAG = Log.tag(WorkerMessageApiV2::class)

    private const val MESSAGES_PATH = "/v1/messages"
  }

  /**
   * A sealed send over the bridge. There is no sealed sender here: `UNIDENTIFIED_SENDER_TRUST_ROOTS`
   * is empty and the account has no unidentified access key, so the app should never obtain a
   * [SealedSenderAccess] in the first place. If it does, the Worker answers 401, and this returns the
   * same "your access was rejected" result libsignal would, which makes
   * `IndividualMessageService` fall back to an authenticated send (design §3.7).
   */
  override suspend fun sendSealedSenderMessage(
    serviceId: ServiceId,
    timestamp: Long,
    contents: List<SingleOutboundSealedSenderMessage>,
    sealedSenderAccess: SealedSenderAccess,
    onlineOnly: Boolean,
    urgent: Boolean
  ): RequestResult<Unit, SealedSendFailure> {
    Log.w(TAG, "[$timestamp] Refusing a sealed send to $serviceId: the bridge has no sealed sender.")
    return RequestResult.NonSuccess(RequestUnauthorizedException("Sealed sender is not supported by the bridge"))
  }

  override suspend fun sendMultiRecipientMessage(
    payload: ByteArray,
    timestamp: Long,
    auth: MultiRecipientSendAuthorization,
    onlineOnly: Boolean,
    urgent: Boolean
  ): RequestResult<MultiRecipientMessageResponse, MultiRecipientSendFailure> {
    Log.w(TAG, "[$timestamp] Refusing a multi-recipient send: groups are out of scope for the bridge.")
    return RequestResult.ApplicationError(UnsupportedOperationException("Groups are not supported by the bridge"))
  }

  override suspend fun sendUnsealedSenderMessage(
    serviceId: ServiceId,
    timestamp: Long,
    contents: List<SingleOutboundUnsealedMessage>,
    onlineOnly: Boolean,
    urgent: Boolean
  ): RequestResult<Unit, UnsealedSendFailure> {
    return when (val outcome = send(serviceId, timestamp, contents, onlineOnly, urgent)) {
      is SendOutcome.Sent -> RequestResult.Success(Unit)
      is SendOutcome.Mismatched -> RequestResult.NonSuccess(outcome.exception)
      is SendOutcome.Unregistered -> RequestResult.NonSuccess(ServiceIdNotFoundException("$serviceId is not registered"))
      is SendOutcome.Network -> RequestResult.RetryableNetworkError(outcome.exception)
      is SendOutcome.Rejected -> RequestResult.ApplicationError(outcome.exception)
    }
  }

  override suspend fun sendSyncMessage(
    timestamp: Long,
    contents: List<SingleOutboundUnsealedMessage>,
    urgent: Boolean
  ): RequestResult<Unit, SyncSendFailure> {
    val aci = localAci.get()
      ?: return RequestResult.ApplicationError(IllegalStateException("No local ACI to send a sync message to"))

    return when (val outcome = send(aci, timestamp, contents, onlineOnly = false, urgent = urgent)) {
      is SendOutcome.Sent -> RequestResult.Success(Unit)
      is SendOutcome.Mismatched -> RequestResult.NonSuccess(outcome.exception)
      is SendOutcome.Unregistered -> RequestResult.ApplicationError(IllegalStateException("Our own account is not registered with the bridge"))
      is SendOutcome.Network -> RequestResult.RetryableNetworkError(outcome.exception)
      is SendOutcome.Rejected -> RequestResult.ApplicationError(outcome.exception)
    }
  }

  private suspend fun send(
    destination: ServiceId,
    timestamp: Long,
    contents: List<SingleOutboundUnsealedMessage>,
    onlineOnly: Boolean,
    urgent: Boolean
  ): SendOutcome {
    if (contents.isEmpty()) {
      Log.w(TAG, "[$timestamp] Nothing to send to $destination: no device contents.")
      return SendOutcome.Sent
    }

    val messages = contents.map { content ->
      OutgoingPushMessage(
        type = content.message.type,
        destinationDeviceId = content.deviceId,
        destinationRegistrationId = content.registrationId,
        content = Base64.encodeWithPadding(content.message.serialize())
      )
    }

    val body = OutgoingPushMessageList(
      destination = destination.toString(),
      timestamp = timestamp,
      messages = messages,
      online = onlineOnly,
      urgent = urgent
    )

    val request = WebSocketRequestMessage.put("$MESSAGES_PATH/$destination?story=false", body)

    val response: WebsocketResponse = try {
      authWebSocket.requestSuspend(request)
    } catch (e: IOException) {
      Log.w(TAG, "[$timestamp] Send to $destination failed in transport", e)
      return SendOutcome.Network(e)
    }

    return when (response.status) {
      200 -> {
        Log.d(TAG, "[$timestamp] Bridge accepted a message for $destination, devices: ${messages.map { it.destinationDeviceId }}")
        SendOutcome.Sent
      }

      // The bridge answers 401 to a send it cannot authenticate, which is also its answer to a
      // sealed send. Neither is retryable as-is.
      401 -> SendOutcome.Rejected(IllegalStateException("Bridge rejected our credentials for a send to $destination"))

      404 -> SendOutcome.Unregistered

      409, 410 -> SendOutcome.Mismatched(mismatchedDevices(destination, response))

      else -> SendOutcome.Rejected(IllegalStateException("Unexpected send status ${response.status} for $destination"))
    }
  }

  /**
   * 409 carries `{missingDevices, extraDevices}` and 410 carries `{staleDevices}`; both become one
   * [MismatchedDeviceException], which is what `IndividualMessageService` expects to rebuild sessions
   * from. Devices this build never had are simply absent, which the empty arrays say.
   */
  private fun mismatchedDevices(destination: ServiceId, response: WebsocketResponse): MismatchedDeviceException {
    val body = response.body.orEmpty()

    val missing: IntArray
    val extra: IntArray
    val stale: IntArray

    try {
      val json = JSONObject(body)
      missing = json.optJSONArray("missingDevices").toIntArray()
      extra = json.optJSONArray("extraDevices").toIntArray()
      stale = json.optJSONArray("staleDevices").toIntArray()
    } catch (e: Exception) {
      Log.w(TAG, "Could not parse a device mismatch for $destination", e)
      return MismatchedDeviceException(
        "Device mismatch on ${response.status} for $destination",
        arrayOf(MismatchedDeviceException.Entry(destination.libSignalServiceId))
      )
    }

    return MismatchedDeviceException(
      "Device mismatch on ${response.status} for $destination",
      arrayOf(MismatchedDeviceException.Entry(destination.libSignalServiceId, missing, extra, stale))
    )
  }

  private fun org.json.JSONArray?.toIntArray(): IntArray {
    if (this == null) {
      return IntArray(0)
    }

    return IntArray(length()) { index -> optInt(index) }
  }

  private sealed interface SendOutcome {
    data object Sent : SendOutcome
    data class Mismatched(val exception: MismatchedDeviceException) : SendOutcome
    data object Unregistered : SendOutcome
    data class Network(val exception: IOException) : SendOutcome
    data class Rejected(val exception: Exception) : SendOutcome
  }
}
