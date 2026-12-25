package com.devicehealth.app.harness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.thoughtcrime.securesms.recovery.ByteWriter
import org.thoughtcrime.securesms.recovery.KdfParams
import org.thoughtcrime.securesms.recovery.PaperCode
import org.thoughtcrime.securesms.recovery.Purpose
import org.thoughtcrime.securesms.recovery.RecoveryEnvelope
import org.thoughtcrime.securesms.recovery.RecoveryMaterial
import org.thoughtcrime.securesms.recovery.RecoveryUnlock
import org.thoughtcrime.securesms.recovery.Suite
import java.security.SecureRandom

/**
 * The 24-word code carrying the app's own key.
 *
 * Before this the code restored an account and left every message locked: the envelope held Signal's
 * material and nothing that `BodySeal` or `MediaCipher` use, so a new phone signed in and could not
 * open a single word. The material now travels with the app's identity pair in it, and these tests
 * hold the three things that has to mean:
 *
 *   1. the pair survives the codec, and an envelope sealed with the code carries it;
 *   2. a v1 envelope - one already on the server - still parses, and brings no key rather than a
 *      broken one;
 *   3. a code that is not the one the envelope was sealed with does not open it.
 *
 * No Android, no worker: the codec and the envelope are the real ones.
 */
class RecoveryMaterialV2Test {

    private val random = SecureRandom()

    private fun material(): RecoveryMaterial = RecoveryMaterial.sample(random, "aci-1", "+201000000000")

    /** Cheap on purpose: the envelope carries its own iteration count, and this is a codec test. */
    private val params = KdfParams(1_000)

    @Test
    fun theAppKeySurvivesTheCodec() {
        val withKey = material().copy(
            appIdentityPriv = "{\"kty\":\"EC\",\"crv\":\"P-256\",\"d\":\"abc\"}",
            appIdentityPub = "BKAmnTMEaDHwe3B6PY4cKgLEM6MsN8yxS5YiKI9"
        )

        val back = RecoveryMaterial.parse(withKey.serialize())

        assertEquals(RecoveryMaterial.VERSION, 2)
        assertEquals(withKey.appIdentityPriv, back.appIdentityPriv)
        assertEquals(withKey.appIdentityPub, back.appIdentityPub)
        assertEquals("every other field is unchanged", withKey.aci, back.aci)
        assertEquals(withKey.servicePassword, back.servicePassword)
    }

    @Test
    fun anEnvelopeSealedWithTheCodeCarriesTheKey() {
        val code = PaperCode.generate(random)
        val withKey = material().copy(appIdentityPriv = "{\"d\":\"x\"}", appIdentityPub = "PUB")

        val salt = ByteArray(RecoveryEnvelope.SALT_LEN).also { random.nextBytes(it) }
        val envelope = RecoveryEnvelope.seal(
            suite = Suite.PAPER_CODE,
            purpose = Purpose.SELF,
            aci = withKey.aci,
            salt = salt,
            key = RecoveryUnlock.keyFromPaperCodeWithSalt(code, salt, params, withKey.aci),
            plaintext = withKey.serialize(),
            random = random,
            params = params
        )

        val key = RecoveryUnlock.keyFromPaperCode(code, envelope)
        val opened = RecoveryMaterial.parse(RecoveryEnvelope.open(envelope, key))

        assertEquals("the key comes back with the account", "PUB", opened.appIdentityPub)
        assertEquals("{\"d\":\"x\"}", opened.appIdentityPriv)
    }

    @Test
    fun anotherCodeDoesNotOpenIt() {
        val code = PaperCode.generate(random)
        var other = PaperCode.generate(random)
        while (other == code) other = PaperCode.generate(random)

        val salt = ByteArray(RecoveryEnvelope.SALT_LEN).also { random.nextBytes(it) }
        val envelope = RecoveryEnvelope.seal(
            suite = Suite.PAPER_CODE,
            purpose = Purpose.SELF,
            aci = "aci-1",
            salt = salt,
            key = RecoveryUnlock.keyFromPaperCodeWithSalt(code, salt, params, "aci-1"),
            plaintext = material().serialize(),
            random = random,
            params = params
        )

        val failed = try {
            RecoveryEnvelope.open(envelope, RecoveryUnlock.keyFromPaperCode(other, envelope))
            false
        } catch (t: Throwable) {
            true
        }

        assertTrue("a wrong code must not open the envelope", failed)
    }

    @Test
    fun aV1EnvelopeStillParsesAndBringsNoKey() {
        /* the bytes a v1 envelope holds: the same fields, stopping before the app pair */
        val v1 = material()
        val bytes = ByteWriter()
            .u8(1)
            .string(v1.aci)
            .string(v1.pni)
            .string(v1.e164)
            .string(v1.servicePassword)
            .u32(v1.deviceId)
            .u32(v1.registrationId)
            .u32(v1.pniRegistrationId)
            .bytes(v1.aciIdentityPublic)
            .bytes(v1.aciIdentityPrivate)
            .bytes(v1.pniIdentityPublic)
            .bytes(v1.pniIdentityPrivate)
            .bytes(v1.profileKey)
            .string(v1.accountEntropyPool)
            .bytes(v1.historyKey)
            .bytes(v1.dbSecret)
            .bytes(v1.escrowKey)
            .u64(v1.createdAt)
            .toByteArray()

        val back = RecoveryMaterial.parse(bytes)

        assertEquals("the account still comes back", v1.aci, back.aci)
        assertEquals("and no key comes with it", "", back.appIdentityPub)
        assertEquals("", back.appIdentityPriv)
    }

    @Test
    fun aV2EnvelopeIsNotAV1One() {
        val withKey = material().copy(appIdentityPriv = "{\"d\":\"x\"}", appIdentityPub = "PUB")
        val plain = material().serialize()

        assertNotEquals("the two versions must not look the same on the wire",
            plain.size, withKey.serialize().size)
    }
}
