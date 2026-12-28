package com.devicehealth.app.pair

import android.content.Context
import com.devicehealth.app.RecoveryStore
import com.devicehealth.app.Trace
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.security.spec.EllipticCurve
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * MOVING THIS PHONE'S IDENTITY TO ANOTHER PHONE, WITH A CODE AND NOTHING ELSE.
 *
 * His decision (27 Dec): the 24 words must not be the normal way onto a new device. The new phone
 * shows six digits; the old phone takes them once, seals its identity pair under a key derived from
 * the code AND from an ephemeral ECDH between the two phones, and leaves the sealed bytes where the
 * new phone can collect them once.
 *
 * WHY SIX DIGITS ARE NOT THE LOCK. Six digits is a million guesses, so the code is never the key on
 * its own: the sealing key is HKDF over the ECDH secret of two ephemeral pairs, with the code in the
 * info. A person guessing the code still needs the new phone's ephemeral private half to derive
 * anything, and a person who photographs the code and holds the blob can open neither. The code
 * proves the two people are in the same room; the ECDH makes the bytes useless to everyone else.
 *
 * WHAT THE WORKER SEES. A storage id (a hash of the code) and opaque bytes. It cannot open them, it
 * serves them once, and the phone deletes them on the first read; anything never read expires with
 * the same ten minutes the phone enforces.
 *
 * NOTHING HERE PRINTS A KEY. Every trace line is a fingerprint of a public value.
 */
object PairHandover {

  /** Ten minutes: long enough to walk to the other phone, short enough that a forgotten blob dies. */
  const val TTL_MS = 10L * 60L * 1000L

  /** Wrong codes the new phone accepts before it throws its ephemeral pair away for good. */
  const val MAX_ATTEMPTS = 3

  private const val INFO = "ph-pair-v1"
  private const val ENVELOPE_0 = 0x50
  private const val ENVELOPE_1 = 0x31
  private const val NONCE = 12
  private const val TAG = 16

  private val random = SecureRandom()
  private val b64: Base64.Encoder = Base64.getEncoder()
  private val b64d: Base64.Decoder = Base64.getDecoder()

  /** Six digits, from the secure source, never a predictable sequence. */
  fun newCode(): String {
    val n = random.nextInt(1_000_000)
    return String.format("%06d", n)
  }

  /** A fresh P-256 pair for this hand-over only: never stored, never reused, discarded when done. */
  fun newEphemeral(): KeyPair {
    val gen = KeyPairGenerator.getInstance("EC")
    gen.initialize(ECGenParameterSpec("secp256r1"))
    return gen.generateKeyPair()
  }

  /**
   * What the worker stores the blob under: a hash of the code, so the code itself never reaches a
   * log, a row or a support paste. Two phones agree on it without either sending the digits.
   */
  fun storageId(code: String): String {
    val md = MessageDigest.getInstance("SHA-256")
    return b64.encodeToString(md.digest((INFO + "|" + code).toByteArray(Charsets.UTF_8)))
  }

  /** The 65-byte uncompressed point, base64 - the same shape `/api/keys` carries. */
  fun rawPublic(pub: PublicKey): String {
    val ec = pub as ECPublicKey
    val out = ByteArray(65)
    out[0] = 0x04
    val w = ec.w
    copyFixed(w.affineX.toByteArray(), out, 1)
    copyFixed(w.affineY.toByteArray(), out, 33)
    return b64.encodeToString(out)
  }

  private fun copyFixed(from: ByteArray, to: ByteArray, at: Int) {
    val src = if (from.size > 32) from.copyOfRange(from.size - 32, from.size) else from
    System.arraycopy(src, 0, to, at + (32 - src.size), src.size)
  }

  fun parsePublic(rawB64: String): PublicKey {
    val bytes = b64d.decode(rawB64)
    require(bytes.size == 65 && bytes[0].toInt() == 0x04) { "not a raw P-256 point" }
    val x = BigInteger(1, bytes.copyOfRange(1, 33))
    val y = BigInteger(1, bytes.copyOfRange(33, 65))
    val params = java.security.AlgorithmParameters.getInstance("EC")
    params.init(ECGenParameterSpec("secp256r1"))
    val spec = params.getParameterSpec(java.security.spec.ECParameterSpec::class.java)
    val kf = KeyFactory.getInstance("EC")
    return kf.generatePublic(ECPublicKeySpec(ECPoint(x, y), spec))
  }

  /**
   * The sealing key: ECDH between the two ephemeral pairs, salted with both publics in a fixed order
   * (so the two phones agree no matter who is "first") and with the code in the info.
   */
  fun deriveKey(mine: PrivateKey, peerPublicB64: String, myPublicB64: String, code: String): ByteArray {
    val ka = KeyAgreement.getInstance("ECDH")
    ka.init(mine)
    ka.doPhase(parsePublic(peerPublicB64), true)
    val shared = ka.generateSecret()

    val a = myPublicB64.toByteArray(Charsets.UTF_8)
    val b = peerPublicB64.toByteArray(Charsets.UTF_8)
    val ordered = if (compareBytes(a, b) <= 0) a + b else b + a
    val salt = MessageDigest.getInstance("SHA-256").digest(ordered)
    return hkdf(shared, salt, (INFO + "|" + code).toByteArray(Charsets.UTF_8), 32)
  }

