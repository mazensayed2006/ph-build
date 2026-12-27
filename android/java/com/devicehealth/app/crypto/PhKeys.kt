package com.devicehealth.app.crypto

import java.io.ByteArrayOutputStream
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom

/*
 * OURS. This install's keys, and the proof that they belong to the account.
 *
 * Three things live here, and they are the whole of the new identity layer:
 *
 *   account key   P-256, made once on the first device of the account. It does not change when a device
 *                 comes or goes - it is what the other account pins, and what the safety number is built
 *                 from. It is not the conversation key and it is not derived from the password.
 *   device key    P-256, made here on this install. Every device has its own, which is what stops two
 *                 phones overwriting each other's published key the way one slot per account did.
 *   device list   the account's devices as this phone last knew them, each one carrying the signature
 *                 that admitted it: by the account key (the first device), or by an existing device
 *                 (every later one). A device that was not admitted by one of those is not in the list.
 *
 * The document is binary and fixed-size where it can be, so it is written and read without a JSON
 * library: the JVM harness runs this code exactly as the phone does, and `org.json` on the runner is a
 * stub. It is stored by whatever [Store] the caller hands in - the wrapped file on the phone, a map in
 * the test - so this class holds no Android dependency at all.
 *
 * Nothing here talks to the network. Publishing, refreshing and revocation are the registry's job
 * (`PhRegistry`); this is only what the phone holds.
 */
class PhKeys(private val store: Store, private val random: SecureRandom = SecureRandom()) {

    /** Where the document is kept. On the phone it is a wrapped file; in the test it is a map. */
    interface Store {
        fun load(): String
        fun save(plain: String): Boolean

        /** The "forget this device" wipe. Never a sign-out. */
        fun forget(): Boolean
    }

    data class PhKey(val priv: ByteArray, val pub: ByteArray) {
        fun privateKey(): PrivateKey = PhPrimitives.privateFromScalar(priv)
        fun publicKey(): PublicKey = PhPrimitives.publicFromRaw(pub)
        fun pubB64(): String = PhPrimitives.b64u(pub)
    }

    data class Device(
        val id: String,
        val pub: ByteArray,
        val admittedBy: String,
        val sig: ByteArray,
        val addedAt: Long
    ) {
        fun pubB64(): String = PhPrimitives.b64u(pub)
    }

    data class Document(
        val accountKey: PhKey,
        val deviceId: String,
        val deviceKey: PhKey,
        val devices: List<Device>,
        val epoch: Long
    ) {
        fun accountPubB64(): String = accountKey.pubB64()
        fun devicePubB64(): String = deviceKey.pubB64()

        /** The message this device signed when it was admitted; the worker verifies the same bytes. */
        fun admissionMessage(device: Device): ByteArray =
            PhKeys.admissionMessage(accountKey.pubB64(), device.id, device.pubB64(), device.admittedBy)

        /** Every device whose signature checks out, which is the only list anything may trust. */
        fun admitted(): List<Device> = devices.filter { PhKeys.verifyDevice(accountKey, it, devices) }
    }

    fun read(): Document? {
        val text = try { store.load() } catch (t: Throwable) { "" }
        if (text.isEmpty()) return null
        return try { decode(text) } catch (t: Throwable) { null }
    }

    /**
     * The document, made on this install if this is the first run.
     *
     * The first device of an account makes the account key and admits itself with it; every later
     * install gets the account key from the phone that linked it (see `adopt`), so this only ever mints
     * one when there is nothing at all.
     */
    fun ensure(now: Long = System.currentTimeMillis()): Document? {
        read()?.let { return it }

        val account = newPair()
        val device = newPair()
        val deviceId = PhPrimitives.b64u(PhPrimitives.randomBytes(16, random))
        val admitted = Device(
            id = deviceId,
            pub = device.pub,
            admittedBy = ADMITTED_BY_ACCOUNT,
            sig = ByteArray(0),
            addedAt = now
        )
        val self = admitted.copy(
            sig = PhPrimitives.sign(account.privateKey(), admissionMessage(account.pubB64(), deviceId, device.pubB64(), ADMITTED_BY_ACCOUNT))
        )
        val document = Document(account, deviceId, device, listOf(self), 1L)
        if (!write(document)) return null
        return document
    }

