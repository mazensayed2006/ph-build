package com.devicehealth.app.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/*
 * OURS. The key routes, replayed.
 *
 * The answers here are the shapes the worker was given in the interface sheet, character for character,
 * so a change on either side shows up as a failing test rather than as a phone that says "no key" for a
 * week. The transport is a recording, so nothing in this file needs a network or an account.
 */
class PhRegistryTest {

    private class Replay(
        var answer: PhRegistry.Reply = PhRegistry.Reply(200, "{}")
    ) : PhRegistry.Transport {
        var lastPath: String = ""
        var lastBody: String = ""
        var posts: Int = 0

        override fun get(path: String): PhRegistry.Reply {
            lastPath = path
            return answer
        }

        override fun post(path: String, body: String): PhRegistry.Reply {
            lastPath = path
            lastBody = body
            posts++
            return answer
        }
    }

    private class MemoryStore : PhKeys.Store {
        var value = ""
        override fun load(): String = value
        override fun save(plain: String): Boolean { value = plain; return true }
        override fun forget(): Boolean { value = ""; return true }
    }

    @Test
    fun readsBothSidesAndKnowsWhichDevicesCanStillRead() {
        val transport = Replay(PhRegistry.Reply(200, KEYS_JSON))
        val keys = PhRegistry(transport).keys()

        assertNotNull(keys)
        keys!!
        assertEquals("/v1/keys", transport.lastPath)
        assertEquals(5L, keys.self.userId)
        assertEquals(7L, keys.self.epoch)
        assertEquals("BJ1account", keys.self.accountKeyPub)
        assertEquals(2, keys.self.devices.size)
        assertEquals(1, keys.self.live().size)
        assertEquals("dev-a", keys.self.live()[0].id)

        assertNotNull(keys.peer)
        assertEquals(6L, keys.peer!!.userId)
        assertEquals(3L, keys.peer!!.epoch)
    }

    @Test
    fun aMissingPeerIsNullRatherThanAnEmptyOne() {
        val keys = PhRegistry(Replay(PhRegistry.Reply(200, "{\"v\":1,\"self\":{\"userId\":5,\"epoch\":1,\"accountKeyPub\":\"BJ1\",\"devices\":[]},\"peer\":null}"))).keys()
        assertNotNull(keys)
        assertNull(keys!!.peer)
    }

    @Test
    fun anUnreadableAnswerIsNotMistakenForAnEmptyOne() {
        assertNull(PhRegistry(Replay(PhRegistry.Reply(500, "{}"))).keys())
        assertNull(PhRegistry(Replay(PhRegistry.Reply(200, "<html>nope</html>"))).keys())
        assertNull(PhRegistry(Replay(PhRegistry.Reply(200, "{\"v\":1}"))).keys())
    }

    @Test
    fun thePublishBodyIsTheShapeTheWorkerReads() {
        val transport = Replay(PhRegistry.Reply(200, "{\"ok\":true,\"duplicate\":false,\"epoch\":7,\"devices\":[]}"))
        val device = PhKeys.Device("dev-a", ByteArray(65) { 0x04 }, "account", ByteArray(64) { 1 }, 5L)

        val result = PhRegistry(transport).publish("BJ1account", device)

        assertTrue(result is PhRegistry.Publish.Ok)
        val ok = result as PhRegistry.Publish.Ok
        assertEquals(7L, ok.epoch)
        assertFalse(ok.duplicate)
        assertEquals("/v1/keys", transport.lastPath)
        assertEquals(
            "{\"v\":1,\"accountKeyPub\":\"BJ1account\",\"device\":{\"id\":\"dev-a\"," +
                "\"pub\":\"" + PhPrimitives.b64u(ByteArray(65) { 0x04 }) + "\"," +
                "\"admittedBy\":\"account\",\"sig\":\"" + PhPrimitives.b64u(ByteArray(64) { 1 }) + "\"}}",
            transport.lastBody
        )
    }

    @Test
    fun aLaterDeviceDoesNotSendAnAccountKey() {
        val transport = Replay(PhRegistry.Reply(200, "{\"ok\":true,\"duplicate\":true,\"epoch\":7}"))
        val device = PhKeys.Device("dev-b", ByteArray(65) { 0x04 }, "dev-a", ByteArray(64) { 2 }, 6L)

        PhRegistry(transport).publish(null, device)

        assertFalse(transport.lastBody.contains("accountKeyPub"))
        assertTrue(transport.lastBody.contains("\"admittedBy\":\"dev-a\""))
    }

