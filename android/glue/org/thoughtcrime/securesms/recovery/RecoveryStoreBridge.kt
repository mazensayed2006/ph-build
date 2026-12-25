/*
 * The only file that knows both the recovery package and the ported store.
 *
 * Everything it calls was checked against the tree at `wire/stack`:
 *   AccountValues.setAci / setPni / setE164 / setServicePassword / deviceId / registrationId /
 *   pniRegistrationId / aciIdentityKey / pniIdentityKey / hasAciIdentityKey / requireAci / requirePni /
 *   requireE164 / restoreAciIdentityKeyFromBackup / restorePniIdentityKeyFromBackup / setRegistered.
 *
 * Two ordering rules the store gave for the restore:
 *   - `setProfileKey` must run **after** the account row is written (aci and e164), because it resolves
 *     `Recipient.self()`;
 *   - `restoreAccountEntropyPoolFromBackup` takes the 64-character alphanumeric pool and throws
 *     `IllegalArgumentException` on a bad length, so it is called last and its failure is allowed to
 *     surface rather than being swallowed.
 * The three device keys (`historyKey`, `escrowKey`, `dbSecret`) live in [RecoveryLocalKeys], sealed by
 * a Keystore key.
 */
package org.thoughtcrime.securesms.recovery

import android.content.Context
import org.signal.core.models.ServiceId
import org.thoughtcrime.securesms.keyvalue.SignalStore

class RecoveryStoreBridge(private val context: Context) {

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
      profileKey = ByteArray(0),
      accountEntropyPool = account.accountEntropyPoolOrNull?.value.orEmpty(),
      historyKey = local.historyKey(),
      dbSecret = local.databaseSecret(),
      escrowKey = local.escrowKey(),
      /* OURS: the pair this app seals messages and files with. Without it in the envelope a restore
         brings back an account that cannot open a single message - which is exactly what the review
         found, and what the recovery code is supposed to prevent. */
      appIdentityPriv = com.devicehealth.app.RecoveryStore.identityPrivateJwk(context).orEmpty(),
      appIdentityPub = com.devicehealth.app.IdentityKey.publicB64(context)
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

    // after the row above, because it resolves Recipient.self()
    if (material.profileKey.isNotEmpty()) account.setProfileKey(material.profileKey)

    // last, and deliberately not wrapped: a bad pool should stop the restore, not half-apply it
    if (material.accountEntropyPool.isNotEmpty()) {
      account.restoreAccountEntropyPoolFromBackup(material.accountEntropyPool)
    }

    /* OURS: the app's own key, before anything else uses it. A v1 envelope carries none, and a
       restore from one leaves this phone with whatever identity it already had. */
    if (material.appIdentityPriv.isNotEmpty() && material.appIdentityPub.isNotEmpty()) {
      val installed = com.devicehealth.app.IdentityKey.install(context, material.appIdentityPriv, material.appIdentityPub)
      if (!installed) {
        org.signal.core.util.logging.Log.w("RecoveryStoreBridge", "the app identity in the envelope did not land")
      }
    }

    local.setHistoryKey(material.historyKey)
    local.setDatabaseSecret(material.dbSecret)
    local.setEscrowKey(material.escrowKey)

    account.setRegistered(true)
  }
}
