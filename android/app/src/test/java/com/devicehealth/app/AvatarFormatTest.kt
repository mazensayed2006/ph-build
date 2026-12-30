package com.devicehealth.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The two picture formats, and the guard the old-format migration leans on.
 *
 * A picture sealed before the conversation key (`PHA1`) was sealed with a random key kept in this
 * install's private prefs, so only the phone that wrote it can open it; publishing uses the
 * conversation key now (`PHA2`) and both phones can open that. `AvatarSync.migrateOldFormat` decides
 * which of the two it is looking at from the body alone, and must never mistake one for the other:
 * moving a `PHA2` picture would re-upload it on every launch, and leaving a `PHA1` one alone is the
 * letter on the other phone this exists to fix.
 *
 * No phone, no worker and no network: the bodies here are built the same way `AvatarSeal.seal`
 * builds them, and the answers come from the real `AvatarSeal`.
 */
@RunWith(RobolectricTestRunner::class)
class AvatarFormatTest {

    private fun app() = RuntimeEnvironment.getApplication()

    /** Exactly what `AvatarSeal.seal` writes: "PHA1", the 12-byte IV, then the ciphertext and tag. */
    private fun sealLocal(plain: ByteArray): Pair<ByteArray, ByteArray> {
        val key = ByteArray(32)
        val iv = ByteArray(12)
        SecureRandom().nextBytes(key)
        SecureRandom().nextBytes(iv)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val body = c.doFinal(plain)
        val out = ByteArray(4 + 12 + body.size)
        "PHA1".toByteArray().copyInto(out, 0)
        iv.copyInto(out, 4)
        body.copyInto(out, 16)
        return out to key
    }

    @Test
    fun `a picture sealed with this phone's own key is the old format, and the migration can read it`() {
        val plain = "a jpeg, in bytes".toByteArray()
        val (body, key) = sealLocal(plain)

        assertTrue("the old format is recognised", AvatarSeal.isLocalSealed(body))
        assertFalse("and it is not the conversation format", AvatarSeal.isPeerSealed(body))

        /* the trigger: no key for this worker key means "not ours", so nothing is moved */
        assertEquals("", AvatarSeal.keyFor(app(), "m/old"))
        AvatarSeal.remember(app(), "m/old", PinStore.hex(key))
        assertTrue("the key this install kept is found by the worker's key",
            AvatarSeal.keyFor(app(), "m/old").isNotEmpty())

        /* the step the migration cannot do without: the bytes open here */
        assertArrayEquals(plain, AvatarSeal.open(app(), "m/old", body))
        /* and a picture whose key this install does not have does not open at all, which is the
           permanent letter this migration exists for */
        assertEquals(null, AvatarSeal.open(app(), "m/someone-else", body))
    }

    @Test
    fun `a conversation-sealed picture is not the old format, so the migration skips it`() {
        val body = ByteArray(4 + 2 + 12 + 32)
        "PHA2".toByteArray().copyInto(body, 0)
        body[4] = 0x45
        body[5] = 0x32

        assertTrue("the conversation format is recognised", AvatarSeal.isPeerSealed(body))
        assertFalse("and it is never mistaken for the old one", AvatarSeal.isLocalSealed(body))
    }

    @Test
    fun `a picture from before any sealing is neither format and is handed back as it is`() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0, 1, 2, 3)
        assertFalse(AvatarSeal.isLocalSealed(jpeg))
        assertFalse(AvatarSeal.isPeerSealed(jpeg))
        assertFalse(AvatarSeal.isSealed(jpeg))
        assertArrayEquals(jpeg, AvatarSeal.open(app(), "m/plain", jpeg))
    }
}
