package com.devicehealth.app.crypto

import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPrivateKeySpec
import java.security.spec.ECPublicKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/*
 * OURS. The primitives the rebuilt encryption layer is made of, in one place.
 *
 * Everything here is the platform's own: P-256 on the same curve the recovery code already proved
 * against WebCrypto, HKDF-SHA256 exactly as RFC 5869 writes it, and AES-256-GCM. There is no second
 * implementation of any of them anywhere in this package - the callers ask for these and nothing else,
 * which is what stops the app drifting into three half-agreeing copies the way the old layer did.
 *
 * The two shapes that matter on the wire:
 *
 *   public key   `0x04 || X(32) || Y(32)`, 65 bytes, base64url without padding. This is the shape the
 *                worker stores and the other phone parses. Not DER, not a JWK, not standard base64.
 *   signature    ECDSA P-256 over SHA-256 as raw `r || s`, 64 bytes, base64url. Java's `Signature`
 *                produces DER, so it is converted here: the worker verifies with WebCrypto, which
 *                takes raw and rejects DER. Getting this wrong is a signature that never verifies.
 *
 * Nothing in this file touches Android, so it runs in the JVM harness as it runs on the phone.
 */
object PhPrimitives {

    const val POINT_BYTES = 65
    const val SCALAR_BYTES = 32
    const val IV_BYTES = 12
    const val TAG_BYTES = 16
    const val SIG_BYTES = 64

    private val NONE = ByteArray(0)

    fun p256(): ECParameterSpec {
        val params = AlgorithmParameters.getInstance("EC")
        params.init(ECGenParameterSpec("secp256r1"))
        return params.getParameterSpec(ECParameterSpec::class.java)
    }

