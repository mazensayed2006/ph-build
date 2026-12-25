package com.devicehealth.app.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/*
 * OURS. The identity document: what it makes on a first run, that it survives a round trip, and that a
 * device is only in it when the signature that admitted it checks out.
 *
 * The old layer's version of this had no document at all - one key per install, one slot per account,
 * and nothing that said which device a key belonged to - so the tests here are the first place the
 * admission rule is written down.
 */
class PhKeysTest {

    private class MemoryStore : PhKeys.Store {
        var value: String = ""
        override fun load(): String = value
        override fun save(plain: String): Boolean {
            value = plain
            return true
        }
        override fun forget(): Boolean {
            value = ""
            return true
        }
    }

    @Test
    fun firstRunMakesAnAccountKeyAndOneDeviceAdmittedByIt() {
        val store = MemoryStore()
        val keys = PhKeys(store)

        val document = keys.ensure()
        assertNotNull(document)
        document!!

        assertNotEquals(document.accountPubB64(), document.devicePubB64())
        assertEquals(65, document.accountKey.pub.size)
        assertEquals(65, document.deviceKey.pub.size)
        assertEquals(32, document.accountKey.priv.size)

        assertEquals(1, document.devices.size)
        val self = document.devices[0]
        assertEquals(document.deviceId, self.id)
        assertEquals(PhKeys.ADMITTED_BY_ACCOUNT, self.admittedBy)
        assertEquals(64, self.sig.size)
        assertTrue(PhKeys.verifyDevice(document.accountKey, self, document.devices))
        assertEquals(1, document.admitted().size)

        /* a second call does not make a second identity */
        val again = keys.ensure()
        assertEquals(document.accountPubB64(), again!!.accountPubB64())
        assertEquals(document.deviceId, again.deviceId)
    }

    @Test
    fun theDocumentSurvivesARoundTrip() {
        val store = MemoryStore()
        val keys = PhKeys(store)
        val written = keys.ensure()!!

        val read = PhKeys(store).read()
        assertNotNull(read)
        read!!

        assertEquals(written.deviceId, read.deviceId)
        assertArrayEquals(written.accountKey.priv, read.accountKey.priv)
        assertArrayEquals(written.accountKey.pub, read.accountKey.pub)
        assertArrayEquals(written.deviceKey.priv, read.deviceKey.priv)
        assertEquals(written.epoch, read.epoch)
        assertEquals(written.devices.size, read.devices.size)
        assertEquals(written.devices[0].id, read.devices[0].id)
        assertArrayEquals(written.devices[0].sig, read.devices[0].sig)
        assertTrue(PhKeys.verifyDevice(read.accountKey, read.devices[0], read.devices))
    }

    @Test
    fun aTamperedSignatureIsNotAdmitted() {
        val keys = PhKeys(MemoryStore())
        val document = keys.ensure()!!
        val self = document.devices[0]

        val broken = self.copy(sig = self.sig.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() })
        assertFalse(PhKeys.verifyDevice(document.accountKey, broken, listOf(broken)))
        assertEquals(0, document.copy(devices = listOf(broken)).admitted().size)
    }

    @Test
    fun aDeviceThatNamesSomeoneElseAsItsAdmitterIsNotAdmitted() {
        val keys = PhKeys(MemoryStore())
        val document = keys.ensure()!!
        val self = document.devices[0]

        /* the signature is the first device's, but the document claims the account made it */
        val relabelled = self.copy(admittedBy = "some-other-device")
        assertFalse(PhKeys.verifyDevice(document.accountKey, relabelled, listOf(relabelled)))
    }

    @Test
    fun aSecondDeviceIsAdmittedByTheFirst() {
        val keys = PhKeys(MemoryStore())
        val document = keys.ensure()!!
        val first = document.devices[0]

        val second = keys.newPair()
        val secondId = PhPrimitives.b64u(PhPrimitives.randomBytes(16))
        val message = PhKeys.admissionMessage(document.accountPubB64(), secondId, second.pubB64(), first.id)
        val device = PhKeys.Device(
            id = secondId,
            pub = second.pub,
            admittedBy = first.id,
            sig = PhPrimitives.sign(document.deviceKey.privateKey(), message),
            addedAt = 1L
        )

        assertTrue(PhKeys.verifyDevice(document.accountKey, device, listOf(first, device)))
        assertEquals(2, document.copy(devices = listOf(first, device)).admitted().size)

        /* a device naming an admitter that is not in the list is nobody */
        assertFalse(PhKeys.verifyDevice(document.accountKey, device, listOf(device)))
    }

    @Test
    fun theSignedMessageIsBuiltFromTheWireStrings() {
        val message = PhKeys.admissionMessage("BJ1account", "kQ3device", "BFzdevice", PhKeys.ADMITTED_BY_ACCOUNT)
        assertEquals(
            "ph/device/v1|BJ1account|kQ3device|BFzdevice|account",
            String(message, Charsets.UTF_8)
        )
    }

    @Test
    fun adoptingAnAccountKeyKeepsThisDevicesOwnKey() {
        val store = MemoryStore()
        val keys = PhKeys(store)
        val mine = keys.ensure()!!

        val account = keys.newPair()
        /* the linking phone holds the account key, so it is the one that admits this device */
        val admitted = keys.adopt(
            accountKey = account,
            admittedBy = PhKeys.ADMITTED_BY_ACCOUNT,
            sig = PhPrimitives.sign(
                account.privateKey(),
                PhKeys.admissionMessage(account.pubB64(), mine.deviceId, mine.devicePubB64(), PhKeys.ADMITTED_BY_ACCOUNT)
            ),
            devices = emptyList(),
            epoch = 4L
        )
        assertNotNull(admitted)
        admitted!!

        assertEquals(account.pubB64(), admitted.accountPubB64())
        assertArrayEquals(mine.deviceKey.priv, admitted.deviceKey.priv)
        assertEquals(4L, admitted.epoch)
        assertTrue(PhKeys.verifyDevice(admitted.accountKey, admitted.devices[0], admitted.devices))
    }
}
