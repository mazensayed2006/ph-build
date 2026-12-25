package com.devicehealth.app.crypto

/*
 * OURS. The number two people read to each other, derived from the keys and from nothing else.
 *
 * The one the app shows today is `SHA-256(peerId:username)` - sixty digits of a hash of a row id and a
 * name the worker handed the phone. It cannot detect a swapped key, because no key is in it, and it
 * was displayed as though it were a guarantee.
 *
 * This one is built from the two account keys and every device key that can still read: the same
 * material on both phones, so the same number, and any addition or removal moves it. Revoked devices
 * are deliberately left out - the number describes who can read now, and leaving them in would mean a
 * removed device could never be forgotten and "remove then re-add" would never come back to the number
 * it started from. The epoch is left out too: the number is a function of keys alone.
 *
 * The two sides are ordered by user id, not by "self" and "peer", so each phone builds the same string.
 */
object PhSafetyNumber {

    const val GROUPS = 12
    const val GROUP_DIGITS = 5
    private const val BITS_PER_GROUP = 20
    private const val LABEL = "ph/safety/v1"

    data class Device(val id: String, val pub: String)

    /** One account as the registry reports it: its account key and the devices that are not revoked. */
    data class Side(val userId: Long, val accountKeyPub: String, val devices: List<Device>)

    /** Twelve groups of five digits, the shape the screen prints. */
    fun of(a: Side, b: Side): String {
        val sides = listOf(a, b).sortedBy { it.userId }
        val material = StringBuilder(LABEL)
        for (side in sides) {
            material.append('|')
            material.append(side.userId)
            material.append(':')
            material.append(side.accountKeyPub)
            material.append(':')
            material.append(
                side.devices
                    .filter { it.id.isNotEmpty() }
                    .sortedBy { it.id }
                    .joinToString(",") { it.id + "=" + it.pub }
            )
        }

        val digest = PhPrimitives.sha256(material.toString().toByteArray(Charsets.UTF_8))
        val groups = ArrayList<String>(GROUPS)
        for (group in 0 until GROUPS) {
            var value = 0
            for (bit in 0 until BITS_PER_GROUP) {
                val at = group * BITS_PER_GROUP + bit
                val byte = digest[at / 8].toInt() and 0xff
                value = (value shl 1) or ((byte shr (7 - (at % 8))) and 1)
            }
            groups.add((value % 100000).toString().padStart(GROUP_DIGITS, '0'))
        }
        return groups.joinToString(" ")
    }
}
