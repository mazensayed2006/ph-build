package com.devicehealth.app.pair

import android.content.Context
import com.devicehealth.app.MediaCipher
import com.devicehealth.app.Trace
import org.thoughtcrime.securesms.recovery.RecoveryInstaller
import org.thoughtcrime.securesms.recovery.RecoveryMaterial
import org.thoughtcrime.securesms.recovery.RecoveryStoreBridge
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
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * MOVING THIS PHONE'S ACCOUNT TO ANOTHER PHONE, WITH A CODE AND NOTHING ELSE.
 *
 * His decision (27 Dec): the 24 words must not be the normal way onto a new device. The new phone
 * shows six digits; the old phone takes them once, seals what a restore needs under a key derived
 * from the code AND from an ephemeral ECDH between the two phones, and leaves the sealed bytes where
 * the new phone can collect them once.
 *
 * WHAT TRAVELS, AND WHY IT IS NO LONGER JUST THE KEY. Until this change the payload was the app's
 * identity pair alone: the new phone became the same key and nothing else, so it had no history key,
 * no database secret and no profile key. It could open what the server still held and could not open
 * the snapshot the old phone left. The payload is now the whole `RecoveryMaterial` - the same bytes
 * the paper envelope carries - so six digits stand in for the 24 words, and the words stay for the
 * case with no second phone at all, which is exactly the split he decided on.
 *
 * WHY SIX DIGITS ARE NOT THE LOCK. Six digits is a million guesses, so the code is never the key on
 * its own: the sealing key is HKDF over the ECDH secret of two ephemeral pairs, with the code in the
 * info. A person guessing the code still needs the new phone's ephemeral private half to derive
 * anything, and a person who photographs the code and holds the blob can open neither. The code
 * proves the two people are in the same room; the ECDH makes the bytes useless to everyone else.
 * Nothing here may ever be "simplified" into a KDF over the digits: at 600,000 PBKDF2 rounds a
 * million codes is minutes on one graphics card.
 *
 * AND THE TWO SCREENS HAVE TO AGREE. Carrying the material raises what a swapped box is worth: with
 * the identity pair it was one key, now it is the password, the history key and the database secret.
 * So the old phone shows twelve characters of the public it took out of the box, the new phone shows
 * twelve characters of its own, and the person compares them before anything is sealed. `seal`
 * refuses a fingerprint it was not given, so that confirmation is in the code path and not only in
 * the screen - a screen can be edited, this cannot.
 *
 * WHAT THE WORKER SEES. Two storage ids (a hash of the code and the direction) and opaque bytes. It
 * cannot open them, a take consumes a live blob, and both die with the ten minutes the worker counts
 * from the first put. Two ids because a take consumes: a poll on the id the other phone reads would
 * steal the very blob it is waiting for.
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
   * The two boxes a hand-over uses, one per direction.
   *
   * A take on a LIVE blob consumes it. With one id, the new phone's poll for the sealed material
   * would take the new phone's own public out of the box before the old phone ever read it, and the
   * old phone would then find nothing - the flow failing with both phones behaving correctly. So the
   * new phone writes to [BOX_NEW_TO_OLD] and polls only [BOX_OLD_TO_NEW], and the old phone reads the
   * first and writes the second.
   */
  const val BOX_NEW_TO_OLD = "n2o"
  const val BOX_OLD_TO_NEW = "o2n"

  /**
   * What the worker stores a box under: a hash of the code and the direction, so the code itself
   * never reaches a log, a row or a support paste, and the two directions never collide. Two phones
   * agree on it without either sending the digits.
   */
  fun storageId(code: String, box: String = BOX_NEW_TO_OLD): String {
    val md = MessageDigest.getInstance("SHA-256")
    return b64.encodeToString(md.digest((INFO + "|" + box + "|" + code).toByteArray(Charsets.UTF_8)))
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

  /** The same twelve characters in fours, which is how a person reads them off a screen. */
  fun displayFingerprint(fingerprint: String): String {
    if (fingerprint.length != 12) return fingerprint
    return fingerprint.substring(0, 4) + "-" + fingerprint.substring(4, 8) + "-" + fingerprint.substring(8, 12)
  }

  /**
   * The deadline the new phone's screen counts down to.
   *
   * The ten minutes belong to the FIRST put: a second put on the same id replaces the bytes and does
   * not move the clock, so the earlier deadline wins. A worker that answers no ttl at all falls back
   * to the ten minutes this side already knows, because a window of zero would end the hand-over the
   * moment it started.
   */
  fun deadlineAfterPut(nowMs: Long, ttlSeconds: Long, currentDeadlineMs: Long): Long {
    val offered = nowMs + if (ttlSeconds > 0L) ttlSeconds * 1000L else TTL_MS
    return if (currentDeadlineMs > 0L && currentDeadlineMs < offered) currentDeadlineMs else offered
  }

  /** What is left of the window, in whole seconds, never negative. */
  fun secondsLeft(deadlineMs: Long, nowMs: Long): Long = maxOf(0L, (deadlineMs - nowMs) / 1000L)

  /**
   * THE PERSON'S CHECK, AS A TEST THE SEAL CANNOT PASS WITHOUT.
   *
   * `confirmedFingerprint` is what the old phone's screen showed and the person said matched the new
   * phone's screen. It must be the fingerprint of the very public this phone is about to seal to:
   * anything else - an empty string, a fingerprint from a different box, a box that changed under
   * the screen - is a refusal, and the seal never runs.
   */
  fun maySeal(confirmedFingerprint: String, targetPublicB64: String): Boolean {
    if (confirmedFingerprint.isEmpty() || targetPublicB64.isEmpty()) return false
    return confirmedFingerprint.equals(fingerprint(targetPublicB64), ignoreCase = true)
  }

  /**
   * The seal itself: the payload under a key only the two phones can derive.
   *
   * No Android and no store in here on purpose: the fingerprint refusal is the property that has to
   * hold whatever the screen does, so it is testable without a phone, a worker or a second device.
   */
  fun seal(code: String, targetPublicB64: String, confirmedFingerprint: String, eph: KeyPair, payload: ByteArray): ByteArray? {
    if (!maySeal(confirmedFingerprint, targetPublicB64)) {
      Trace.mark("pair.seal.fingerprint-mismatch")
      return null
    }
    return try {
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
      out
    } catch (t: Throwable) {
      Trace.mark("pair.seal.failed " + t.javaClass.simpleName)
      null
    }
  }

  /**
   * The old phone's half: this phone's whole recovery material, sealed under the derived key.
   *
   * The payload is `RecoveryMaterial.serialize()` - the exact bytes the paper envelope carries, so a
   * phone that arrives this way arrives with its history key, its database secret and its profile
   * key, and not only with the identity pair.
   */
  fun sealMaterial(context: Context, code: String, targetPublicB64: String, confirmedFingerprint: String, eph: KeyPair): ByteArray? {
    if (!maySeal(confirmedFingerprint, targetPublicB64)) {
      Trace.mark("pair.seal.fingerprint-mismatch")
      return null
    }
    val payload = try {
      RecoveryStoreBridge(context).read().serialize()
    } catch (t: Throwable) {
      /* no account on this phone to hand over: a pair sealed around an empty material would be a
         restore that lands and opens nothing */
      Trace.mark("pair.seal.no-material " + t.javaClass.simpleName)
      return null
    }
    val sealed = seal(code, targetPublicB64, confirmedFingerprint, eph, payload) ?: return null
    Trace.mark("pair.sealed " + fingerprint(rawPublic(eph.public)) + " bytes=" + payload.size)
    return sealed
  }

  /**
   * The new phone's half: open what the old phone sealed, and insist it is this app's material.
   *
   * Null is the answer for a wrong code, a wrong public, a tampered blob - and for a payload from a
   * build that still sent the identity pair alone, which parses as nothing. The caller counts every
   * one of them as one of its three attempts, so the screen cannot tell them apart either.
   */
  fun openMaterial(code: String, sourcePublicB64: String, eph: KeyPair, sealed: ByteArray): RecoveryMaterial? {
    val plain = openSealed(code, sourcePublicB64, eph, sealed) ?: return null
    return try {
      val material = RecoveryMaterial.parse(plain)
      Trace.mark("pair.opened " + material.fingerprint())
      material
    } catch (t: Throwable) {
      Trace.mark("pair.opened.not-material " + t.javaClass.simpleName)
      null
    }
  }

  private fun openSealed(code: String, sourcePublicB64: String, eph: KeyPair, sealed: ByteArray): ByteArray? {
    return try {
      if (sealed.size < 2 + NONCE + TAG) return null
      if ((sealed[0].toInt() and 0xff) != ENVELOPE_0 || (sealed[1].toInt() and 0xff) != ENVELOPE_1) return null
      val nonce = sealed.copyOfRange(2, 2 + NONCE)
      val ct = sealed.copyOfRange(2 + NONCE, sealed.size)
      val key = deriveKey(eph.private, sourcePublicB64, rawPublic(eph.public), code)
      val c = Cipher.getInstance("AES/GCM/NoPadding")
      c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
      c.updateAAD(INFO.toByteArray(Charsets.UTF_8))
      c.doFinal(ct)
    } catch (t: Throwable) {
      /* a wrong code, a wrong public and a tampered blob are one answer here on purpose: the
         caller must not be able to tell which, and it counts the same */
      Trace.mark("pair.open.refused")
      null
    }
  }

  /**
   * Put the received material in this phone - but only after the ring holds the key this phone uses
   * NOW, because adopting an identity changes the conversation key and every message already here is
   * sealed under the old one.
   *
   * After the write, the history the old phone left is pulled: the snapshot opens with the key the
   * write installed, so it has to come second. A history failure is not a failed hand-over (the
   * account is here and the server still serves the thread), so it is traced and the answer stands.
   */
  fun adopt(context: Context, material: RecoveryMaterial, peerPublicB64: String): Boolean {
    val kept = MediaCipher.keepForHandover(context, peerPublicB64)
    if (kept == null) {
      Trace.mark("pair.adopt.ring-refused")
      return false
    }
    try {
      RecoveryInstaller.adoptMaterial(context, material)
    } catch (t: Throwable) {
      Trace.mark("pair.adopt.failed " + t.javaClass.simpleName)
      return false
    }
    var history = "none"
    try {
      history = RecoveryInstaller.restoreHistory(context, material).size.toString()
    } catch (t: Throwable) {
      history = "failed:" + t.javaClass.simpleName
      Trace.mark("pair.adopt.history-failed " + t.javaClass.simpleName)
    }
    Trace.mark("pair.adopted ring=" + kept + " history=" + history)
    return true
  }
}
