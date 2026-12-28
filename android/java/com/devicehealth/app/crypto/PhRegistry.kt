package com.devicehealth.app.crypto

/*
 * OURS. The worker's key routes, as this app calls them.
 *
 * Three routes, and they are the whole of what the server knows about identity:
 *
 *   GET  /v1/keys          this account's key and device list, and the other account's
 *   POST /v1/keys          publish this device's key with the signature that admitted it
 *   POST /v1/keys/revoke   stop a device: its sessions go, and its key stops being handed out
 *
 * The transport is an interface, so the caller supplies the session and the base URL once and this
 * class never learns where either came from - and the harness can replay a recorded answer without a
 * network. Nothing here decides whether a key is trustworthy: that is `PhKeys.verifyDevice`, on the
 * device, against the account key this phone pinned when the two accounts paired.
 *
 * What this class does have to get exactly right is the shape: the worker refuses a body it cannot
 * read, and the failure it gives back is the only clue. `Refused` carries the worker's own word for it
 * (`account_key_locked`, `device_id_taken`, `bad_sig`, `unknown_admitter`) so the screen can say the
 * true sentence instead of "something went wrong".
 */
class PhRegistry(private val transport: Transport) {

    /** Where the calls go. One implementation on the phone, a replaying one in the harness. */
    interface Transport {
        fun get(path: String): Reply
        fun post(path: String, body: String): Reply
    }

    data class Reply(val code: Int, val body: String)

    data class Device(
        val id: String,
        val pub: String,
        val admittedBy: String,
        val sig: String,
        val addedAt: Long,
        val revokedAt: Long
    ) {
        fun live(): Boolean = revokedAt == 0L

        /** The same device as `PhKeys` holds it, for the signature check. */
        fun toKeysDevice(): PhKeys.Device = PhKeys.Device(
            id = id,
            pub = PhPrimitives.unb64u(pub),
            admittedBy = admittedBy,
            sig = PhPrimitives.unb64u(sig),
            addedAt = addedAt
        )
    }

    data class Snapshot(
        val userId: Long,
        val epoch: Long,
        val accountKeyPub: String,
        val devices: List<Device>
    ) {
        /** The devices that can still read. This - and only this - is what a safety number covers. */
        fun live(): List<Device> = devices.filter { it.live() }

        fun keysSide(): PhSafetyNumber.Side = PhSafetyNumber.Side(
            userId = userId,
            accountKeyPub = accountKeyPub,
            devices = live().map { PhSafetyNumber.Device(it.id, it.pub) }
        )

        /** Every device whose admission signature checks out against this account's key. */
        fun admitted(): List<Device> {
            val accountKey = PhKeys.PhKey(ByteArray(0), PhPrimitives.unb64u(accountKeyPub))
            val all = devices.map { it.toKeysDevice() }
            return devices.filter { device -> PhKeys.verifyDevice(accountKey, device.toKeysDevice(), all) }
        }
    }

    data class Keys(val self: Snapshot, val peer: Snapshot?)

    sealed class Publish {
        data class Ok(val epoch: Long, val duplicate: Boolean, val devices: List<Device>) : Publish()
        data class Refused(val code: Int, val reason: String) : Publish()
        data class Failed(val why: String) : Publish()
    }

    /** Both sides, or null when the worker did not answer or answered something unreadable. */
    fun keys(): Keys? {
        val reply = try {
            transport.get(PATH_KEYS)
        } catch (t: Throwable) {
            return null
        }
        if (reply.code != 200) return null
        return try {
            val root = PhJson.parse(reply.body)
            val self = snapshot(root, "self") ?: return null
            Keys(self, snapshot(root, "peer"))
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * Publishes this device. [accountKeyPub] is sent only by the first device of an account - every
     * later one is admitted by a device that already exists, and the worker refuses a different account
     * key for an account that has one.
     */
    fun publish(accountKeyPub: String?, device: PhKeys.Device): Publish {
        val body = buildString {
            append("{\"v\":1")
            if (accountKeyPub != null && accountKeyPub.isNotEmpty()) {
                append(",\"accountKeyPub\":").append(PhJson.quote(accountKeyPub))
            }
            append(",\"device\":{")
            append("\"id\":").append(PhJson.quote(device.id))
            append(",\"pub\":").append(PhJson.quote(device.pubB64()))
            append(",\"admittedBy\":").append(PhJson.quote(device.admittedBy))
            append(",\"sig\":").append(PhJson.quote(PhPrimitives.b64u(device.sig)))
            append("}}")
        }

        val reply = try {
            transport.post(PATH_KEYS, body)
        } catch (t: Throwable) {
            return Publish.Failed(t.javaClass.simpleName + ": " + (t.message ?: ""))
        }
        if (reply.code != 200) return refuse(reply)

        return try {
            val root = PhJson.parse(reply.body)
            Publish.Ok(
                epoch = PhJson.long(root, "epoch") ?: 0L,
                duplicate = (root as? Map<*, *>)?.get("duplicate") == true,
                devices = devices(root)
            )
        } catch (t: Throwable) {
            Publish.Failed("the answer could not be read: " + t.javaClass.simpleName)
        }
    }

    /** Stops a device. Answers the new epoch, or null when the worker refused. */
    fun revoke(deviceId: String): Long? {
        val body = "{\"v\":1,\"deviceId\":" + PhJson.quote(deviceId) + "}"
        val reply = try {
            transport.post(PATH_REVOKE, body)
        } catch (t: Throwable) {
            return null
        }
        if (reply.code != 200) return null
        return try {
            PhJson.long(PhJson.parse(reply.body), "epoch")
        } catch (t: Throwable) {
            null
        }
    }

    /* ---------- reading the answers ---------- */

    private fun snapshot(root: Any?, key: String): Snapshot? {
        val map = root as? Map<*, *> ?: return null
        if (!map.containsKey(key)) return null
        val node = map[key] ?: return null
        val userId = PhJson.long(node, "userId") ?: return null
        return Snapshot(
            userId = userId,
            epoch = PhJson.long(node, "epoch") ?: 0L,
            accountKeyPub = PhJson.string(node, "accountKeyPub").orEmpty(),
            devices = devices(node)
        )
    }

    private fun devices(node: Any?): List<Device> = PhJson.array(node, "devices").mapNotNull { item ->
        val id = PhJson.string(item, "id") ?: return@mapNotNull null
        Device(
            id = id,
            pub = PhJson.string(item, "pub").orEmpty(),
            admittedBy = PhJson.string(item, "admittedBy").orEmpty(),
            sig = PhJson.string(item, "sig").orEmpty(),
            addedAt = PhJson.long(item, "addedAt") ?: 0L,
            revokedAt = PhJson.long(item, "revokedAt") ?: 0L
        )
    }

    private fun refuse(reply: Reply): Publish {
        val reason = try {
            PhJson.string(PhJson.parse(reply.body), "error").orEmpty()
        } catch (t: Throwable) {
            ""
        }
        return Publish.Refused(reply.code, reason)
    }

    companion object {
        const val PATH_KEYS = "/v1/keys"
        const val PATH_REVOKE = "/v1/keys/revoke"

        const val ACCOUNT_KEY_LOCKED = "account_key_locked"
        const val DEVICE_ID_TAKEN = "device_id_taken"
        const val BAD_SIG = "bad_sig"
        const val UNKNOWN_ADMITTER = "unknown_admitter"
    }
}
