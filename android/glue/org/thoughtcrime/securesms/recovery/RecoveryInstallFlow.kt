/*
 * The install path, with the Android parts taken out.
 *
 * `RecoveryInstaller` is four lines per call: build the worker client, build the store bridge, call one
 * of these, write the result back. Everything that can go wrong in the flow itself lives here, which is
 * why the self-test runs the exact functions the installer calls instead of a lookalike.
 */
package org.thoughtcrime.securesms.recovery

import java.security.SecureRandom

object RecoveryInstallFlow {

  /** Registration: seal the material twice (passkey + paper code) and upload both. */
  fun enroll(
    material: RecoveryMaterial,
    server: RecoveryServer,
    passkeyPrf: ByteArray,
    paperCode: String,
    random: SecureRandom = SecureRandom()
  ): List<RecoveryEnvelope> = RecoveryService(server, random).enroll(material, passkeyPrf, paperCode)

  /** The written code on its own: the enrolment this build can run without a passkey ceremony. */
  fun enrollPaper(material: RecoveryMaterial, server: RecoveryServer, paperCode: String, random: SecureRandom = SecureRandom()): RecoveryEnvelope =
    RecoveryService(server, random).enrollPaper(material, paperCode)

  fun restoreWithPasskey(e164: String, server: RecoveryServer, passkeyPrf: ByteArray, random: SecureRandom = SecureRandom()): RecoveryMaterial =    RecoveryService(server, random).restoreWithPasskey(e164, passkeyPrf)

  fun restoreWithPaperCode(e164: String, server: RecoveryServer, paperCode: String, random: SecureRandom = SecureRandom()): RecoveryMaterial =
    RecoveryService(server, random).restoreWithPaperCode(e164, paperCode)

  fun restoreWithTempCode(e164: String, server: RecoveryServer, code: String, random: SecureRandom = SecureRandom()): RecoveryMaterial =
    RecoveryService(server, random).peerClaimTemp(e164, code)

  fun restoreHistory(server: RecoveryServer, material: RecoveryMaterial): List<HistoryRecord> =
    HistorySync.restore(server, material)
}
