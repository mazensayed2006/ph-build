package com.devicehealth.app.harness

import com.devicehealth.app.PeerPublic
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.Base64

/**
 * OURS. The other phone's public key, in whatever shape the worker answered with.
 *
 * This is the parse that took the app down for an afternoon: `key failed IllegalArgumentException`,
 * media unsealable, and no way to tell a base64url value from a DER key from a 64-byte point. These
 * pin that each of those reads, that they all read to the SAME key, and that a value that is none of
 * them says so in words a person can act on.
 */
class PeerPublicTest {

  private val point: ECPublicKey = run {
    val gen = KeyPairGenerator.getInstance("EC")
    gen.initialize(ECGenParameterSpec("secp256r1"))
    gen.generateKeyPair().public as ECPublicKey
  }

  private fun fixed(v: BigInteger): ByteArray {
    val raw = v.toByteArray()
    val out = ByteArray(32)
    val from = maxOf(0, raw.size - 32)
    val len = minOf(32, raw.size)
    System.arraycopy(raw, from, out, 32 - len, len)
    return out
  }

  /** 0x04 | X | Y: what this build publishes, and what the old parse insisted on. */
  private fun uncompressed(): ByteArray {
    val w = point.w
    val out = ByteArray(65)
    out[0] = 0x04
    System.arraycopy(fixed(w.affineX), 0, out, 1, 32)
    System.arraycopy(fixed(w.affineY), 0, out, 33, 32)
    return out
  }

  /** 0x02/0x03 | X: the parity of Y is the whole of what is dropped. */
  private fun compressed(): ByteArray {
    val w = point.w
    val out = ByteArray(33)
    out[0] = if (w.affineY.testBit(0)) 0x03 else 0x02
    System.arraycopy(fixed(w.affineX), 0, out, 1, 32)
    return out
  }

