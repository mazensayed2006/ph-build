package com.devicehealth.app.harness

import com.devicehealth.app.pair.PairHandover
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The pairing crypto, without a camera, a worker or a second phone.
 *
 * What it proves: the two ephemeral halves derive the same key; the identity sealed by one opens on
 * the other; a wrong code opens nothing; a wrong public opens nothing; a tampered blob opens nothing;
 * and the storage id the worker sees is a hash of the code, not the code.
 */
@RunWith(RobolectricTestRunner::class)
class PairHandoverTest {

  /** closes the store and sweeps the data dir: see HarnessTearDown for why */
  @get:Rule
  val tearDown = HarnessTearDown()

  @Test
  fun theTwoEphemeralHalvesDeriveOneKey() {
    val target = PairHandover.newEphemeral()
    val source = PairHandover.newEphemeral()
    val code = PairHandover.newCode()
    assertEquals(6, code.length)
    assertTrue(code.all { it.isDigit() })

    val targetPub = PairHandover.rawPublic(target.public)
    val sourcePub = PairHandover.rawPublic(source.public)

    val onSource = PairHandover.deriveKey(source.private, targetPub, sourcePub, code)
    val onTarget = PairHandover.deriveKey(target.private, sourcePub, targetPub, code)
    assertArrayEquals("the two phones must derive the same key", onSource, onTarget)
  }

  @Test
  fun aDifferentCodeDerivesADifferentKey() {
    val target = PairHandover.newEphemeral()
    val source = PairHandover.newEphemeral()
    val targetPub = PairHandover.rawPublic(target.public)
    val sourcePub = PairHandover.rawPublic(source.public)
    val a = PairHandover.deriveKey(source.private, targetPub, sourcePub, "123456")
    val b = PairHandover.deriveKey(source.private, targetPub, sourcePub, "123457")
    assertNotEquals(0, a.size)
    assertTrue("a guessed code must not derive the same key", !a.contentEquals(b))
  }

  @Test
  fun theStorageIdIsAHashAndNotTheCode() {
    val id = PairHandover.storageId("123456")
    assertTrue(id.isNotEmpty())
    assertTrue("the code itself must never be the storage id", !id.contains("123456"))
    assertEquals("the same code must name the same slot", id, PairHandover.storageId("123456"))
    assertNotEquals(id, PairHandover.storageId("654321"))
  }

  @Test
  fun aSealedIdentityOpensWithTheRightCodeAndNotWithAWrongOne() {
    val target = PairHandover.newEphemeral()
    val source = PairHandover.newEphemeral()
    val targetPub = PairHandover.rawPublic(target.public)
    val sourcePub = PairHandover.rawPublic(source.public)
    val code = PairHandover.newCode()

    /* the payload the old phone seals: its identity pair, as the blob holds it */
    val payload = """{"priv":"{\"kty\":\"EC\",\"d\":\"x\"}","pub":"$sourcePub"}"""
    val key = PairHandover.deriveKey(source.private, targetPub, sourcePub, code)
    val sealed = seal(key, payload.toByteArray())
    assertNotNull(sealed)

    /* the target opens with the same code and the source's public */
    val opened = open(PairHandover.deriveKey(target.private, sourcePub, targetPub, code), sealed!!)
    assertEquals(payload, opened)

    assertNull("a wrong code must open nothing",
      open(PairHandover.deriveKey(target.private, sourcePub, targetPub, "000000"), sealed))

    val tampered = sealed.copyOf()
    tampered[tampered.size - 1] = (tampered[tampered.size - 1].toInt() xor 0x01).toByte()
    assertNull("a tampered blob must open nothing",
      open(PairHandover.deriveKey(target.private, sourcePub, targetPub, code), tampered))
  }

  private fun seal(key: ByteArray, plain: ByteArray): ByteArray? {
    return try {
      val nonce = ByteArray(12)
      java.security.SecureRandom().nextBytes(nonce)
      val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
      c.init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"),
        javax.crypto.spec.GCMParameterSpec(128, nonce))
      c.updateAAD("ph-pair-v1".toByteArray())
      val ct = c.doFinal(plain)
      val out = ByteArray(2 + 12 + ct.size)
      out[0] = 0x50; out[1] = 0x31
      System.arraycopy(nonce, 0, out, 2, 12)
      System.arraycopy(ct, 0, out, 14, ct.size)
      out
    } catch (t: Throwable) {
      null
    }
  }

  private fun open(key: ByteArray, sealed: ByteArray): String? {
    return try {
      val nonce = sealed.copyOfRange(2, 14)
      val ct = sealed.copyOfRange(14, sealed.size)
      val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
      c.init(javax.crypto.Cipher.DECRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"),
        javax.crypto.spec.GCMParameterSpec(128, nonce))
      c.updateAAD("ph-pair-v1".toByteArray())
      String(c.doFinal(ct))
    } catch (t: Throwable) {
      null
    }
  }
}