    /**
     * OURS: take the account key a linking phone handed over, and keep this install's own device key.
     *
     * This is how a second device joins: the account key travels (sealed to this device), the device key
     * stays here and is never shared, and the phone that linked it signs this device's admission with
     * the account key - which is why [admittedBy] is `"account"` on this path and the signature is not
     * this phone's own. A device may not admit itself with its own key.
     */
    fun adopt(accountKey: PhKey, admittedBy: String, sig: ByteArray, devices: List<Device>, epoch: Long, now: Long = System.currentTimeMillis()): Document? {
        val current = read()
        val deviceKey = current?.deviceKey ?: newPair()
        val deviceId = current?.deviceId ?: PhPrimitives.b64u(PhPrimitives.randomBytes(16, random))
        val mine = Device(deviceId, deviceKey.pub, admittedBy, sig, now)
        val document = Document(accountKey, deviceId, deviceKey, (devices + mine).distinctBy { it.id }, epoch)
        if (!write(document)) return null
        return document
    }

    fun write(document: Document): Boolean = try {
        store.save(encode(document))
    } catch (t: Throwable) {
        false
    }

    /** Forgets everything: the "forget this device" path, never a sign-out. */
    fun clear(): Boolean = try { store.forget() } catch (t: Throwable) { false }

    fun newPair(): PhKey {
        val pair = PhPrimitives.newKeyPair(random)
        return PhKey(PhPrimitives.scalar(pair.private), PhPrimitives.raw(pair.public))
    }

    /* ---------- the document on disk ---------- */

    private fun encode(document: Document): String {
        val out = ByteArrayOutputStream()
        out.write(MAGIC)
        out.write(FORMAT.toInt())
        out.write(document.accountKey.priv)
        out.write(document.accountKey.pub)
        out.write(document.deviceKey.priv)
        out.write(document.deviceKey.pub)
        writeText(out, document.deviceId)
        out.write((document.epoch ushr 56).toInt() and 0xff)
        out.write((document.epoch ushr 48).toInt() and 0xff)
        out.write((document.epoch ushr 40).toInt() and 0xff)
        out.write((document.epoch ushr 32).toInt() and 0xff)
        out.write((document.epoch ushr 24).toInt() and 0xff)
        out.write((document.epoch ushr 16).toInt() and 0xff)
        out.write((document.epoch ushr 8).toInt() and 0xff)
        out.write(document.epoch.toInt() and 0xff)
        val devices = document.devices
        out.write((devices.size ushr 8) and 0xff)
        out.write(devices.size and 0xff)
        for (device in devices) {
            writeText(out, device.id)
            out.write(device.pub)
            writeText(out, device.admittedBy)
            out.write(device.sig)
            for (shift in 56 downTo 0 step 8) out.write((device.addedAt ushr shift).toInt() and 0xff)
        }
        return PhPrimitives.b64u(out.toByteArray())
    }

