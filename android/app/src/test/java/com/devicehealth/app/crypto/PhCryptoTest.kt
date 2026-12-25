package com.devicehealth.app.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/*
 * OURS. The harness for the primitives the rebuilt encryption layer stands on.
 *
 * Every one of these failed in production at least once in the old layer, and each failure was silent:
 * a signature the worker would not verify, an HKDF that produced a different key on the two phones, a
 * sealed body that opened on one device and not the other. The vectors are the standards' own, so a
 * drift in any parameter (the salt, the info string, the base64 flavour, the tag length) fails here
 * rather than on his phone.
 */
class PhCryptoTest {

    @Test
    fun hkdfMatchesRfc5869CaseOne() {
        val ikm = ByteArray(22) { 0x0b.toByte() }
        val salt = hex("000102030405060708090a0b0c")
        val info = hex("f0f1f2f3f4f5f6f7f8f9")
        val okm = PhPrimitives.hkdf(ikm, salt, info, 42)
        assertEquals(
            "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
            hex(okm)
        )
    }

    @Test
    fun hkdfMatchesRfc5869CaseThree() {
        val ikm = ByteArray(22) { 0x0b.toByte() }
        val okm = PhPrimitives.hkdf(ikm, ByteArray(0), ByteArray(0), 42)
        assertEquals(
            "8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8",
            hex(okm)
        )
    }

    @Test
    fun bothSidesDeriveTheSameSecret() {
        val a = PhPrimitives.newKeyPair()
        val b = PhPrimitives.newKeyPair()
        val fromA = PhPrimitives.ecdh(a.private, b.public)
        val fromB = PhPrimitives.ecdh(b.private, a.public)
        assertArrayEquals(fromA, fromB)

        val info = "ph/senderkey/v1|device-a|device-b".toByteArray()
        val keyA = PhPrimitives.hkdf(fromA, PhPrimitives.sha256("ph/senderkey/v1|7".toByteArray()), info, 32)
        val keyB = PhPrimitives.hkdf(fromB, PhPrimitives.sha256("ph/senderkey/v1|7".toByteArray()), info, 32)
        assertArrayEquals(keyA, keyB)
    }

    @Test
    fun publicKeyTravelsAsSixtyFiveBytesAndComesBack() {
        val pair = PhPrimitives.newKeyPair()
        val raw = PhPrimitives.raw(pair.public)
        assertEquals(65, raw.size)
        assertEquals(4, raw[0].toInt())

        val again = PhPrimitives.publicFromRaw(raw)
        assertArrayEquals(raw, PhPrimitives.raw(again))

        val text = PhPrimitives.b64u(raw)
        assertArrayEquals(raw, PhPrimitives.unb64u(text))
    }

    @Test
    fun signaturesAreRawAndVerifyAfterTheDerRoundTrip() {
        val pair = PhPrimitives.newKeyPair()
        val message = "ph/device/v1|account|device|pub|account".toByteArray()

        val signature = PhPrimitives.sign(pair.private, message)
        assertEquals(64, signature.size)
        assertTrue(PhPrimitives.verify(pair.public, message, signature))

        assertArrayEquals(signature, PhPrimitives.derToRaw(PhPrimitives.rawToDer(signature)))

        val tampered = message.copyOf()
        tampered[0] = 'P'.code.toByte()
        assertFalse(PhPrimitives.verify(pair.public, tampered, signature))

        val other = PhPrimitives.newKeyPair()
        assertFalse(PhPrimitives.verify(other.public, message, signature))
    }

    @Test
    fun sealedBytesOpenWithTheSameKeyAndNothingElse() {
        val key = PhPrimitives.randomBytes(32)
        val sealed = PhPrimitives.seal(key, "hello".toByteArray())
        assertEquals("hello", String(PhPrimitives.open(key, sealed)!!))

        val wrong = PhPrimitives.randomBytes(32)
        assertNull(PhPrimitives.open(wrong, sealed))

        val broken = sealed.copyOf()
        broken[broken.size - 1] = (broken[broken.size - 1].toInt() xor 1).toByte()
        assertNull(PhPrimitives.open(key, broken))
    }

    @Test
    fun safetyNumberIsTheSameOnBothPhonesAndMovesWhenADeviceIsAdded() {
        val me = PhSafetyNumber.Side(
            userId = 5,
            accountKeyPub = "BJ1account",
            devices = listOf(
                PhSafetyNumber.Device("dev-a", "BFzA"),
                PhSafetyNumber.Device("dev-b", "BFzB")
            )
        )
        val peer = PhSafetyNumber.Side(
            userId = 6,
            accountKeyPub = "BKpaccount",
            devices = listOf(PhSafetyNumber.Device("dev-c", "BAqC"))
        )

        val fromMine = PhSafetyNumber.of(me, peer)
        val fromTheirs = PhSafetyNumber.of(peer, me)
        assertEquals(fromMine, fromTheirs)

        val groups = fromMine.split(" ")
        assertEquals(12, groups.size)
        assertTrue(groups.all { it.length == 5 && it.all { c -> c.isDigit() } })

        val withAnother = PhSafetyNumber.of(
            me.copy(devices = me.devices + PhSafetyNumber.Device("dev-d", "BFzD")),
            peer
        )
        assertFalse(fromMine == withAnother)

        /* remove the device again: the number comes back to what it was */
        assertEquals(fromMine, PhSafetyNumber.of(me, peer))
    }

    @Test
    fun aDifferentAccountKeyChangesTheNumber() {
        val me = PhSafetyNumber.Side(5, "BJ1account", listOf(PhSafetyNumber.Device("dev-a", "BFzA")))
        val peer = PhSafetyNumber.Side(6, "BKpaccount", emptyList())
        assertFalse(PhSafetyNumber.of(me, peer) == PhSafetyNumber.of(me.copy(accountKeyPub = "BXother"), peer))
    }

    private fun hex(bytes: ByteArray): String {
        val out = StringBuilder(bytes.size * 2)
        for (b in bytes) out.append(String.format("%02x", b.toInt() and 0xff))
        return out.toString()
    }

    private fun hex(text: String): ByteArray {
        val out = ByteArray(text.length / 2)
        for (i in out.indices) out[i] = text.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        return out
    }
}
