/*
 * Turning a secret a human holds into the key that opens one envelope.
 *
 * Three suites, one shape: derive 32 bytes from the secret, then run them through HKDF bound to the
 * envelope's salt and to the account. The binding is what stops a swapped envelope: the passkey
 * envelope cannot be opened with a written code, because the GCM header carries the suite and the
 * derived key differs anyway.
 *
 * The `*WithSalt` functions are the whole derivation; the envelope-taking ones are the same call with
 * the envelope's own salt. Sealing and opening therefore cannot drift apart.
 */
package org.thoughtcrime.securesms.recovery

object RecoveryUnlock {

  private const val INFO_ROOT = "ph/recovery/v1"

  /**
   * The fixed WebAuthn PRF evaluation salt. It must never change and must never be random per device:
   * the PRF output is a function of (credential, salt), so a new salt would silently produce different
   * bytes and a restore that cannot open the envelope it was sealed with.
   */
  const val PRF_SALT_LABEL = "phone-health/recovery/v1"

  fun prfEvalSalt(): ByteArray = RecoveryKdf.sha256(PRF_SALT_LABEL.toByteArray(Charsets.UTF_8))

  fun keyFromPrfWithSalt(prfOutput: ByteArray, salt: ByteArray, aci: String): ByteArray {
    require(prfOutput.size >= 32) { "PRF output too short: ${prfOutput.size}" }
    val trimmed = if (prfOutput.size == 32) prfOutput else prfOutput.copyOfRange(0, 32)
    return RecoveryKdf.hkdf(trimmed, salt, info("passkey", aci), 32)
  }

  fun keyFromPaperCodeWithSalt(code: String, salt: ByteArray, params: KdfParams, aci: String): ByteArray {
    /* well formed, not checksum-valid: a code written on paper before the BIP-39 generator landed has
       no checksum, and it still has to open its envelope (register #5). A mistyped word fails when the
       envelope does not open, which is the check that actually decides. */
    require(PaperCode.isWellFormed(code)) { "recovery code is not ${PaperCode.WORDS} words from the list" }
    val stretched = RecoveryKdf.stretchCode(PaperCode.normalize(code), salt, params)
    return RecoveryKdf.hkdf(stretched, salt, info("paper", aci), 32)
  }

  fun keyFromTempCodeWithSalt(code: String, salt: ByteArray, params: KdfParams, aci: String): ByteArray {
    require(TempCode.isValid(code)) { "temporary code is not ${TempCode.LENGTH} characters" }
    val stretched = RecoveryKdf.stretchCode(TempCode.normalize(code), salt, params)
    return RecoveryKdf.hkdf(stretched, salt, info("temp", aci), 32)
  }

  fun keyFromPaperCode(code: String, envelope: RecoveryEnvelope): ByteArray {
    require(envelope.suite == Suite.PAPER_CODE) { "not a paper-code envelope: ${envelope.suite}" }
    val params = requireNotNull(envelope.params) { "paper-code envelope has no kdf params" }
    return keyFromPaperCodeWithSalt(code, envelope.salt, params, envelope.aci)
  }

  fun keyFromPrf(prfOutput: ByteArray, envelope: RecoveryEnvelope): ByteArray {
    require(envelope.suite == Suite.PASSKEY_PRF) { "not a passkey envelope: ${envelope.suite}" }
    return keyFromPrfWithSalt(prfOutput, envelope.salt, envelope.aci)
  }

  fun keyFromTempCode(code: String, envelope: RecoveryEnvelope): ByteArray {
    require(envelope.suite == Suite.TEMP_CODE) { "not a temporary-code envelope: ${envelope.suite}" }
    val params = requireNotNull(envelope.params) { "temporary-code envelope has no kdf params" }
    return keyFromTempCodeWithSalt(code, envelope.salt, params, envelope.aci)
  }

  /**
   * The owner's key over a peer's material. It is not derived from the passkey or the written code:
   * it is a key inside the owner's own material, so the owner can only use it after restoring
   * themselves, and a peer device never holds it.
   */
  fun escrowKey(owner: RecoveryMaterial): ByteArray =
    RecoveryKdf.hkdf(owner.escrowKey, owner.aci.toByteArray(Charsets.UTF_8), "ph/recovery/v1/escrow".toByteArray(Charsets.UTF_8), 32)

  fun keyFromOwnerEscrowWithSalt(owner: RecoveryMaterial, salt: ByteArray, aci: String): ByteArray =
    RecoveryKdf.hkdf(escrowKey(owner), salt, info("owner", aci), 32)

  fun keyFromOwnerEscrow(owner: RecoveryMaterial, envelope: RecoveryEnvelope): ByteArray {
    require(envelope.suite == Suite.OWNER_ESCROW) { "not an owner-escrow envelope: ${envelope.suite}" }
    return keyFromOwnerEscrowWithSalt(owner, envelope.salt, envelope.aci)
  }

  private fun info(kind: String, aci: String): ByteArray = "$INFO_ROOT/$kind|$aci".toByteArray(Charsets.UTF_8)
}
