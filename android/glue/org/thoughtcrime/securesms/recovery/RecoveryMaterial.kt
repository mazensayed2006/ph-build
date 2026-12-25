/*
 * What a phone actually has to get back.
 *
 * Losing any one of these loses the account: the identity keypair is the account's face to the
 * network, the service password is what the bridge authenticates with, the profile key opens the
 * avatar and profile, the entropy pool is what Signal's backup layer keys on, and the history key and
 * database secret open the local store. They travel together in one sealed blob, because a partial
 * restore is a broken app.
 *
 * The attachment keys are deliberately absent. Media is sealed with a key derived from the
 * conversation, and the conversation key is derived from this material, so restoring this restores
 * media without a second escrow.
 */
package org.thoughtcrime.securesms.recovery

import java.security.SecureRandom

data class RecoveryMaterial(
  val aci: String,
  val pni: String,
  val e164: String,
  val servicePassword: String,
  val deviceId: Int,
  val registrationId: Int,
  val pniRegistrationId: Int,
  val aciIdentityPublic: ByteArray,
  val aciIdentityPrivate: ByteArray,
  val pniIdentityPublic: ByteArray,
  val pniIdentityPrivate: ByteArray,
  val profileKey: ByteArray,
  val accountEntropyPool: String,
  val historyKey: ByteArray,
  val dbSecret: ByteArray,
  /** Seals a peer's material for the owner. Part of the material, so restoring the owner restores control of every peer. */
  val escrowKey: ByteArray,
  /**
   * OURS: the app's own identity pair - the key `BodySeal` and `MediaCipher` seal every message and
   * every file with. It is not Signal's identity (that is [aciIdentityPrivate]); it is the P-256
   * pair this app made for itself.
   *
   * It travels here because the code is supposed to bring the messages back, and until v2 it did
   * not: the account came back and every message stayed locked, because the key that opens them was
   * never in the envelope. Empty in a v1 envelope, which is what an old one on the server decodes to.
   */
  val appIdentityPriv: String = "",
  val appIdentityPub: String = "",
  val createdAt: Long = System.currentTimeMillis() / 1000
) {

  fun serialize(): ByteArray = ByteWriter()
    .u8(VERSION)
    .string(aci)
    .string(pni)
    .string(e164)
    .string(servicePassword)
    .u32(deviceId)
    .u32(registrationId)
    .u32(pniRegistrationId)
    .bytes(aciIdentityPublic)
    .bytes(aciIdentityPrivate)
    .bytes(pniIdentityPublic)
    .bytes(pniIdentityPrivate)
    .bytes(profileKey)
    .string(accountEntropyPool)
    .bytes(historyKey)
    .bytes(dbSecret)
    .bytes(escrowKey)
    .string(appIdentityPriv)
    .string(appIdentityPub)
    .u64(createdAt)
    .toByteArray()

  /**
   * The key the recovery *history* snapshot is sealed with, once the material is back.
   *
   * Not the chat key, and the name used to say it was: this is HKDF over the identity private key
   * with info `ph/conversation/v1`, while every message, file and avatar is sealed with the
   * conversation key `MediaCipher` derives (`ph-conv-media-v1`, ECDH over the two identity keys).
   * The two are different keys. Anything that seals a chat message must use `MediaCipher`; this one
   * exists so one phone can hand its history to the other through the recovery material.
   */
  fun historyKey(peer: String): ByteArray {
    return RecoveryKdf.hkdf(
      ikm = aciIdentityPrivate,
      salt = RecoveryKdf.sha256(("ph/conv/v1|$aci|$peer").toByteArray(Charsets.UTF_8)),
      info = "ph/conversation/v1".toByteArray(Charsets.UTF_8),
      length = 32
    )
  }

  fun fingerprint(): String {
    val digest = RecoveryKdf.sha256(aciIdentityPublic)
    return digest.take(8).joinToString("") { "%02x".format(it) }
  }

  companion object {
    /** v2 added the app's own identity pair. A v1 envelope still parses; it just brings no key. */
    const val VERSION = 2

    /** The oldest version this build can still read. */
    const val VERSION_MIN = 1
    const val ENTROPY_POOL_LENGTH = 64
    private const val ALPHANUMERIC = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"


    private fun isValidEntropyPool(value: String): Boolean =
      value.length == ENTROPY_POOL_LENGTH && value.all { it.isLetterOrDigit() && it.code < 128 }

    fun parse(bytes: ByteArray): RecoveryMaterial {
      val reader = ByteReader(bytes)
      val version = reader.u8()
      check(version in VERSION_MIN..VERSION) { "unknown material version: $version" }
      val material = RecoveryMaterial(
        aci = reader.string(),
        pni = reader.string(),
        e164 = reader.string(),
        servicePassword = reader.string(),
        deviceId = reader.u32(),
        registrationId = reader.u32(),
        pniRegistrationId = reader.u32(),
        aciIdentityPublic = reader.bytes(),
        aciIdentityPrivate = reader.bytes(),
        pniIdentityPublic = reader.bytes(),
        pniIdentityPrivate = reader.bytes(),
        profileKey = reader.bytes(),
        accountEntropyPool = reader.string(),
        historyKey = reader.bytes(),
        dbSecret = reader.bytes(),
        escrowKey = reader.bytes(),
        /* v1 stopped here: an envelope sealed before the app key travelled in it has no pair, and a
           restore from it brings the account back and says plainly that the messages are not in it */
        appIdentityPriv = if (version >= 2) reader.string() else "",
        appIdentityPub = if (version >= 2) reader.string() else "",
        createdAt = reader.u64()
      )
      reader.expectEnd()
      check(material.accountEntropyPool.isEmpty() || isValidEntropyPool(material.accountEntropyPool)) {
        "account entropy pool must be ${ENTROPY_POOL_LENGTH} alphanumeric characters"
      }
      return material
    }

    /** Only the self-test and the enrolment path use this; the app builds it from the real store. */
    fun sample(random: SecureRandom, aci: String, e164: String): RecoveryMaterial {
      fun bytes(size: Int) = ByteArray(size).also { random.nextBytes(it) }
      return RecoveryMaterial(
        aci = aci,
        pni = "PNI:$aci",
        e164 = e164,
        servicePassword = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes(32)),
        deviceId = 1,
        registrationId = random.nextInt(16380) + 1,
        pniRegistrationId = random.nextInt(16380) + 1,
        aciIdentityPublic = byteArrayOf(0x05) + bytes(32),
        aciIdentityPrivate = bytes(32),
        pniIdentityPublic = byteArrayOf(0x05) + bytes(32),
        pniIdentityPrivate = bytes(32),
        profileKey = bytes(32),
        // 64 characters, alphanumeric: the shape the store's restoreAccountEntropyPoolFromBackup expects
        accountEntropyPool = (0 until 64).map { ALPHANUMERIC[random.nextInt(ALPHANUMERIC.length)] }.joinToString(""),
        historyKey = bytes(32),
        dbSecret = bytes(32),
        escrowKey = bytes(32)
      )
    }
  }
}
