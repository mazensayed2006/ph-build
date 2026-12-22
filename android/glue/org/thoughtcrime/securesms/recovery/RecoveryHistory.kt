/*
 * History: the part that makes a restore feel like a restore.
 *
 * A new phone with the right identity key can read anything sent after it arrives, but the
 * conversation before it is gone unless the device kept a copy. So the device keeps one: every message
 * is appended to a snapshot that is sealed on the phone with `historyKey` (which is itself inside the
 * sealed material, so only a restored identity can open it) and uploaded to the server as opaque
 * bytes.
 *
 * Two layers, deliberately:
 *   - the snapshot is sealed with `historyKey`, so the server sees nothing;
 *   - inside it, each body is sealed with the conversation key and each attachment key rides inside
 *     its message, exactly as the live store keeps them. A snapshot on its own is therefore not
 *     enough to read a message: the identity has to come back first, which is what makes the media
 *     path "the key derives from the conversation" true rather than asserted.
 *
 * The snapshot is a full snapshot on every flush, not a delta. At this app's size that is a few
 * kilobytes; if a conversation ever grows past that, the format's version byte is where a delta
 * starts.
 */
package org.thoughtcrime.securesms.recovery

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * What the snapshot keeps about one attachment. There is no per-file key: every attachment is sealed
 * with the conversation key and only the nonce changes per file, so the snapshot needs the nonce, the
 * algorithm tag and the plaintext size, and the key comes back with the identity.
 */
data class HistoryAttachment(
  val id: String,
  val mime: String,
  /** Size of the stored ciphertext, which is what the media store holds under [id]. */
  val size: Long,
  /** `AES-256-GCM/conv` today; the tag is what lets a future scheme coexist with old files. */
  val alg: String,
  /** The GCM nonce, base64url. Without it the restored device cannot open the file at all. */
  val iv: String,
  val plainSize: Long
)

data class HistoryRecord(
  val id: String,
  val peer: String,
  val timestamp: Long,
  val outgoing: Boolean,
  /** The message body, sealed under the conversation key. */
  val sealedBody: ByteArray,
  val attachments: List<HistoryAttachment>
) {

  fun body(material: RecoveryMaterial): ByteArray =
    HistoryCrypto.open(material.conversationKey(peer), sealedBody)

  companion object {
    fun create(
      material: RecoveryMaterial,
      id: String,
      peer: String,
      timestamp: Long,
      outgoing: Boolean,
      body: ByteArray,
      attachments: List<HistoryAttachment>,
      random: SecureRandom
    ): HistoryRecord {
      return HistoryRecord(
        id = id,
        peer = peer,
        timestamp = timestamp,
        outgoing = outgoing,
        sealedBody = HistoryCrypto.seal(material.conversationKey(peer), body, random),
        attachments = attachments
      )
    }
  }
}

object HistoryCrypto {

  fun seal(key: ByteArray, plaintext: ByteArray, random: SecureRandom): ByteArray {
    val nonce = ByteArray(12).also { random.nextBytes(it) }
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
    return nonce + cipher.doFinal(plaintext)
  }

  fun open(key: ByteArray, sealed: ByteArray): ByteArray {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, sealed.copyOfRange(0, 12)))
    return cipher.doFinal(sealed.copyOfRange(12, sealed.size))
  }
}

/** One decoded snapshot: the messages, the ids that were deleted, and its sequence number. */
data class Snapshot(val seq: Long, val records: List<HistoryRecord>, val tombstones: Set<String>)

object HistorySnapshot {

  private val MAGIC = byteArrayOf('S'.code.toByte(), 'N'.code.toByte(), 'A'.code.toByte(), 'P'.code.toByte())
  const val VERSION = 2

  fun encode(material: RecoveryMaterial, records: List<HistoryRecord>, tombstones: Set<String>, seq: Long): ByteArray {
    val raw = encodeRaw(material, records, tombstones, seq)
    return byteArrayOf(VERSION.toByte()) + deflate(raw)
  }

  private fun encodeRaw(material: RecoveryMaterial, records: List<HistoryRecord>, tombstones: Set<String>, seq: Long): ByteArray {
    val writer = ByteWriter()
      .raw(MAGIC)
      .u8(VERSION)
      .u64(seq)
      .string(material.aci)
      .u32(records.size)
    for (record in records) {
      writer
        .string(record.id)
        .string(record.peer)
        .u64(record.timestamp)
        .u8(if (record.outgoing) 1 else 0)
        .bytes(record.sealedBody)
        .u8(record.attachments.size)
      for (attachment in record.attachments) {
        writer
          .string(attachment.id)
          .string(attachment.mime)
          .u64(attachment.size)
          .string(attachment.alg)
          .string(attachment.iv)
          .u64(attachment.plainSize)
      }
    }
    // a deleted message must not come back, even from an older snapshot: the id is remembered here
    writer.u32(tombstones.size)
    for (id in tombstones) writer.string(id)
    return writer.toByteArray()
  }

  fun decode(material: RecoveryMaterial, bytes: ByteArray): Snapshot {
    val version = bytes[0].toInt() and 0xff
    check(version == VERSION) { "unknown snapshot version: $version" }
    val reader = ByteReader(inflate(bytes.copyOfRange(1, bytes.size)))
    check(reader.raw(4).contentEquals(MAGIC)) { "not a history snapshot" }
    val innerVersion = reader.u8()
    check(innerVersion == VERSION) { "unknown inner snapshot version: $innerVersion" }
    val seq = reader.u64()
    val aci = reader.string()
    check(aci == material.aci) { "snapshot belongs to another account" }
    val count = reader.u32()
    val records = ArrayList<HistoryRecord>(count)
    repeat(count) {
      val id = reader.string()
      val peer = reader.string()
      val timestamp = reader.u64()
      val outgoing = reader.u8() == 1
      val body = reader.bytes()
      val attachments = ArrayList<HistoryAttachment>()
      repeat(reader.u8()) {
        attachments.add(
          HistoryAttachment(
            id = reader.string(),
            mime = reader.string(),
            size = reader.u64(),
            alg = reader.string(),
            iv = reader.string(),
            plainSize = reader.u64()
          )
        )
      }
      records.add(HistoryRecord(id, peer, timestamp, outgoing, body, attachments))
    }
    val tombstones = LinkedHashSet<String>()
    repeat(reader.u32()) { tombstones.add(reader.string()) }
    reader.expectEnd()
    return Snapshot(seq, records.filterNot { it.id in tombstones }, tombstones)
  }

