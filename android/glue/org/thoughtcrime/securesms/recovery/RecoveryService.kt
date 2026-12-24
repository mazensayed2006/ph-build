/*
 * The three flows, in one place: enrol, restore, and the owner re-provisioning a peer.
 *
 * The server is an interface because the same logic has to run against the bridge worker in the app
 * and against an in-memory store in the test. Nothing here trusts the server: it holds ciphertext and
 * it enforces the two rules it can enforce (expiry and single use), and every open is authenticated
 * on the device.
 */
package org.thoughtcrime.securesms.recovery

import java.security.SecureRandom

/** One envelope as it sits on the server. The server never sees anything but this. */
data class StoredRecovery(
  val aci: String,
  val e164: String,
  val envelope: RecoveryEnvelope
) {
  val codeId: String get() = envelope.codeId
}

interface RecoveryServer {

  fun store(stored: StoredRecovery)

  fun envelopes(e164: String): List<StoredRecovery>

  /**
   * The single unexpired temporary envelope for this account, if one exists. Fetching does not burn
   * it: the burn happens in [claimTemp] after the device has opened it, so a typo does not cost the
   * owner a new code.
   */
  fun pendingTemp(e164: String, nowSeconds: Long): StoredRecovery?

  /** Burns a temporary envelope. Answers false when it was already burned or has expired. */
  fun claimTemp(codeId: String, nowSeconds: Long): Boolean

  fun delete(e164: String, purpose: Purpose)

  /** The newest history snapshots for an account, newest first. Empty when there is none. */
  fun history(aci: String): List<Pair<Long, ByteArray>> = emptyList()

  fun putHistory(aci: String, seq: Long, blob: ByteArray) {}
}

class RecoveryService(
  private val server: RecoveryServer,
  private val random: SecureRandom = SecureRandom()
) {

  private fun salt(): ByteArray = ByteArray(RecoveryEnvelope.SALT_LEN).also { random.nextBytes(it) }

  /**
   * First setup. Two envelopes over the same material: one the passkey opens, one the paper code
   * opens. Both are uploaded; the passkey is the everyday path, the paper is the one that survives a
   * lost Google account.
   */
  fun enroll(material: RecoveryMaterial, passkeyPrf: ByteArray, paperCode: String): List<RecoveryEnvelope> {
    require(PaperCode.isValid(paperCode)) { "refusing to enrol a code that fails its checksum" }

    val plaintext = material.serialize()

    val passkeySalt = salt()
    val passkeyEnvelope = RecoveryEnvelope.seal(
      suite = Suite.PASSKEY_PRF,
      purpose = Purpose.SELF,
      aci = material.aci,
      salt = passkeySalt,
      key = RecoveryUnlock.keyFromPrfWithSalt(passkeyPrf, passkeySalt, material.aci),
      plaintext = plaintext,
      random = random
    )

    val paperSalt = salt()
    val paperEnvelope = RecoveryEnvelope.seal(
      suite = Suite.PAPER_CODE,
      purpose = Purpose.SELF,
      aci = material.aci,
      salt = paperSalt,
      key = RecoveryUnlock.keyFromPaperCodeWithSalt(paperCode, paperSalt, KdfParams.DEFAULT, material.aci),
      plaintext = plaintext,
      random = random,
      params = KdfParams.DEFAULT
    )

    val stored = listOf(passkeyEnvelope, paperEnvelope)
    stored.forEach { server.store(StoredRecovery(material.aci, material.e164, it)) }
    return stored
  }

  /**
   * The written code alone, which is the half this build can actually enrol: the passkey suite needs a
   * PRF output, and the Credential Manager in this app does not ask for one yet. Same envelope shape,
   * same purpose, same suite the restore path looks for, so a phone enrolled here restores with the
   * 24 words it shows.
   */
  fun enrollPaper(material: RecoveryMaterial, paperCode: String): RecoveryEnvelope {
    require(PaperCode.isValid(paperCode)) { "refusing to enrol a code that fails its checksum" }

    val paperSalt = salt()
    val envelope = RecoveryEnvelope.seal(
      suite = Suite.PAPER_CODE,
      purpose = Purpose.SELF,
      aci = material.aci,
      salt = paperSalt,
      key = RecoveryUnlock.keyFromPaperCodeWithSalt(paperCode, paperSalt, KdfParams.DEFAULT, material.aci),
      plaintext = material.serialize(),
      random = random,
      params = KdfParams.DEFAULT
    )
    server.store(StoredRecovery(material.aci, material.e164, envelope))
    return envelope
  }

  fun restoreWithPasskey(e164: String, passkeyPrf: ByteArray): RecoveryMaterial {    val stored = server.envelopes(e164).firstOrNull {
      it.envelope.suite == Suite.PASSKEY_PRF && it.envelope.purpose == Purpose.SELF
    } ?: error("no passkey envelope for $e164")
    val key = RecoveryUnlock.keyFromPrf(passkeyPrf, stored.envelope)
    return RecoveryMaterial.parse(RecoveryEnvelope.open(stored.envelope, key))
  }

  fun restoreWithPaperCode(e164: String, paperCode: String): RecoveryMaterial {
    val stored = server.envelopes(e164).firstOrNull {
      it.envelope.suite == Suite.PAPER_CODE && it.envelope.purpose == Purpose.SELF
    } ?: error("no written-code envelope for $e164")
    val key = RecoveryUnlock.keyFromPaperCode(paperCode, stored.envelope)
    return RecoveryMaterial.parse(RecoveryEnvelope.open(stored.envelope, key))
  }

  /** Owner side: keep the peer's material openable by the owner, and by nobody else. */
  fun ownerSealPeer(owner: RecoveryMaterial, peer: RecoveryMaterial): RecoveryEnvelope {
    val salt = salt()
    val envelope = RecoveryEnvelope.seal(
      suite = Suite.OWNER_ESCROW,
      purpose = Purpose.OWNER_ESCROW,
      aci = peer.aci,
      salt = salt,
      key = RecoveryUnlock.keyFromOwnerEscrowWithSalt(owner, salt, peer.aci),
      plaintext = peer.serialize(),
      random = random
    )
    server.store(StoredRecovery(peer.aci, peer.e164, envelope))
    return envelope
  }

  /** Owner side: open a peer's escrowed material. Only possible with the owner's own material. */
  fun ownerOpenPeer(owner: RecoveryMaterial, peerE164: String): RecoveryMaterial {
    val stored = server.envelopes(peerE164).firstOrNull { it.envelope.suite == Suite.OWNER_ESCROW }
      ?: error("no escrow envelope for $peerE164")
    val key = RecoveryUnlock.keyFromOwnerEscrow(owner, stored.envelope)
    return RecoveryMaterial.parse(RecoveryEnvelope.open(stored.envelope, key))
  }

  /**
   * Owner side: a one-hour, one-use code for a peer's device that is being set up from far away. The
   * owner's phone does the unsealing and the re-sealing; the server only stores the result, so it can
   * never mint a code of its own.
   */
  fun ownerIssueTempCode(
    owner: RecoveryMaterial,
    peerE164: String,
    nowSeconds: Long = System.currentTimeMillis() / 1000
  ): Pair<String, RecoveryEnvelope> {
    val peer = ownerOpenPeer(owner, peerE164)
    val code = TempCode.generate(random)
    val codeId = java.util.UUID.randomUUID().toString()
    val expiresAt = nowSeconds + TempCode.LIFETIME_SECONDS

    val salt = salt()
    val envelope = RecoveryEnvelope.seal(
      suite = Suite.TEMP_CODE,
      purpose = Purpose.TEMP_PROVISION,
      aci = peer.aci,
      salt = salt,
      key = RecoveryUnlock.keyFromTempCodeWithSalt(code, salt, KdfParams.DEFAULT, peer.aci),
      plaintext = peer.serialize(),
      random = random,
      params = KdfParams.DEFAULT,
      expiresAt = expiresAt,
      codeId = codeId
    )
    server.store(StoredRecovery(peer.aci, peer.e164, envelope))
    return code to envelope
  }

  /** Peer side: a fresh install with nothing but the eight characters. */
  fun peerClaimTemp(
    e164: String,
    code: String,
    nowSeconds: Long = System.currentTimeMillis() / 1000
  ): RecoveryMaterial {
    val stored = server.pendingTemp(e164, nowSeconds) ?: error("no live temporary code for $e164")
    val envelope = stored.envelope
    check(!envelope.isExpired(nowSeconds)) { "temporary code expired" }
    val key = RecoveryUnlock.keyFromTempCode(code, envelope)
    val material = RecoveryMaterial.parse(RecoveryEnvelope.open(envelope, key))
    check(server.claimTemp(envelope.codeId, nowSeconds)) { "temporary code was already used" }
    return material
  }
}

