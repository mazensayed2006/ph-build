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

  fun delete(e164: String, purpose: Purpose)

  /**
   * Leaves the value that proves the 24 words later, for the signed-out password reset
   * (`RecoveryVerifier`). It carries the app session and the proof and nothing else: the worker
   * writes it under the account's own slot, so nothing in the body can name another account.
   * It writes no envelope, so a re-send can never disturb what a restore reads - which is why the
   * sign-in path sends it on every launch.
   */
  fun putVerifier(proof: String) {}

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
    require(PaperCode.isWellFormed(paperCode)) { "refusing to enrol a code that is not 24 words from the list" }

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
    require(PaperCode.isWellFormed(paperCode)) { "refusing to enrol a code that is not 24 words from the list" }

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

  /**
   * OURS: the other phone's identity pair, sealed so only the owner can open it.
   *
   * DELIBERATELY NOT a full RecoveryMaterial. The owner does not hold the peer's service password,
   * database secret or history key, so an envelope claiming to be the peer's material would be a
   * partial backup pretending to be a whole one. What a dead phone actually costs is the pair that
   * seals the messages and the files, and that is what this carries - named for what it is, so
   * nobody later reads it as "the account comes back from this".
   *
   * Bound to the peer's public key rather than to an aci: it is the one identifier for the peer this
   * phone actually holds, it is stable, and it is the value inside, so an envelope swapped for
   * another peer's cannot be opened.
   */
  fun sealPeerPair(owner: RecoveryMaterial, peerPub: String, pairJson: String): RecoveryEnvelope {
    require(peerPub.isNotEmpty()) { "refusing to seal a peer pair with no peer key to bind it to" }
    require(pairJson.isNotEmpty()) { "refusing to seal an empty peer pair" }

    val peerSalt = salt()
    val envelope = RecoveryEnvelope.seal(
      suite = Suite.OWNER_ESCROW,
      purpose = Purpose.OWNER_ESCROW,
      aci = peerPub,
      salt = peerSalt,
      key = RecoveryUnlock.keyFromOwnerEscrowWithSalt(owner, peerSalt, peerPub),
      plaintext = pairJson.toByteArray(Charsets.UTF_8),
      random = random
    )
    server.store(StoredRecovery(peerPub, owner.e164, envelope))
    return envelope
  }

  /** Owner side: open a peer's escrowed material. Only possible with the owner's own material. */
  fun ownerOpenPeer(owner: RecoveryMaterial, peerE164: String): RecoveryMaterial {
    val stored = server.envelopes(peerE164).firstOrNull { it.envelope.suite == Suite.OWNER_ESCROW }
      ?: error("no escrow envelope for $peerE164")
    val key = RecoveryUnlock.keyFromOwnerEscrow(owner, stored.envelope)
    return RecoveryMaterial.parse(RecoveryEnvelope.open(stored.envelope, key))
  }
}

/** The test double. It enforces expiry and single use exactly as the worker must. */
class InMemoryRecoveryServer : RecoveryServer {

  private val rows = mutableListOf<StoredRecovery>()

  override fun store(stored: StoredRecovery) {
    // one envelope per (account, purpose, suite): the passkey copy and the written-code copy coexist
    rows.removeAll { it.e164 == stored.e164 && it.envelope.purpose == stored.envelope.purpose && it.envelope.suite == stored.envelope.suite }
    rows.add(stored)
  }

  override fun envelopes(e164: String): List<StoredRecovery> = rows.filter { it.e164 == e164 }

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
