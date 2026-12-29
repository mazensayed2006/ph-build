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
import org.signal.libsignal.protocol.IdentityKeyPair
import org.thoughtcrime.securesms.keyvalue.AccountValues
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
      /* OURS: the account's own profile key, read instead of left empty.

         This was `ByteArray(0)` - a placeholder from before the envelope carried an app key - so
         every envelope and every restore carried no profile key at all: a phone that came back was
         the same account with a profile key it had never had. `Recipient.self()` resolves the row
         the account was written into, which is the row `setProfileKey` writes back on a restore. */
      profileKey = selfProfileKey(),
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
   * This account's profile key, or empty when the store has no row for it yet.
   *
   * A phone that is mid-registration has no `self` row to read, and that is the one honest reason to
   * carry nothing - a throw here would turn an enrolment into a failed one. The trace line says it
   * happened, so a restore that comes back without a profile key can be told apart from one whose
   * envelope never held it.
   */
  private fun selfProfileKey(): ByteArray {
    return try {
      org.thoughtcrime.securesms.recipients.Recipient.self().profileKey ?: ByteArray(0)
    } catch (t: Throwable) {
      com.devicehealth.app.Trace.mark("recovery.profile-key.unreadable " + t.javaClass.simpleName)
      ByteArray(0)
    }
  }

  /**
   * OURS: why the last [ensureAciIdentity] could not leave a usable pair, in the words the screen has
   * room for. "" when it could.
   *
   * A refusal that says only "identity" costs a build. The device run of 6fa39531 ended on "The chat
   * is not ready yet (identity)" on both phones, and nothing on the phone said which of the three
   * cases it was or what threw - the sentence named the step and not the cause.
   */
  @Volatile
  var aciIdentityFailure: String = ""
    private set

  /**
   * OURS: Signal's account identity, made sure of before anything reads it.
   *
   * Registration reads this pair before it writes it. `AccountValues.aciIdentityKey` requires the
   * public blob and then reads both halves as non-null, and on a phone that has never registered
   * there is neither - so the read threw `NullPointerException: no message` from inside the store,
   * which reached the screen as "The chat is not ready yet (registration: ...)". Nothing in our
   * sign-in path ever wrote the pair: `generateAciIdentityKeyIfNecessary` was called from nowhere in
   * our path, and `restoreAciIdentityKeyFromBackup` only from a restore.
   *
   * Three cases, one place:
   *   - a pair is given (a restore, or a pair this phone adopted): it is written as it is, so the
   *     restore and the second phone take the same path and the key is the account's, not a new one;
   *   - the store says the pair is set and the read still fails: the two blobs are not a pair, and
   *     `generateAciIdentityKeyIfNecessary` would return early on the public half alone, so a whole
   *     pair is written here instead of leaving the getter to throw for ever;
   *   - nothing is set: one is generated, exactly as registration would have done.
   *
   * @return true when a usable pair is on this phone afterwards, whether it was written now or was
   *         already there.
   */
  fun ensureAciIdentity(publicKey: ByteArray = ByteArray(0), privateKey: ByteArray = ByteArray(0)): Boolean {
    val account = SignalStore.account
    aciIdentityFailure = ""
    if (hasAciPair(account)) return true
    try {
      if (publicKey.isNotEmpty() && privateKey.isNotEmpty()) {
        account.restoreAciIdentityKeyFromBackup(publicKey, privateKey)
        com.devicehealth.app.Trace.mark("identity.aci.adopted")
      } else if (account.hasAciIdentityKey()) {
        val key = IdentityKeyPair.generate()
        account.restoreAciIdentityKeyFromBackup(key.publicKey.serialize(), key.privateKey.serialize())
        com.devicehealth.app.Trace.mark("identity.aci.repaired")
      } else {
        account.generateAciIdentityKeyIfNecessary()
        com.devicehealth.app.Trace.mark("identity.aci.generated")
      }
    } catch (t: Throwable) {
      com.devicehealth.app.Trace.fail("identity.aci.ensure", t)
      aciIdentityFailure = t.javaClass.simpleName + ": " + (t.message ?: "no message")
      return false
    }
    if (!hasAciPair(account)) {
      aciIdentityFailure = "no pair after write"
      com.devicehealth.app.Trace.mark("identity.aci.still-missing")
      return false
    }
    return true
  }

  /** True when both halves of the account identity can actually be read. */
  private fun hasAciPair(account: AccountValues): Boolean {
    return try {
      account.hasAciIdentityKey() && account.aciIdentityKey.privateKey.serialize().isNotEmpty()
    } catch (t: Throwable) {
      /* the read itself is the thing that failed on the emulator, and it used to be swallowed here:
         a store that says the pair is set and will not give it up looked exactly like an empty one */
      com.devicehealth.app.Trace.mark("identity.aci.read-failed " + t.javaClass.simpleName)
      false
    }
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
