/*
 * The only file that knows both the recovery package and the ported store.
 *
 * Not compiled in this branch. It exists to pin the mapping: what `AccountValues` holds, and which of
 * its setters a restore has to call. The identity keypairs are `IdentityKeyPair.serialize()` blobs in
 * the store, so they travel as 33-byte public + 32-byte private pairs and are rebuilt on the way back.
 */
package org.thoughtcrime.securesms.recovery

import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.ecc.Curve
import org.signal.libsignal.protocol.ecc.ECPrivateKey
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.signal.core.models.ServiceId
import java.security.SecureRandom

object RecoveryStoreBridge {

  /** Read the live account out of the store, ready to be sealed. */
  fun read(): RecoveryMaterial {
    val account = SignalStore.account
    val aciKeys = account.aciIdentityKey
    val pniKeys = account.pniIdentityKey
    return RecoveryMaterial(
      aci = account.aci.toString(),
      pni = account.pni.toString(),
      e164 = account.e164,
      servicePassword = account.servicePassword,
      deviceId = account.deviceId,
      registrationId = account.localRegistrationId,
      pniRegistrationId = account.pniRegistrationId,
      aciIdentityPublic = aciKeys.publicKey.serialize(),
      aciIdentityPrivate = aciKeys.privateKey.serialize(),
      pniIdentityPublic = pniKeys.publicKey.serialize(),
      pniIdentityPrivate = pniKeys.privateKey.serialize(),
      profileKey = SignalStore.account.profileKey?.serialize() ?: ByteArray(32),
      accountEntropyPool = account.accountEntropyPoolOrNull?.value.orEmpty(),
      historyKey = SignalStore.recovery.historyKey(),
      dbSecret = SignalStore.recovery.databaseSecret(),
      escrowKey = SignalStore.recovery.escrowKey()
    )
  }

  /**
   * Write a restored account back into the store. This is the whole point of the feature: after this
   * call the app authenticates as the same account it was before, and the local store opens with the
   * restored database secret.
   */
  fun write(material: RecoveryMaterial) {
    val account = SignalStore.account
    account.setAci(ServiceId.ACI.parseOrThrow(material.aci))
    account.setPni(ServiceId.PNI.parseOrThrow(material.pni))
    account.setE164(material.e164)
    account.setServicePassword(material.servicePassword)
    account.deviceId = material.deviceId
    account.setLocalRegistrationId(material.registrationId)
    account.setPniRegistrationId(material.pniRegistrationId)

    val aciKeys = IdentityKeyPair(
      IdentityKey(material.aciIdentityPublic),
      Curve.decodePrivatePoint(material.aciIdentityPrivate).let { ECPrivateKey(it.serialize()) }
    )
    account.setAciIdentityKeyPair(aciKeys)
    account.setPniIdentityKeyPair(
      IdentityKeyPair(
        IdentityKey(material.pniIdentityPublic),
        Curve.decodePrivatePoint(material.pniIdentityPrivate).let { ECPrivateKey(it.serialize()) }
      )
    )

    SignalStore.recovery.setHistoryKey(material.historyKey)
    SignalStore.recovery.setDatabaseSecret(material.dbSecret)
    SignalStore.recovery.setEscrowKey(material.escrowKey)
    account.setRegistered(true)
  }

  /** The escrow key of a device that is setting up a peer: created once, then part of the material. */
  fun newEscrowKey(): ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) }
}
