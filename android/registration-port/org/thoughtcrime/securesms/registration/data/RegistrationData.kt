package org.thoughtcrime.securesms.registration.data

import org.signal.libsignal.zkgroup.profiles.ProfileKey

data class RegistrationData(
  val code: String,
  val e164: String,
  val password: String,
  val registrationId: Int,
  val profileKey: ProfileKey,
  val fcmToken: String?,
  val pniRegistrationId: Int,
  val recoveryPassword: String?,
  /**
   * OURS (bridge patch): the Basic username this registration presents, when it is not the number.
   * An account with no number presents its ACI (§3.1 of the bridge identity contract); null keeps
   * Signal's own behaviour, which is the e164.
   */
  val username: String? = null
) {
  val isNotFcm: Boolean = fcmToken.isNullOrBlank()
  val isFcm: Boolean = !isNotFcm
}