  /** Sealed on the device with `historyKey`; the AAD pins the account and the sequence number. */
  fun seal(
    material: RecoveryMaterial,
    records: List<HistoryRecord>,
    tombstones: Set<String>,
    seq: Long,
    random: SecureRandom
  ): ByteArray {
    val plaintext = encode(material, records, tombstones, seq)
    val nonce = ByteArray(12).also { random.nextBytes(it) }
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(material.historyKey, "AES"), GCMParameterSpec(128, nonce))
    cipher.updateAAD(aad(material.aci, seq))
    return nonce + cipher.doFinal(plaintext)
  }

  fun open(material: RecoveryMaterial, sealed: ByteArray, seq: Long): Snapshot {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(material.historyKey, "AES"), GCMParameterSpec(128, sealed.copyOfRange(0, 12)))
    cipher.updateAAD(aad(material.aci, seq))
    val plaintext = cipher.doFinal(sealed.copyOfRange(12, sealed.size))
    return decode(material, plaintext)
  }

  /**
   * The snapshot is compressed before it is sealed. It is repetitive (ids, mime types, the same peer
   * over and over), so it shrinks by roughly 3-5x, which is what keeps a long conversation under the
   * worker's 1 MiB cap. Compression happens before encryption, so the server still sees only noise.
   */
  private fun deflate(data: ByteArray): ByteArray {
    val deflater = java.util.zip.Deflater(java.util.zip.Deflater.BEST_SPEED)
    deflater.setInput(data)
    deflater.finish()
    val out = java.io.ByteArrayOutputStream(data.size / 3 + 64)
    val buffer = ByteArray(8192)
    while (!deflater.finished()) {
      val n = deflater.deflate(buffer)
      out.write(buffer, 0, n)
    }
    deflater.end()
    return out.toByteArray()
  }

  private fun inflate(data: ByteArray): ByteArray {
    val inflater = java.util.zip.Inflater()
    inflater.setInput(data)
    val out = java.io.ByteArrayOutputStream(data.size * 4)
    val buffer = ByteArray(8192)
    while (!inflater.finished()) {
      val n = inflater.inflate(buffer)
      if (n == 0 && inflater.needsInput()) break
      out.write(buffer, 0, n)
    }
    inflater.end()
    return out.toByteArray()
  }

  private fun aad(aci: String, seq: Long): ByteArray = "ph/history/v1|$aci|$seq".toByteArray(Charsets.UTF_8)
}

/**
 * The writer. The app calls [append] from the same place it stores a message, and a background job
 * calls [maybeFlush] on a timer; nothing here needs the screen to be open.
 */
class HistorySync(
  private val server: RecoveryServer,
  private val random: SecureRandom = SecureRandom(),
  private val flushIntervalMillis: Long = 60_000
) {

  private var records: List<HistoryRecord> = emptyList()
  private val tombstones = LinkedHashSet<String>()
  private var seq: Long = 0
  private var lastFlush: Long = 0

  fun append(material: RecoveryMaterial, record: HistoryRecord, nowMillis: Long = System.currentTimeMillis()) {
    records = records + record
    if (lastFlush == 0L) lastFlush = nowMillis // the clock starts at the first message, not at zero
    maybeFlush(material, nowMillis)
  }

  /**
   * A message the user deleted. It leaves the snapshot and its id is remembered, so restoring an
   * older snapshot cannot bring it back.
   */
  fun remove(id: String) {
    records = records.filterNot { it.id == id }
    tombstones.add(id)
  }

  fun maybeFlush(material: RecoveryMaterial, nowMillis: Long = System.currentTimeMillis()) {
    if (records.isNotEmpty() && nowMillis - lastFlush >= flushIntervalMillis) flush(material, nowMillis)
  }

  /** Seal everything and upload it. Answers the sequence number that was written. */
  fun flush(material: RecoveryMaterial, nowMillis: Long = System.currentTimeMillis()): Long {
    seq += 1
    server.putHistory(material.aci, seq, HistorySnapshot.seal(material, records, tombstones, seq, random))
    lastFlush = nowMillis
    return seq
  }

  fun size(): Int = records.size

  companion object {
    /**
     * The restore path: newest snapshot first, then the one before it if the newest is torn. Deletions
     * are collected from every readable snapshot, so a message deleted after an older snapshot was
     * written cannot come back through the fallback.
     */
    fun restore(server: RecoveryServer, material: RecoveryMaterial): List<HistoryRecord> {
      val decoded = ArrayList<Snapshot>()
      for ((seq, blob) in server.history(material.aci)) {
        try {
          decoded.add(HistorySnapshot.open(material, blob, seq))
        } catch (e: Exception) {
          // a half-written upload, or a snapshot from another key: try the one before it
        }
      }
      val newest = decoded.firstOrNull() ?: error("no readable history snapshot for ${material.aci}")
      val deleted = decoded.flatMap { it.tombstones }.toSet()
      return newest.records.filterNot { it.id in deleted }
    }
  }
}