/** The test double. It enforces expiry and single use exactly as the worker must. */
class InMemoryRecoveryServer : RecoveryServer {

  private val rows = mutableListOf<StoredRecovery>()
  private val claimed = mutableSetOf<String>()

  override fun store(stored: StoredRecovery) {
    // one envelope per (account, purpose, suite): the passkey copy and the written-code copy coexist
    rows.removeAll { it.e164 == stored.e164 && it.envelope.purpose == stored.envelope.purpose && it.envelope.suite == stored.envelope.suite }
    rows.add(stored)
  }

  override fun envelopes(e164: String): List<StoredRecovery> = rows.filter { it.e164 == e164 }

  override fun pendingTemp(e164: String, nowSeconds: Long): StoredRecovery? =
    rows.firstOrNull {
      it.e164 == e164 &&
        it.envelope.suite == Suite.TEMP_CODE &&
        !it.envelope.isExpired(nowSeconds) &&
        it.envelope.codeId !in claimed
    }

  override fun claimTemp(codeId: String, nowSeconds: Long): Boolean {
    val row = rows.firstOrNull { it.envelope.codeId == codeId } ?: return false
    if (row.envelope.isExpired(nowSeconds)) return false
    return claimed.add(codeId)
  }

  override fun delete(e164: String, purpose: Purpose) {
    rows.removeAll { it.e164 == e164 && it.envelope.purpose == purpose }
  }

  private val history = mutableMapOf<String, MutableList<Pair<Long, ByteArray>>>()

  override fun history(aci: String): List<Pair<Long, ByteArray>> =
    history[aci].orEmpty().sortedByDescending { it.first }

  override fun putHistory(aci: String, seq: Long, blob: ByteArray) {
    val slots = history.getOrPut(aci) { mutableListOf() }
    slots.removeAll { it.first == seq }
    slots.add(seq to blob)
    // the worker keeps the newest two, so a torn upload never costs the history
    while (slots.size > 2) slots.removeAt(slots.minByOrNull { it.first }!!.let { slots.indexOf(it) })
  }
}