    fun newKeyPair(random: SecureRandom = SecureRandom()): KeyPair {
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec("secp256r1"), random)
        return gen.generateKeyPair()
    }

    /** The public half as `0x04 || X || Y`. */
    fun raw(pub: PublicKey): ByteArray {
        val w = (pub as ECPublicKey).w
        val out = ByteArray(POINT_BYTES)
        out[0] = 0x04
        System.arraycopy(fixed(w.affineX, SCALAR_BYTES), 0, out, 1, SCALAR_BYTES)
        System.arraycopy(fixed(w.affineY, SCALAR_BYTES), 0, out, 33, SCALAR_BYTES)
        return out
    }

    fun publicFromRaw(raw: ByteArray): PublicKey {
        require(raw.size == POINT_BYTES && raw[0] == 0x04.toByte()) { "not a raw P-256 point" }
        val x = BigInteger(1, raw.copyOfRange(1, 33))
        val y = BigInteger(1, raw.copyOfRange(33, 65))
        return KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(x, y), p256()))
    }

    /** The private half as exactly 32 bytes, the shape a JWK's `d` carries. */
    fun scalar(priv: PrivateKey): ByteArray = fixed((priv as ECPrivateKey).s, SCALAR_BYTES)

    fun privateFromScalar(d: ByteArray): PrivateKey {
        require(d.size == SCALAR_BYTES) { "a P-256 scalar is $SCALAR_BYTES bytes, not ${d.size}" }
        return KeyFactory.getInstance("EC").generatePrivate(ECPrivateKeySpec(BigInteger(1, d), p256()))
    }

    fun ecdh(mine: PrivateKey, theirs: PublicKey): ByteArray {
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(mine)
        agreement.doPhase(theirs, true)
        return agreement.generateSecret()
    }

    /** RFC 5869 with SHA-256. An empty salt means 32 zero bytes, as the RFC says. */
    fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int = 32): ByteArray {
        require(length in 1..(255 * 32)) { "length out of range: $length" }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(if (salt.isEmpty()) ByteArray(32) else salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        val out = ByteArray(length)
        var previous = NONE
        var offset = 0
        var counter = 1
        while (offset < length) {
            mac.reset()
            mac.update(previous)
            mac.update(info)
            mac.update(counter.toByte())
            previous = mac.doFinal()
            val take = minOf(32, length - offset)
            System.arraycopy(previous, 0, out, offset, take)
            offset += take
            counter++
        }
        return out
    }

    fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    /** AES-256-GCM, as `IV(12) || ciphertext || tag(16)`. The tag rides inside the ciphertext. */
    fun seal(
        key: ByteArray,
        plain: ByteArray,
        aad: ByteArray = NONE,
        random: SecureRandom = SecureRandom()
    ): ByteArray {
        require(key.size == 32) { "an AES-256 key is 32 bytes, not ${key.size}" }
        val iv = ByteArray(IV_BYTES)
        random.nextBytes(iv)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        if (aad.isNotEmpty()) cipher.updateAAD(aad)
        val body = cipher.doFinal(plain)
        val out = ByteArray(IV_BYTES + body.size)
        System.arraycopy(iv, 0, out, 0, IV_BYTES)
        System.arraycopy(body, 0, out, IV_BYTES, body.size)
        return out
    }

    /** The plaintext, or null when the key is wrong, the bytes were changed, or the shape is not ours. */
    fun open(key: ByteArray, sealed: ByteArray, aad: ByteArray = NONE): ByteArray? {
        if (key.size != 32 || sealed.size <= IV_BYTES + TAG_BYTES) return null
        return try {
            val iv = sealed.copyOfRange(0, IV_BYTES)
            val body = sealed.copyOfRange(IV_BYTES, sealed.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            if (aad.isNotEmpty()) cipher.updateAAD(aad)
            cipher.doFinal(body)
        } catch (t: Throwable) {
            null
        }
    }

    /** ECDSA P-256 over SHA-256, answered as raw `r || s`. */
    fun sign(priv: PrivateKey, message: ByteArray): ByteArray {
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(priv)
        signer.update(message)
        return derToRaw(signer.sign())
    }

    fun verify(pub: PublicKey, message: ByteArray, signature: ByteArray): Boolean {
        if (signature.size != SIG_BYTES) return false
        return try {
            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(pub)
            verifier.update(message)
            verifier.verify(rawToDer(signature))
        } catch (t: Throwable) {
            false
        }
    }

    /** DER `SEQUENCE { INTEGER r, INTEGER s }` to 32+32 bytes. */
    fun derToRaw(der: ByteArray): ByteArray {
        require(der.size > 8 && der[0] == 0x30.toByte()) { "not a DER signature" }
        var at = 1
        val seqLength = der[at].toInt() and 0xff
        at += if (seqLength < 0x80) 1 else 2
        require(der[at] == 0x02.toByte()) { "not a DER signature" }
        at++
        val rLength = der[at].toInt() and 0xff
        at++
        val r = der.copyOfRange(at, at + rLength)
        at += rLength
        require(der[at] == 0x02.toByte()) { "not a DER signature" }
        at++
        val sLength = der[at].toInt() and 0xff
        at++
        val s = der.copyOfRange(at, at + sLength)
        val out = ByteArray(SIG_BYTES)
        intoFixed(r, out, 0)
        intoFixed(s, out, SCALAR_BYTES)
        return out
    }

    /** 32+32 bytes to DER, which is what `Signature` verifies. */
    fun rawToDer(raw: ByteArray): ByteArray {
        require(raw.size == SIG_BYTES) { "a raw signature is $SIG_BYTES bytes, not ${raw.size}" }
        val r = minimal(raw.copyOfRange(0, SCALAR_BYTES))
        val s = minimal(raw.copyOfRange(SCALAR_BYTES, SIG_BYTES))
        val body = ByteArray(4 + r.size + s.size)
        body[0] = 0x02
        body[1] = r.size.toByte()
        System.arraycopy(r, 0, body, 2, r.size)
        body[2 + r.size] = 0x02
        body[3 + r.size] = s.size.toByte()
        System.arraycopy(s, 0, body, 4 + r.size, s.size)
        val out = ByteArray(2 + body.size)
        out[0] = 0x30
        out[1] = body.size.toByte()
        System.arraycopy(body, 0, out, 2, body.size)
        return out
    }

    fun b64u(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    fun unb64u(text: String): ByteArray {
        val normalised = text.trim().replace('+', '-').replace('/', '_')
        val padded = normalised + "=".repeat((4 - normalised.length % 4) % 4)
        return Base64.getUrlDecoder().decode(padded)
    }

    fun randomBytes(count: Int, random: SecureRandom = SecureRandom()): ByteArray =
        ByteArray(count).also { random.nextBytes(it) }

    private fun intoFixed(value: ByteArray, out: ByteArray, at: Int) {
        var from = 0
        while (from < value.size - 1 && value[from] == 0.toByte()) from++
        val length = value.size - from
        require(length <= SCALAR_BYTES) { "a signature integer is larger than a P-256 scalar" }
        System.arraycopy(value, from, out, at + SCALAR_BYTES - length, length)
    }

    /** A positive DER integer: no leading zeros, and one 0x00 when the top bit would read as negative. */
    private fun minimal(value: ByteArray): ByteArray {
        var from = 0
        while (from < value.size - 1 && value[from] == 0.toByte()) from++
        val body = value.copyOfRange(from, value.size)
        return if ((body[0].toInt() and 0x80) != 0) byteArrayOf(0) + body else body
    }

    private fun fixed(value: BigInteger, size: Int): ByteArray {
        val raw = value.toByteArray()
        val out = ByteArray(size)
        val from = maxOf(0, raw.size - size)
        val length = minOf(size, raw.size)
        System.arraycopy(raw, from, out, size - length, length)
        return out
    }
}
