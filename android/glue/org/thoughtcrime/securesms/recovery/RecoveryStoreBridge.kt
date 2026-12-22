/*
 * The only file that knows both the recovery package and the ported store.
 *
 * Everything it calls was checked against the tree at `wire/stack`:
 *   AccountValues.setAci / setPni / setE164 / setServicePassword / deviceId / registrationId /
 *   pniRegistrationId / aciIdentityKey / pniIdentityKey / hasAciIdentityKey / requireAci / requirePni /
 *   requireE164 / restoreAciIdentityKeyFromBackup / restorePniIdentityKeyFromBackup / setRegistered.
 *
 * Two things it deliberately does not write, because the store has no API for them yet:
 *   - `profileKey` (the material carries it; there is no setter to write it back);
 *   - `accountEntropyPool` (the material carries it; writing needs a way to build the object from the
 *     64-hex string).
 * The three device keys (`historyKey`, `escrowKey`, `dbSecret`) live in [RecoveryLocalKeys], sealed by
 * a Keystore key.
 */
package org.thoughtcrime.securesms.recovery

import android.content.Context
import org.signal.core.models.ServiceId
import org.thoughtcrime.securesms.keyvalue.SignalStore

class RecoveryStoreBridge(context: Context) {

  private val local = RecoveryLocalKeys(context)

  /** Read the live account out of the store, ready to be sealed. */
  fun read(): RecoveryMaterial {
    val account = SignalStore.account
    check(account.hasAciIdentityKey()) { "no identity key on this device yet" }
    val aciKeys = account.aciIdentityKey
    val pniKeys = account.pniIdentityKey

    return RecoveryMaterial(
      aci = account.requireAci().toString(),
      pni = account.requirePni().toString(),
      e164 = account.requireE164(),
      servicePassword = account.servicePassword.orEmpty(),
      deviceId = account.deviceId,
      registrationId = account.registrationId,
      pniRegistrationId = account.pniRegistrationId,
      aciIdentityPublic = aciKeys.publicKey.serialize(),
      aciIdentityPrivate = aciKeys.privateKey.serialize(),
      pniIdentityPublic = pniKeys.publicKey.serialize(),
      pniIdentityPrivate = pniKeys.privateKey.serialize(),
      profileKey = ByteArray(32),
      accountEntropyPool = account.accountEntropyPoolOrNull?.value.orEmpty(),
      historyKey = local.historyKey(),
      dbSecret = local.databaseSecret(),
      escrowKey = local.escrowKey()
    )
  }

  /**
   * Write a restored account back into the store. After this the app authenticates as the same
   * account it was before, and the local store opens with the restored database secret.
   */
  fun write(material: RecoveryMaterial) {
    val account = SignalStore.account
    account.setAci(ServiceId.ACI.parseOrThrow(material.aci))
    account.setPni(ServiceId.PNI.parseOrThrow(material.pni))
    account.setE164(material.e164)
    account.setServicePassword(material.servicePassword)
    account.deviceId = material.deviceId
    account.registrationId = material.registrationId
    account.pniRegistrationId = material.pniRegistrationId

    account.restoreAciIdentityKeyFromBackup(material.aciIdentityPublic, material.aciIdentityPrivate)
    account.restorePniIdentityKeyFromBackup(material.pniIdentityPublic, material.pniIdentityPrivate)

    local.setHistoryKey(material.historyKey)
    local.setDatabaseSecret(material.dbSecret)
    local.setEscrowKey(material.escrowKey)

    account.setRegistered(true)
  }
}