  private fun b64(raw: ByteArray) = Base64.getEncoder().encodeToString(raw)
  private fun b64url(raw: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(raw)

  /** The same key, whichever of these arrived. */
  private fun assertSameKey(wire: String) {
    val parsed = PeerPublic.parse(wire)
    assertArrayEquals("$wire did not read to the same point", uncompressed(), rawOf(parsed))
  }

  private fun rawOf(key: java.security.PublicKey): ByteArray {
    val w = (key as ECPublicKey).w
    val out = ByteArray(65)
    out[0] = 0x04
    System.arraycopy(fixed(w.affineX), 0, out, 1, 32)
    System.arraycopy(fixed(w.affineY), 0, out, 33, 32)
    return out
  }

  @Test
  fun whatThisBuildPublishes() = assertSameKey(b64(uncompressed()))

  /** The one that broke: URL-safe base64, unpadded, which `Base64.getDecoder()` refuses. */
  @Test
  fun urlSafeBase64() = assertSameKey(b64url(uncompressed()))

  /** A value that has been through a store comes back as text: spaces, newlines, quotes and all. */
  @Test
  fun base64WithWhitespaceAndQuotes() {
    val spaced = b64(uncompressed()).chunked(16).joinToString("\n")
    assertSameKey(spaced)
    assertSameKey("  \"" + b64(uncompressed()) + "\"\n")
  }

  @Test
  fun standardBase64WithoutPadding() {
    /* 64-byte input leaves no padding; 65 bytes pads to 88, so strip the '=' to prove it is read */
    assertSameKey(b64(uncompressed()).trimEnd('='))
  }

  /** X | Y with no 0x04 in front. */
  @Test
  fun thePointWithoutItsPrefix() = assertSameKey(b64(uncompressed().copyOfRange(1, 65)))

  /** A compressed point: 33 bytes, and Y comes back from the curve. */
  @Test
  fun compressedPoint() = assertSameKey(b64(compressed()))

  /** SubjectPublicKeyInfo: `KeyPair.getPublic().getEncoded()`. */
  @Test
  fun derPublicKey() = assertSameKey(b64(point.encoded))

  /** A JWK, which is how the page kept its half. */
  @Test
  fun aJwkObject() {
    val w = point.w
    val jwk = "{\"kty\":\"EC\",\"crv\":\"P-256\",\"x\":\"" +
      Base64.getUrlEncoder().withoutPadding().encodeToString(fixed(w.affineX)) + "\",\"y\":\"" +
      Base64.getUrlEncoder().withoutPadding().encodeToString(fixed(w.affineY)) + "\"}"
    assertSameKey(jwk)
  }

  /** A wrapper object around the value. */
  @Test
  fun aWrappedValue() {
    assertSameKey("{\"pub\":\"" + b64(uncompressed()) + "\"}")
    assertSameKey("{\"key\":\"" + b64(uncompressed()) + "\"}")
  }

  /** And the same key from every shape derives the same secret, which is the point of parsing it. */
  @Test
  fun everyShapeDerivesTheSameSecret() {
    val mine = run {
      val gen = KeyPairGenerator.getInstance("EC")
      gen.initialize(ECGenParameterSpec("secp256r1"))
      gen.generateKeyPair()
    }
    val ka = javax.crypto.KeyAgreement.getInstance("ECDH")
    ka.init(mine.private)
    ka.doPhase(PeerPublic.parse(b64url(compressed())), true)
    val one = ka.generateSecret()

    val ka2 = javax.crypto.KeyAgreement.getInstance("ECDH")
    ka2.init(mine.private)
    ka2.doPhase(PeerPublic.parse(b64(uncompressed())), true)
    assertArrayEquals(one, ka2.generateSecret())

    val ka3 = javax.crypto.KeyAgreement.getInstance("ECDH")
    ka3.init(mine.private)
    ka3.doPhase(PeerPublic.parse(b64(point.encoded)), true)
    assertArrayEquals(one, ka3.generateSecret())
  }

  /**
   * What this phone publishes is the same string whatever its own blob held, and it is the shape the
   * worker's `POST /api/keys` accepts (`[A-Za-z0-9+/=]{40,200}`) - otherwise the publish is a 400
   * nobody sees and the other phone has no key at all.
   */
  @Test
  fun thePublishedShapeIsTheSameFromEveryInput() {
    val expected = b64(uncompressed())
    assertEquals(expected, PeerPublic.canonical(b64(uncompressed())))
    assertEquals(expected, PeerPublic.canonical(b64url(uncompressed())))
    assertEquals(expected, PeerPublic.canonical(b64(compressed())))
    assertEquals(expected, PeerPublic.canonical(b64(point.encoded)))
    assertEquals(expected, PeerPublic.canonical("{\"pub\":\"" + b64url(uncompressed()) + "\"}"))
    assertTrue("the worker refuses anything outside its pattern", expected.matches(Regex("^[A-Za-z0-9+/=]{40,200}$")))
  }

  /**
   * The shape this phone publishes, over three hundred keys rather than one.
   *
   * This is the `400 bad key` the driver recorded on a real install: `pub:89c/not-base64` and
   * `pub:91c/not-base64` - a valid 88-character point with one or three characters after it, so the
   * whole string is not base64 at all and the worker refused it. One key would not have caught it;
   * three hundred says the export is always 88 characters, decodes to 65 bytes and starts 0x04.
   */
  @Test
  fun thePublishedValueIsAlwaysEightyEightCharacters() {
    val gen = KeyPairGenerator.getInstance("EC")
    gen.initialize(ECGenParameterSpec("secp256r1"))
    repeat(300) {
      val raw = PeerPublic.raw(gen.generateKeyPair().public as ECPublicKey)
      val wire = PeerPublic.canonical(b64(raw))
      assertEquals("not 88 characters: $wire", 88, wire.length)
      val decoded = Base64.getDecoder().decode(wire)
      assertEquals("not 65 bytes", 65, decoded.size)
      assertEquals("does not start 0x04", 0x04.toByte(), decoded[0])
      assertArrayEquals(raw, decoded)
    }
  }

  /** Junk on the end of a point: the point is still in there, and it is the same point. */
  @Test
  fun aPointWithJunkOnTheEndIsStillTheSameKey() {
    val clean = b64(uncompressed())
    assertEquals(88, clean.length)
    for (junk in listOf(".", "!", "%", "...", "\u00a0", " . ")) {
      assertEquals("junk '$junk' changed the key", clean, PeerPublic.canonical(clean + junk))
      assertSameKey(clean + junk)
    }
  }

  /**
   * The shape the device actually had: an UNPADDED point with two characters after it.
   *
   * 65 bytes is 88 characters in base64 with its padding and 87 without, so 87 + 2 = 89 - and the
   * scan used to stop at 88, which is the one length that decodes to 66 bytes. The phone logged
   * `pub:89c/not-base64`, refused to publish, and the worker kept a key from another identity: every
   * body and file failed with "wrong key" in both directions (25 Dec 22:29).
   */
  @Test
  fun anUnpaddedPointWithJunkAfterItIsRead() {
    val clean = b64(uncompressed())
    val unpadded = clean.trimEnd('=')
    assertEquals("the point is 87 characters without padding", 87, unpadded.length)

    for (junk in listOf("*", "**", "****")) {
      val wire = unpadded + junk
      val back = java.util.Base64.getEncoder().encodeToString(PeerPublic.raw(PeerPublic.parse(wire)))
      assertEquals("trailing junk after an unpadded point: $wire", clean, back)
    }
  }

  /**
   * The shape the phone actually held: a 64-byte X|Y point (no 0x04) with a character after it.
   *
   * 64 bytes is 88 base64 characters with padding, so 88 + 1 junk = 89 - the length in the log. The
   * page wrote the point without its prefix, and the reader must still find it: 88 characters is not
   * "a truncated 65-byte point", it is a complete X|Y, and it decodes to exactly 64 bytes.
   */
  @Test
  fun anXyPointWithJunkAfterItIsRead() {
    val clean = b64(uncompressed())
    val xy = java.util.Base64.getEncoder().encodeToString(java.util.Base64.getDecoder().decode(clean).copyOfRange(1, 65))
    assertEquals("X|Y is 88 characters with padding", 88, xy.length)

    for (junk in listOf("*", "**", "****")) {
      val back = java.util.Base64.getEncoder().encodeToString(PeerPublic.raw(PeerPublic.parse(xy + junk)))
      assertEquals("trailing junk after X|Y: $xy$junk", clean, back)
    }
  }

  /**
   * A point cut short is not a point.
   *
   * Dropping the end of a value must not become "any short prefix will do": a 65-byte point with its
   * last character missing decodes to 65 bytes with a garbage final byte, which is not on the curve,
   * and `point()` refuses it. This is the case the mime decoder got wrong.
   */
  @Test
  fun aTruncatedPointIsRefused() {
    val clean = b64(uncompressed())
    val cut = clean.substring(0, 86)
    assertTrue(try { PeerPublic.parse(cut); false } catch (t: Throwable) { true })
  }

  /**
   * The 89-character value, repaired by asking the private half which point is right.
   *
   * 89 characters is one more than any base64 length allows, and both ends look like the real thing,
   * so the text cannot say which character is the extra one. The private key can: only the deletion
   * that leaves a point with this phone's X coordinate is the value. Here the extra character is
   * inserted at the front, in the middle and at the end - all three are found, and no other position
   * matches.
   */
  @Test
  fun aValueWithOneCharacterTooManyIsRepairedFromThePrivateHalf() {
    val clean = b64(uncompressed())
    val x = java.util.Base64.getDecoder().decode(clean).copyOfRange(1, 33)

    for (at in listOf(0, 1, 40, 86, 88)) {
      val broken = clean.substring(0, at) + "B" + clean.substring(at)
      assertEquals("one character too many at $at", 89, broken.length)
      assertEquals("repaired at $at", clean, PeerPublic.repairByX(broken, x))
    }

    /* and a value that is not this phone's point is not "repaired" into one: with a different X
       there is nothing to match, so the caller keeps its own failure */
    val otherX = x.copyOf()
    otherX[0] = (otherX[0] + 1).toByte()
    assertEquals("another key's X matches nothing", "",
      PeerPublic.repairByX(clean.substring(0, 40) + "B" + clean.substring(40), otherX))
  }

  /**
   * Junk in the MIDDLE is not repaired, on purpose.
   *
   * The tolerance is for a point with something appended - the `pub:89c` and `pub:91c` rows. A decoder
   * that skipped non-alphabet characters anywhere would turn a blob corrupted in the middle into a
   * different valid point, and this phone would publish a key it does not hold: the one failure in
   * this area that is fatal, because everything the other phone sends would be sealed to it.
   */
  @Test
  fun junkInTheMiddleIsNotRepaired() {
    val clean = b64(uncompressed())
    val broken = clean.substring(0, 40) + "!" + clean.substring(40)
    assertTrue(try { PeerPublic.parse(broken); false } catch (t: Throwable) { true })
  }

  /** A value that is none of these says what it got, instead of throwing a bare class name. */
  @Test
  fun somethingElseSaysWhatItWas() {
    val failed = try {
      PeerPublic.parse("not a key at all !!"); null
    } catch (t: Throwable) {
      t
    }
    assertTrue(failed is IllegalArgumentException)
    assertTrue("the message names the length and the first byte: " + failed!!.message,
      failed.message!!.contains("bytes, first 0x") || failed.message!!.contains("not base64"))

    /* and the row that goes to the worker says the same in one line */
    /* the length is of the value after whitespace is stripped, which is what base64 sees */
    /* the ends travel with the row, so a value that does not read can be recognised from the log
       without ever writing a key to it */
    val row = PeerPublic.describe("not a key at all !!")
    assertTrue("the row carries the ends of the value: $row",
      row.startsWith("pub:14c/not-base64/") && (row.contains("head=") || row.contains("all=")))
    assertEquals("pub:json", PeerPublic.describe("{\"kty\":\"EC\"}"))
    assertEquals("pub:empty", PeerPublic.describe("   "))
    assertTrue(PeerPublic.describe(b64(uncompressed())).endsWith("/65B/uncompressed"))
    assertTrue(PeerPublic.describe(b64(compressed())).endsWith("/33B/compressed"))
    assertTrue(PeerPublic.describe(b64(point.encoded)).endsWith("/der"))
  }

  /** An empty value is empty, not a crash: the caller has its own "no peer" row for that. */
  @Test
  fun emptyIsEmpty() {
    assertTrue(try { PeerPublic.parse(""); false } catch (t: IllegalArgumentException) { true })
    assertTrue(try { PeerPublic.parse(null); false } catch (t: IllegalArgumentException) { true })
  }

  /**
   * A compressed point whose X has no Y on the curve is refused rather than agreed with.
   *
   * Half of all X values have a square root and half do not, so the test asks the curve which one to
   * use instead of assuming a flipped bit lands off it.
   */
  @Test
  fun offCurveCompressedIsRefused() {
    val p = BigInteger("ffffffff00000001000000000000000000000000ffffffffffffffffffffffff", 16)
    val a = p.subtract(BigInteger.valueOf(3))
    val b = BigInteger("5ac635d8aa3a93e7b3ebbd55769886bc651d06b0cc53b0f63bce3c3e27d2604b", 16)

    var x = BigInteger.ZERO
    var bad: ByteArray? = null
    while (x < BigInteger.valueOf(64) && bad == null) {
      val rhs = x.multiply(x).multiply(x).add(a.multiply(x)).add(b).mod(p)
      /* Euler's criterion: a non-residue has no Y, so no point */
      if (rhs.modPow(p.subtract(BigInteger.ONE).shiftRight(1), p) != BigInteger.ONE) {
        val raw = ByteArray(33)
        raw[0] = 0x02
        System.arraycopy(fixed(x), 0, raw, 1, 32)
        bad = raw
      }
      x = x.add(BigInteger.ONE)
    }
    assertTrue("no non-residue found in the first 64 values of X", bad != null)
    val refused = try { PeerPublic.parse(b64(bad!!)); false } catch (t: IllegalArgumentException) { true }
    assertTrue("a compressed point with no Y must be refused", refused)
  }
}
