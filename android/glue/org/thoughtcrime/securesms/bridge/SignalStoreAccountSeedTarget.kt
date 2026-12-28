/*
 * The binding of [AccountSeedTarget] to the real store.
 *
 * `AccountValues` is in the tree (`bubble-port/.../keyvalue/AccountValues.kt`, byte identical to
 * 8.40.2; branch `bridge/store` moves it to `keyvalue-port`), and it exposes exactly what the seed
 * needs: `setAci(ACI)`, `setPni(PNI)`, `setE164(String)`, `setServicePassword(String)`,
 * `var deviceId`, `setRegistered(Boolean)` and the `isRegistered` flag.
 *
 * These are the same values `ApplicationDependencyProvider.DynamicCredentialsProvider` reads back
 * (`SignalStore.account.getAci()/getPni()/getE164()/getServicePassword()/getDeviceId()`), so seeding
 * here is what makes the transport authenticate as the bridge account.
 */

package org.thoughtcrime.securesms.bridge

import org.signal.core.models.ServiceId
import org.thoughtcrime.securesms.keyvalue.SignalStore

class SignalStoreAccountSeedTarget : AccountSeedTarget {

  override fun isRegistered(): Boolean = SignalStore.account.isRegistered

  /* the raw uuid, not `toString()`: a PNI prints as "PNI:<uuid>", and the link names plain uuids */
  override fun aci(): String? = SignalStore.account.aci?.rawUuid?.toString()

  override fun pni(): String? = SignalStore.account.pni?.rawUuid?.toString()

  /* a blank value is "no number": it is what the writer above refuses to store, and what an older
     build may have left behind - both read as null so the comparison has one spelling for it */
  override fun e164(): String? = SignalStore.account.e164?.takeIf { it.isNotBlank() }

  override fun setAci(aci: String) {
    SignalStore.account.setAci(ServiceId.ACI.parseOrThrow(aci))
  }

  override fun setPni(pni: String) {
    SignalStore.account.setPni(ServiceId.PNI.parseOrThrow(pni))
  }

  override fun setE164(e164: String) {
    /* A blank number is "no number", not a number that is empty. Writing "" made every downstream
       `e164 == null` test believe this account has one, and the first E164 parser threw. An account
       created without a number leaves the key unset. */
    if (e164.isBlank()) return
    SignalStore.account.setE164(e164)
  }

  override fun setServicePassword(password: String) {
    SignalStore.account.setServicePassword(password)
  }

  override fun setDeviceId(deviceId: Int) {
    SignalStore.account.deviceId = deviceId
  }

  override fun setRegistered(registered: Boolean) {
    SignalStore.account.setRegistered(registered)
  }
}