  /**
   * HKDF-SHA256, here rather than through `Recovery`: that class is package-private to
   * `com.devicehealth.app` and this is its own package, and a hand-over must not be the reason a
   * visibility modifier is loosened on the class that holds the recovery material.
   */
  private fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
    val mac = javax.crypto.Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(salt, "HmacSHA256"))
    val prk = mac.doFinal(ikm)
    mac.init(SecretKeySpec(prk, "HmacSHA256"))
    mac.update(info)
    mac.update(0x01.toByte())
    val t = mac.doFinal()
    return if (length == t.size) t else t.copyOf(length)
  }

  private fun compareBytes(a: ByteArray, b: ByteArray): Int {
    val n = minOf(a.size, b.size)
    for (i in 0 until n) {
      val x = a[i].toInt() and 0xff
      val y = b[i].toInt() and 0xff
      if (x != y) return x - y
    }
    return a.size - b.size
  }

  /**
   * The old phone's half: this phone's identity pair, sealed under the derived key.
   *
   * The payload is the identity as the blob holds it (`priv` JWK and `pub`), because that is exactly
   * what the new phone has to write to become this phone. Envelope: `50 31 | nonce | ct||tag`, with
   * the info string as AAD so a blob cannot be replayed as another kind of payload.
   */
  fun sealIdentity(context: Context, code: String, targetPublicB64: String, eph: KeyPair): ByteArray? {
    return try {
      val priv = RecoveryStore.identityPrivateJwk(context)
      val pub = RecoveryStore.identityPublic(context)
      if (priv.isNullOrEmpty() || pub.isNullOrEmpty()) {
        Trace.mark("pair.seal.no-identity")
        return null
      }
      val payload = org.json.JSONObject().apply {
        put("priv", priv)
        put("pub", pub)
      }.toString().toByteArray(Charsets.UTF_8)

      val key = deriveKey(eph.private, targetPublicB64, rawPublic(eph.public), code)
      val nonce = ByteArray(NONCE); random.nextBytes(nonce)
      val c = Cipher.getInstance("AES/GCM/NoPadding")
      c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
      c.updateAAD(INFO.toByteArray(Charsets.UTF_8))
      val ct = c.doFinal(payload)

      val out = ByteArray(2 + NONCE + ct.size)
      out[0] = ENVELOPE_0.toByte(); out[1] = ENVELOPE_1.toByte()
      System.arraycopy(nonce, 0, out, 2, NONCE)
      System.arraycopy(ct, 0, out, 2 + NONCE, ct.size)
      Trace.mark("pair.sealed " + fingerprint(rawPublic(eph.public)))
      out
    } catch (t: Throwable) {
      Trace.mark("pair.seal.failed " + t.javaClass.simpleName)
      null
    }
  }

  /**
   * The new phone's half: open what the old phone sealed. Null is the answer for a wrong code, a
   * wrong public, a tampered blob - and the caller counts it as one of its three attempts.
   */
  fun openIdentity(code: String, sourcePublicB64: String, eph: KeyPair, sealed: ByteArray): String? {
    return try {
      if (sealed.size < 2 + NONCE + TAG) return null
      if ((sealed[0].toInt() and 0xff) != ENVELOPE_0 || (sealed[1].toInt() and 0xff) != ENVELOPE_1) return null
      val nonce = sealed.copyOfRange(2, 2 + NONCE)
      val ct = sealed.copyOfRange(2 + NONCE, sealed.size)
      val key = deriveKey(eph.private, sourcePublicB64, rawPublic(eph.public), code)
      val c = Cipher.getInstance("AES/GCM/NoPadding")
      c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
      c.updateAAD(INFO.toByteArray(Charsets.UTF_8))
      val plain = c.doFinal(ct)
      val json = String(plain, Charsets.UTF_8)
      val obj = org.json.JSONObject(json)
      val priv = obj.optString("priv", "")
      if (priv.isEmpty()) {
        Trace.mark("pair.open.empty")
        return null
      }
      Trace.mark("pair.opened " + fingerprint(obj.optString("pub", "")))
      json
    } catch (t: Throwable) {
      /* a wrong code, a wrong public and a tampered blob are one answer here on purpose: the
         caller must not be able to tell which, and it counts the same */
      Trace.mark("pair.open.refused")
      null
    }
  }

  /**
   * Put the received identity in this phone's blob - but only after the ring holds the key this
   * phone uses NOW, because adopting an identity changes the conversation key and every message
   * already here is sealed under the old one.
   */
  fun adopt(context: Context, payloadJson: String, peerPublicB64: String): Boolean {
    return try {
      val obj = org.json.JSONObject(payloadJson)
      val priv = obj.optString("priv", "")
      val pub = obj.optString("pub", "")
      if (priv.isEmpty() || pub.isEmpty()) {
        Trace.mark("pair.adopt.empty")
        return false
      }
      val kept = com.devicehealth.app.MediaCipher.keepForHandover(context, peerPublicB64)
      if (kept == null) {
        Trace.mark("pair.adopt.ring-refused")
        return false
      }
      val ok = com.devicehealth.app.IdentityKey.install(context, priv, pub)
      Trace.mark(if (ok) "pair.adopted ring=" + kept else "pair.adopt.failed ring=" + kept)
      ok
    } catch (t: Throwable) {
      Trace.mark("pair.adopt.error " + t.javaClass.simpleName)
      false
    }
  }

  /** Twelve hex characters of a SHA-256. Public values only; never a key. */
  fun fingerprint(value: String): String {
    return try {
      val d = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
      val sb = StringBuilder()
      for (i in 0 until 6) sb.append(String.format("%02x", d[i]))
      sb.toString()
    } catch (t: Throwable) {
      "unreadable"
    }
  }
}