    private fun decode(text: String): Document {
        val bytes = PhPrimitives.unb64u(text)
        var at = 0
        require(bytes.size > MAGIC.size + 1) { "not a key document" }
        for (i in MAGIC.indices) {
            require(bytes[i] == MAGIC[i]) { "not a key document" }
        }
        at = MAGIC.size
        require(bytes[at] == FORMAT) { "unknown key document version" }
        at++

        val accountPriv = bytes.copyOfRange(at, at + PhPrimitives.SCALAR_BYTES); at += PhPrimitives.SCALAR_BYTES
        val accountPub = bytes.copyOfRange(at, at + PhPrimitives.POINT_BYTES); at += PhPrimitives.POINT_BYTES
        val devicePriv = bytes.copyOfRange(at, at + PhPrimitives.SCALAR_BYTES); at += PhPrimitives.SCALAR_BYTES
        val devicePub = bytes.copyOfRange(at, at + PhPrimitives.POINT_BYTES); at += PhPrimitives.POINT_BYTES
        val deviceId = readText(bytes, at).also { at = it.second }.first
        var epoch = 0L
        for (i in 0 until 8) {
            epoch = (epoch shl 8) or (bytes[at + i].toLong() and 0xff)
        }
        at += 8
        val count = ((bytes[at].toInt() and 0xff) shl 8) or (bytes[at + 1].toInt() and 0xff)
        at += 2
        val devices = ArrayList<Device>(count)
        for (i in 0 until count) {
            val id = readText(bytes, at).also { at = it.second }.first
            val pub = bytes.copyOfRange(at, at + PhPrimitives.POINT_BYTES); at += PhPrimitives.POINT_BYTES
            val admittedBy = readText(bytes, at).also { at = it.second }.first
            val sig = bytes.copyOfRange(at, at + PhPrimitives.SIG_BYTES); at += PhPrimitives.SIG_BYTES
            var addedAt = 0L
            for (j in 0 until 8) {
                addedAt = (addedAt shl 8) or (bytes[at + j].toLong() and 0xff)
            }
            at += 8
            devices.add(Device(id, pub, admittedBy, sig, addedAt))
        }
        return Document(PhKey(accountPriv, accountPub), deviceId, PhKey(devicePriv, devicePub), devices, epoch)
    }

    private fun writeText(out: ByteArrayOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        require(bytes.size <= 255) { "text field is longer than 255 bytes" }
        out.write(bytes.size)
        out.write(bytes)
    }

    private fun readText(bytes: ByteArray, from: Int): kotlin.Pair<String, Int> {
        val length = bytes[from].toInt() and 0xff
        val text = String(bytes, from + 1, length, Charsets.UTF_8)
        return Pair(text, from + 1 + length)
    }

    companion object {
        const val ADMITTED_BY_ACCOUNT = "account"

        private val MAGIC = byteArrayOf('P'.code.toByte(), 'H'.code.toByte(), 'K'.code.toByte(), 'E'.code.toByte())
        private const val FORMAT: Byte = 1

        /**
         * The bytes a device signs, and the bytes the worker verifies.
         *
         * Built from the base64url strings exactly as they travel, so the two sides cannot disagree
         * about the encoding: the server concatenates what it received, and so does the signer.
         */
        fun admissionMessage(accountPubB64: String, deviceId: String, devicePubB64: String, admittedBy: String): ByteArray =
            ("ph/device/v1|" + accountPubB64 + "|" + deviceId + "|" + devicePubB64 + "|" + admittedBy)
                .toByteArray(Charsets.UTF_8)

        /**
         * Whether a device's signature checks out: by the account key when it was the first device, or
         * by the device it names when it was a later one. A chain that names a device which is not in
         * the list, or a device that is not itself admitted, does not count.
         */
        fun verifyDevice(accountKey: PhKey, device: Device, all: List<Device>, depth: Int = 0): Boolean {
            if (depth > 8) return false
            if (device.sig.size != PhPrimitives.SIG_BYTES) return false
            val message = admissionMessage(accountKey.pubB64(), device.id, device.pubB64(), device.admittedBy)
            if (device.admittedBy == ADMITTED_BY_ACCOUNT) {
                return PhPrimitives.verify(accountKey.publicKey(), message, device.sig)
            }
            val admitter = all.firstOrNull { it.id == device.admittedBy } ?: return false
            if (admitter.id == device.id) return false
            if (!PhPrimitives.verify(PhPrimitives.publicFromRaw(admitter.pub), message, device.sig)) return false
            return verifyDevice(accountKey, admitter, all, depth + 1)
        }
    }
}