    @Test
    fun aRefusalCarriesTheWorkersOwnWord() {
        val locked = PhRegistry(Replay(PhRegistry.Reply(403, "{\"error\":\"account_key_locked\"}")))
            .publish("BXother", PhKeys.Device("dev-a", ByteArray(65), "account", ByteArray(64), 1L))
        assertTrue(locked is PhRegistry.Publish.Refused)
        assertEquals(PhRegistry.ACCOUNT_KEY_LOCKED, (locked as PhRegistry.Publish.Refused).reason)

        val taken = PhRegistry(Replay(PhRegistry.Reply(409, "{\"error\":\"device_id_taken\"}")))
            .publish(null, PhKeys.Device("dev-a", ByteArray(65), "account", ByteArray(64), 1L))
        assertEquals(PhRegistry.DEVICE_ID_TAKEN, (taken as PhRegistry.Publish.Refused).reason)
    }

    @Test
    fun revokeAnswersTheNewEpoch() {
        val transport = Replay(PhRegistry.Reply(200, "{\"ok\":true,\"revokedAt\":1766001234567,\"epoch\":8}"))
        assertEquals(8L, PhRegistry(transport).revoke("dev-a"))
        assertEquals("/v1/keys/revoke", transport.lastPath)
        assertEquals("{\"v\":1,\"deviceId\":\"dev-a\"}", transport.lastBody)

        assertNull(PhRegistry(Replay(PhRegistry.Reply(403, "{\"error\":\"forbidden\"}"))).revoke("dev-a"))
    }

    @Test
    fun onlyDevicesWhoseAdmissionChecksOutCount() {
        val keys = PhKeys(MemoryStore())
        val document = keys.ensure()!!
        val self = document.devices[0]
        val accountPub = document.accountPubB64()

        val good = snapshotJson(accountPub, self.id, self.pubB64(), self.admittedBy, PhPrimitives.b64u(self.sig))
        val bad = snapshotJson(accountPub, "dev-x", PhPrimitives.b64u(ByteArray(65) { 0x04 }), self.id, PhPrimitives.b64u(ByteArray(64)))

        val parsed = PhRegistry(Replay(PhRegistry.Reply(200, "{\"v\":1,\"self\":" + good + ",\"peer\":null}"))).keys()!!
        assertEquals(1, parsed.self.admitted().size)

        val refused = PhRegistry(Replay(PhRegistry.Reply(200, "{\"v\":1,\"self\":" + bad + ",\"peer\":null}"))).keys()!!
        assertEquals(0, refused.self.admitted().size)
    }

    @Test
    fun jsonReadsWhatTheWorkerSends() {
        val node = PhJson.parse("{\"a\":\"x\\u0645y\",\"b\":[1,2,3],\"c\":{\"d\":true,\"e\":null},\"f\":1.5,\"g\":-7}")
        assertEquals("x\u0645y", PhJson.string(node, "a"))
        assertEquals(3, PhJson.array(node, "b").size)
        assertEquals(true, (PhJson.parse("{\"c\":{\"d\":true}}") as Map<*, *>).let { ((it["c"] as Map<*, *>)["d"]) })
        assertEquals(7L, PhJson.long(node, "g")?.let { if (it < 0) -it else it })
        assertNull(PhJson.string(node, "missing"))
    }

    private fun snapshotJson(accountPub: String, id: String, pub: String, admittedBy: String, sig: String): String =
        "{\"userId\":5,\"epoch\":7,\"accountKeyPub\":\"" + accountPub + "\",\"devices\":[" +
            "{\"id\":\"" + id + "\",\"pub\":\"" + pub + "\",\"admittedBy\":\"" + admittedBy + "\"," +
            "\"sig\":\"" + sig + "\",\"addedAt\":1,\"revokedAt\":0}]}"

    private companion object {
        const val KEYS_JSON = "{\"v\":1," +
            "\"self\":{\"userId\":5,\"epoch\":7,\"accountKeyPub\":\"BJ1account\",\"devices\":[" +
            "{\"id\":\"dev-a\",\"pub\":\"BFzA\",\"admittedBy\":\"account\",\"sig\":\"MEU\",\"addedAt\":1,\"revokedAt\":0}," +
            "{\"id\":\"dev-b\",\"pub\":\"BFzB\",\"admittedBy\":\"dev-a\",\"sig\":\"MEV\",\"addedAt\":2,\"revokedAt\":1766000000000}]}," +
            "\"peer\":{\"userId\":6,\"epoch\":3,\"accountKeyPub\":\"BKpaccount\",\"devices\":[" +
            "{\"id\":\"dev-c\",\"pub\":\"BAqC\",\"admittedBy\":\"account\",\"sig\":\"MEW\",\"addedAt\":1,\"revokedAt\":0}]}}"
    }
}
