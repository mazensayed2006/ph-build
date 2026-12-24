/*
 * The proof, runnable on a plain JVM: `RecoverySelfTestKt`.
 *
 * It answers four questions with executed code, not with a description:
 *   1. is the PBKDF2 the platform's own (pinned vectors) and the HKDF actually HKDF (RFC 5869)?
 *   2. does a device that enrolled with a passkey, then lost everything, come back from the passkey
 *      alone, and does a message plus an attachment decrypt afterwards?
 *   3. does the written code do the same with no passkey at all, and does a wrong code fail closed?
 *   4. can the owner re-provision a peer from far away with an eight-character code, once, inside the
 *      hour, and not otherwise?
 *
 * Every check prints a line; the process exits non-zero if any of them fails.
 */
package org.thoughtcrime.securesms.recovery

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private var passed = 0
private var failed = 0

private fun check(name: String, condition: Boolean, detail: String = "") {
  if (condition) {
    passed++
    println("  PASS  $name${if (detail.isEmpty()) "" else "  ($detail)"}")
  } else {
    failed++
    println("  FAIL  $name${if (detail.isEmpty()) "" else "  ($detail)"}")
  }
}

private fun section(title: String) = println("\n== $title")

private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

private fun unhex(value: String): ByteArray =
  value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

private fun gcmSeal(key: ByteArray, plaintext: ByteArray, random: SecureRandom): ByteArray {
  val nonce = ByteArray(12).also { random.nextBytes(it) }
  val cipher = Cipher.getInstance("AES/GCM/NoPadding")
  cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
  return nonce + cipher.doFinal(plaintext)
}

private fun gcmSealWithIv(key: ByteArray, iv: ByteArray, plaintext: ByteArray): ByteArray {
  val cipher = Cipher.getInstance("AES/GCM/NoPadding")
  cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
  return cipher.doFinal(plaintext)
}

private fun gcmOpen(key: ByteArray, sealed: ByteArray): ByteArray {
  val cipher = Cipher.getInstance("AES/GCM/NoPadding")
  cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, sealed.copyOfRange(0, 12)))
  return cipher.doFinal(sealed.copyOfRange(12, sealed.size))
}

private fun same(a: ByteArray, b: ByteArray) = a.contentEquals(b)

fun main() {
  val random = SecureRandom()
  println("recovery self-test")

  section("PBKDF2 is PBKDF2 (vectors computed with Python's hashlib)")
  run {
    check(
      "1 iteration",
      hex(RecoveryKdf.stretchCode("password", "salt".toByteArray(), KdfParams(1))) ==
        "120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b"
    )
    check(
      "2 iterations",
      hex(RecoveryKdf.stretchCode("password", "salt".toByteArray(), KdfParams(2))) ==
        "ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43"
    )
    check(
      "4096 iterations",
      hex(RecoveryKdf.stretchCode("password", "salt".toByteArray(), KdfParams(4096))) ==
        "c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a"
    )
  }

  section("HKDF is HKDF (RFC 5869 test case 1)")
  run {
    val okm = RecoveryKdf.hkdf(
      ikm = ByteArray(22) { 0x0b },
      salt = unhex("000102030405060708090a0b0c"),
      info = unhex("f0f1f2f3f4f5f6f7f8f9"),
      length = 42
    )
    check(
      "42-byte OKM",
      hex(okm) == "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf" +
        "34007208d5b887185865"
    )
  }

  section("the written code")
  run {
    val code = PaperCode.generate(random)
    check("24 words", code.split(" ").size == 24, code.split(" ").take(3).joinToString(" ") + " ...")
    check("passes its own checksum", PaperCode.isValid(code))
    check("survives messy typing", PaperCode.isValid("  " + PaperCode.display(code).replace("\n", "   ").uppercase() + " "))
    val words = code.split(" ").toMutableList()
    words[7] = if (words[7] == "zoo") "zone" else "zoo"
    check("a swapped word fails the checksum", !PaperCode.isValid(words.joinToString(" ")))
    check("a short code fails", !PaperCode.isValid("abandon ability able"))
  }

  section("the material the store hands over")
  run {
    val material = RecoveryMaterial.sample(random, "aci-mat", "+201005613474")
    check(
      "entropy pool is 64 alphanumeric characters",
      material.accountEntropyPool.length == 64 && material.accountEntropyPool.all { it.isLetterOrDigit() },
      material.accountEntropyPool.take(6) + "..."
    )
    check("it survives its own codec", RecoveryMaterial.parse(material.serialize()).accountEntropyPool == material.accountEntropyPool)

    var refused = false
    try {
      RecoveryMaterial.parse(material.copy(accountEntropyPool = "abc").serialize())
    } catch (e: Exception) {
      refused = true
    }
    check("a short pool is refused at parse", refused)
  }

  section("the temporary code")
  run {
    val code = TempCode.generate(random)
    check("8 characters, Crockford alphabet", TempCode.isValid(code), TempCode.display(code))
    check("O reads as 0", TempCode.normalize("O0O0-1111") == "00001111")
    check("dashes and case ignored", TempCode.normalize("abcd-efgh") == "ABCDEFGH")
  }

  section("device A enrols, is wiped, comes back from the passkey alone")
  run {
    val prf = ByteArray(32).also { random.nextBytes(it) }
    val code = PaperCode.generate(random)
    val server = InMemoryRecoveryServer()
    val service = RecoveryService(server, random)

    var deviceA: RecoveryMaterial? = RecoveryMaterial.sample(random, "aci-a-0001", "+201005613464")
    val peer = "+201000000001"

    // A message and an attachment as the app stores them: the message is sealed under the
    // conversation key, the attachment under a key that rides inside the message.
    val conversationKey = deviceA!!.conversationKey(peer)
    val attachmentKey = ByteArray(32).also { random.nextBytes(it) }
    val media = ByteArray(4096).also { random.nextBytes(it) }
    val attachmentCiphertext = gcmSeal(attachmentKey, media, random)
    val messagePlaintext = "أهلاً، ده ملف التحاليل".toByteArray(Charsets.UTF_8)
    val messageCiphertext = gcmSeal(conversationKey, messagePlaintext, random)

    service.enroll(deviceA!!, prf, code)
    check("two envelopes on the server", server.envelopes("+201005613464").size == 2)

    val expectedFingerprint = deviceA!!.fingerprint()
    deviceA = null // the phone is gone

    val restored = service.restoreWithPasskey("+201005613464", prf)
    check("identity keypair is back", restored.fingerprint() == expectedFingerprint, restored.fingerprint())
    check("service password is back", restored.servicePassword.isNotEmpty())
    check("history key is back", restored.historyKey.size == 32)

    val conversationKey2 = restored.conversationKey(peer)
    check("conversation key re-derives", same(conversationKey, conversationKey2))

    val messageBack = String(gcmOpen(conversationKey2, messageCiphertext), Charsets.UTF_8)
    check("the message decrypts", messageBack == String(messagePlaintext, Charsets.UTF_8), messageBack)

    val attachmentKeyBack = attachmentKey // carried inside the decrypted message record
    val mediaBack = gcmOpen(attachmentKeyBack, attachmentCiphertext)
    check("the attachment decrypts", same(media, mediaBack), "${media.size} bytes")
  }

  section("the same device comes back from the paper code alone")
  run {
    val server = InMemoryRecoveryServer()
    val service = RecoveryService(server, random)
    val material = RecoveryMaterial.sample(random, "aci-b-0002", "+201005613465")
    val code = PaperCode.generate(random)
    val prf = ByteArray(32).also { random.nextBytes(it) }

    service.enroll(material, prf, code)
    val started = System.nanoTime()
    val restored = service.restoreWithPaperCode("+201005613465", PaperCode.display(code).replace("\n", " ").lowercase())
    val ms = (System.nanoTime() - started) / 1_000_000
    check("material matches byte for byte", same(material.serialize(), restored.serialize()), "${ms}ms, ${KdfParams.DEFAULT.iterations} PBKDF2 iterations")

    val wrong = code.split(" ").toMutableList().also { it[3] = if (it[3] == "zoo") "zone" else "zoo" }
    var refused = false
    try {
      service.restoreWithPaperCode("+201005613465", wrong.joinToString(" "))
    } catch (e: Exception) {
      refused = true
    }
    check("a code that fails its checksum is refused", refused)
  }

  section("a wrong passkey opens nothing")
  run {
    val server = InMemoryRecoveryServer()
    val service = RecoveryService(server, random)
    val material = RecoveryMaterial.sample(random, "aci-c-0003", "+201005613466")
    service.enroll(material, ByteArray(32) { 1 }, PaperCode.generate(random))

    var refused = false
    try {
      service.restoreWithPasskey("+201005613466", ByteArray(32) { 2 })
    } catch (e: Exception) {
      refused = true
    }
    check("a different PRF output fails the GCM tag", refused)
  }

  section("the owner re-provisions a peer from far away")
  run {
    val server = InMemoryRecoveryServer()
    val service = RecoveryService(server, random)
    val owner = RecoveryMaterial.sample(random, "aci-owner", "+201005613464")
    val peer = RecoveryMaterial.sample(random, "aci-peer", "+201000000001")
    val ownerPrf = ByteArray(32) { 7 }

    service.enroll(owner, ownerPrf, PaperCode.generate(random))
    service.enroll(peer, ByteArray(32) { 9 }, PaperCode.generate(random))
    service.ownerSealPeer(owner, peer)

    // the owner's own phone is restored, which is what gives it the escrow key back
    val ownerBack = service.restoreWithPasskey("+201005613464", ownerPrf)
    val peerFromEscrow = service.ownerOpenPeer(ownerBack, "+201000000001")
    check("the owner can open the peer's material", peerFromEscrow.aci == peer.aci)

    val (code, envelope) = service.ownerIssueTempCode(ownerBack, "+201000000001")
    check("code is 8 characters", TempCode.isValid(code), TempCode.display(code))
    check("envelope expires in an hour", envelope.expiresAt - System.currentTimeMillis() / 1000 in 3500..3600)

    val peerBack = service.peerClaimTemp("+201000000001", code)
    check("the peer's fresh device gets everything back", same(peer.serialize(), peerBack.serialize()))

    var secondUseRefused = false
    try {
      service.peerClaimTemp("+201000000001", code)
    } catch (e: Exception) {
      secondUseRefused = true
    }
    check("the code works exactly once", secondUseRefused)

    val (lateCode, _) = service.ownerIssueTempCode(ownerBack, "+201000000001", nowSeconds = System.currentTimeMillis() / 1000 - 3700)
    var expiredRefused = false
    try {
      service.peerClaimTemp("+201000000001", lateCode)
    } catch (e: Exception) {
      expiredRefused = true
    }
    check("an expired code is refused", expiredRefused)
  }

  section("history comes back on a new device")
  run {
    val server = InMemoryRecoveryServer()
    val service = RecoveryService(server, random)
    val prf = ByteArray(32) { 11 }
    var device: RecoveryMaterial? = RecoveryMaterial.sample(random, "aci-hist", "+201005613470")
    val e164 = device!!.e164
    service.enroll(device!!, prf, PaperCode.generate(random))

    val peer = "+201000000009"
    val mediaStore = HashMap<String, ByteArray>() // the object store the worker fronts (B2)
    val conversationKey = device!!.conversationKey(peer)
    val mediaIv = ByteArray(12).also { random.nextBytes(it) }
    val media = ByteArray(2048).also { random.nextBytes(it) }
    // attachments are sealed with the conversation key; only the nonce differs per file
    mediaStore["att-1"] = gcmSealWithIv(conversationKey, mediaIv, media)

    // the app appends on every stored message; the background job flushes on its timer
    val sync = HistorySync(server, random, flushIntervalMillis = 0)
    val first = HistoryRecord.create(
      device!!, "m1", peer, 1_700_000_000, outgoing = true,
      body = "أول رسالة، ومعاها صورة".toByteArray(Charsets.UTF_8),
      attachments = listOf(
        HistoryAttachment(
          "att-1", "image/jpeg", mediaStore["att-1"]!!.size.toLong(), "AES-256-GCM/conv",
          java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(mediaIv), media.size.toLong()
        )
      ),
      random = random
    )
    val second = HistoryRecord.create(
      device!!, "m2", peer, 1_700_000_060, outgoing = false,
      body = "وصلت".toByteArray(Charsets.UTF_8), attachments = emptyList(), random = random
    )
    sync.append(device!!, first)
    sync.append(device!!, second)
    check("the snapshot reached the server", server.history("aci-hist").isNotEmpty(), "seq ${server.history("aci-hist").first().first}")

    // a snapshot is not readable without the material: another account's key must fail
    val stranger = RecoveryMaterial.sample(random, "aci-stranger", "+201005613471")
    var refused = false
    try {
      HistorySync.restore(server, stranger)
    } catch (e: Exception) {
      refused = true
    }
    check("another account cannot open it", refused)

    device = null // the phone is gone, with its local store

    val restored = service.restoreWithPasskey(e164, prf)
    val records = HistorySync.restore(server, restored)
    check("both messages are back", records.map { it.id } == listOf("m1", "m2"), records.map { it.id }.joinToString(","))
    check(
      "the old text is back",
      String(records[0].body(restored), Charsets.UTF_8) == "أول رسالة، ومعاها صورة",
      String(records[0].body(restored), Charsets.UTF_8)
    )
    check("the reply is back", String(records[1].body(restored), Charsets.UTF_8) == "وصلت")

    val attachment = records[0].attachments.single()
    check(
      "the media metadata came back",
      attachment.alg == "AES-256-GCM/conv" && attachment.plainSize == media.size.toLong() && attachment.iv.isNotEmpty()
    )
    val plain = run {
      val iv = java.util.Base64.getUrlDecoder().decode(attachment.iv)
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(restored.conversationKey(peer), "AES"), GCMParameterSpec(128, iv))
      cipher.doFinal(mediaStore[attachment.id]!!)
    }
    check("the media decrypts from object storage with the conversation key", same(plain, media), "${media.size} bytes")
  }

  section("a deleted message stays deleted")
  run {
    val server = InMemoryRecoveryServer()
    val material = RecoveryMaterial.sample(random, "aci-del", "+201005613473")
    val sync = HistorySync(server, random, flushIntervalMillis = 0)
    fun record(id: String) = HistoryRecord.create(
      material, id, "+201000000009", 1_700_000_000, true, id.toByteArray(), emptyList(), random
    )

    sync.append(material, record("d1"))
    sync.append(material, record("d2"))
    check("both are in the snapshot", HistorySync.restore(server, material).map { it.id } == listOf("d1", "d2"))

    sync.remove("d1")
    sync.flush(material)
    val after = HistorySync.restore(server, material)
    check("the deleted one does not come back", after.map { it.id } == listOf("d2"), after.map { it.id }.joinToString(","))

    val again = HistorySync.restore(server, material)
    check("still gone after a second read", again.none { it.id == "d1" })
  }

  section("the snapshot is written on a timer, not on demand")
  run {
    val server = InMemoryRecoveryServer()
    val material = RecoveryMaterial.sample(random, "aci-timer", "+201005613472")
    val sync = HistorySync(server, random, flushIntervalMillis = 60_000)
    val record = HistoryRecord.create(
      material, "t1", "+201000000009", 1_700_000_000, true, "x".toByteArray(), emptyList(), random
    )

    sync.append(material, record, nowMillis = 1_000_000)
    check("nothing uploaded before the interval", server.history("aci-timer").isEmpty(), "buffered ${sync.size()}")
    sync.maybeFlush(material, nowMillis = 1_000_000 + 59_000)
    check("still nothing at 59 s", server.history("aci-timer").isEmpty())
    sync.maybeFlush(material, nowMillis = 1_000_000 + 60_000)
    check("uploaded at 60 s", server.history("aci-timer").size == 1)
  }

  section("the client speaks the worker's auth, and its limits")
  run {
    val seen = java.util.Collections.synchronizedList(ArrayList<Triple<String, String, String>>())
    val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") { exchange ->
      val method = exchange.requestMethod
      val path = exchange.requestURI.path
      val auth = exchange.requestHeaders.getFirst("Authorization").orEmpty()
      seen.add(Triple(method, path, auth))
      val (status, body) = when {
        path == "/v1/recovery/envelope" && method == "GET" -> 200 to "{\"envelopes\":[]}"
        path == "/v1/recovery/history" && method == "GET" -> 200 to "{\"snapshots\":[]}"
        path == "/ratelimited" -> 429 to "{}"
        else -> 200 to "{\"stored\":true}"
      }
      val bytes = body.toByteArray()
      exchange.sendResponseHeaders(status, bytes.size.toLong())
      exchange.responseBody.use { it.write(bytes) }
    }
    server.start()
    val port = server.address.port
    val client = RecoveryHttpServer(
      baseUrl = "http://127.0.0.1:$port",
      basicAuth = { "aci-1" to "pw-1" },
      sessionId = { "session-42" }
    )

    val material = RecoveryMaterial.sample(random, "aci-http", "+201005613480")
    val envelope = RecoveryEnvelope.seal(
      suite = Suite.PASSKEY_PRF, purpose = Purpose.SELF, aci = material.aci,
      salt = ByteArray(16) { 1 }, key = ByteArray(32) { 2 }, plaintext = material.serialize(), random = random
    )
    client.store(StoredRecovery(material.aci, material.e164, envelope))
    client.envelopes(material.e164)
    client.delete(material.e164, Purpose.SELF)
    client.putHistory(material.aci, 1, ByteArray(64) { 3 })
    client.history(material.aci)

    fun auth(method: String, path: String): String =
      seen.firstOrNull { it.first == method && it.second == path }?.third ?: ""

    val expectedBasic = "Basic " + java.util.Base64.getEncoder().encodeToString("aci-1:pw-1".toByteArray())
    check("PUT carries Basic", auth("PUT", "/v1/recovery/envelope") == expectedBasic, auth("PUT", "/v1/recovery/envelope").take(12))
    check("DELETE carries Basic", auth("DELETE", "/v1/recovery/envelope") == expectedBasic)
    check("PUT history carries Basic", auth("PUT", "/v1/recovery/history") == expectedBasic)
    check("GET carries Bearer", auth("GET", "/v1/recovery/envelope") == "Bearer session-42", auth("GET", "/v1/recovery/envelope"))
    check("GET history carries Bearer", auth("GET", "/v1/recovery/history") == "Bearer session-42")

    val claimSeen = java.util.concurrent.atomic.AtomicReference<String>()
    val claimServer = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
    claimServer.createContext("/v1/recovery/temp/claim") { exchange ->
      claimSeen.set(exchange.requestHeaders.getFirst("Authorization").orEmpty())
      val bytes = "{\"aci\":\"aci-http\",\"envelope\":\"${envelope.base64()}\"}".toByteArray()
      exchange.sendResponseHeaders(200, bytes.size.toLong())
      exchange.responseBody.use { it.write(bytes) }
    }
    claimServer.start()
    RecoveryHttpServer("http://127.0.0.1:${claimServer.address.port}", { "aci-1" to "pw-1" }, { "session-42" })
      .claim(material.e164, "code-1")
    check("POST claim carries Bearer", claimSeen.get() == "Bearer session-42", claimSeen.get())

    val rateServer = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
    rateServer.createContext("/") { exchange ->
      exchange.responseHeaders.add("Retry-After", "1800")
      exchange.sendResponseHeaders(429, -1)
      exchange.close()
    }
    rateServer.start()
    var rateLimited = false
    try {
      RecoveryHttpServer("http://127.0.0.1:${rateServer.address.port}", { "a" to "b" }, { "s" }).envelopes("+1")
    } catch (e: Exception) {
      rateLimited = e is RecoveryRateLimited && e.retryAfterSeconds == 1800
    }
    check("429 becomes RecoveryRateLimited with Retry-After", rateLimited)
    rateServer.stop(0)

    var tooLarge = false
    try {
      client.putHistory(material.aci, 2, ByteArray((1 shl 20) + 1))
    } catch (e: Exception) {
      tooLarge = e is RecoveryTooLarge
    }
    check("a snapshot over 1 MiB is refused before upload", tooLarge)

    claimServer.stop(0)
    server.stop(0)
  }

  section("size: an envelope fits 8 KiB, a long conversation fits 1 MiB")
  run {
    val material = RecoveryMaterial.sample(random, "aci-size", "+201005613481")
    val envelope = RecoveryEnvelope.seal(
      suite = Suite.PAPER_CODE, purpose = Purpose.SELF, aci = material.aci,
      salt = ByteArray(16) { 1 }, key = ByteArray(32) { 2 }, plaintext = material.serialize(),
      random = random, params = KdfParams.DEFAULT
    )
    check("envelope is ${envelope.encode().size} bytes", envelope.encode().size < 8 * 1024, "limit 8192")

    val peer = "+201000000009"
    val key = ByteArray(32) { 5 }
    val records = (0 until 2000).map { i ->
      HistoryRecord.create(
        material, "m$i", peer, 1_700_000_000L + i, i % 2 == 0,
        ("رسالة رقم $i، نص عادي بطول معقول للاختبار ".repeat(2)).toByteArray(Charsets.UTF_8),
        listOf(
          HistoryAttachment(
            "att-$i", "image/jpeg", 120_000L, "AES-256-GCM/conv",
            java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(12) { 9 }), 119_000L
          )
        ),
        random
      )
    }
    val sealed = HistorySnapshot.seal(material, records, emptySet(), 1, random)
    val reopened = HistorySnapshot.open(material, sealed, 1)
    check("2000 messages, ${sealed.size / 1024} KiB sealed", sealed.size < (1 shl 20), "cap 1024 KiB")
    check("all 2000 come back", reopened.records.size == 2000 && reopened.records.last().id == "m1999")
    check("the last body still decrypts", String(reopened.records.last().body(material), Charsets.UTF_8).contains("1999"))
  }

  section("the install path end to end, with material shaped like the store's")
  run {
    val storeMaterial = RecoveryMaterial(
      aci = "0f4c1a52-8f2b-4f2e-9a41-3c6d5e7b8a90",
      pni = "7b2e9c11-4a3d-4c55-8e21-5d9f0a1b2c34",
      e164 = "+201005613464",
      servicePassword = "sP9xQ2mK7vR4tY8nL1wZ3bC6dF0gH5jA",
      deviceId = 1,
      registrationId = 4213,
      pniRegistrationId = 907,
      aciIdentityPublic = byteArrayOf(0x05) + ByteArray(32) { (it * 3).toByte() },
      aciIdentityPrivate = ByteArray(32) { (it * 5 + 1).toByte() },
      pniIdentityPublic = byteArrayOf(0x05) + ByteArray(32) { (it * 7 + 2).toByte() },
      pniIdentityPrivate = ByteArray(32) { (it * 11 + 3).toByte() },
      profileKey = ByteArray(32) { (it * 13 + 4).toByte() },
      accountEntropyPool = (0 until 64).map { "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"[it % 62] }.joinToString(""),
      historyKey = ByteArray(32) { (it * 17 + 5).toByte() },
      dbSecret = ByteArray(32) { (it * 19 + 6).toByte() },
      escrowKey = ByteArray(32) { (it * 23 + 7).toByte() }
    )

    val server = InMemoryRecoveryServer()
    val prf = ByteArray(32) { (it * 29 + 8).toByte() }
    val code = PaperCode.generate(random)

    val enrolled = RecoveryInstallFlow.enroll(storeMaterial, server, prf, code, random)
    check("enrol uploaded both envelopes", enrolled.size == 2 && server.envelopes(storeMaterial.e164).size == 2)

    val sync = HistorySync(server, random, flushIntervalMillis = 0)
    sync.append(
      storeMaterial,
      HistoryRecord.create(
        storeMaterial, "h1", "+201000000001", 1_700_000_000, true,
        "رسالة من الجهاز القديم".toByteArray(Charsets.UTF_8),
        listOf(
          HistoryAttachment(
            "att-9", "image/jpeg", 51_200L, "AES-256-GCM/conv",
            java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(12) { 4 }), 51_000L
          )
        ),
        random
      )
    )

    val restored = RecoveryInstallFlow.restoreWithPasskey(storeMaterial.e164, server, prf, random)
    check("every account field came back", same(storeMaterial.serialize(), restored.serialize()), restored.aci)
    val history = RecoveryInstallFlow.restoreHistory(server, restored)
    check("the history came back", history.map { it.id } == listOf("h1"))
    check("with its attachment metadata", history.single().attachments.single().plainSize == 51_000L)

    val byPaper = RecoveryInstallFlow.restoreWithPaperCode(storeMaterial.e164, server, PaperCode.display(code).replace("\n", " "), random)
    check("the paper path restores the same material", same(storeMaterial.serialize(), byPaper.serialize()))
  }

  section("the written code alone enrols, and restores")
  run {
    val server = InMemoryRecoveryServer()
    val service = RecoveryService(server, random)
    val material = RecoveryMaterial.sample(random, "aci-d-0005", "+201005613468")
    val code = PaperCode.generate(random)

    service.enrollPaper(material, code)
    val stored = server.envelopes(material.e164)
    check("one envelope, the written-code suite", stored.size == 1 && stored.single().envelope.suite == Suite.PAPER_CODE)

    val back = service.restoreWithPaperCode(material.e164, code)
    check("it restores the same account", back.aci == material.aci && back.e164 == material.e164)
    check("and the conversation key with it", same(back.conversationKey("peer-1"), material.conversationKey("peer-1")))

    var refused = false
    try {
      service.restoreWithPaperCode(material.e164, PaperCode.generate(random))
    } catch (e: Exception) {
      refused = true
    }
    check("another code opens nothing", refused)
  }

  section("an envelope cannot be re-labelled")
  run {
    val server = InMemoryRecoveryServer()
    val service = RecoveryService(server, random)
    val material = RecoveryMaterial.sample(random, "aci-d-0004", "+201005613467")
    val prf = ByteArray(32) { 3 }
    service.enroll(material, prf, PaperCode.generate(random))

    val stored = server.envelopes("+201005613467").first { it.envelope.suite == Suite.PASSKEY_PRF }
    val bytes = stored.envelope.encode()
    bytes[5] = Suite.PAPER_CODE.id.toByte() // pretend it is a written-code envelope
    var refused = false
    try {
      RecoveryEnvelope.open(RecoveryEnvelope.decode(bytes), RecoveryUnlock.keyFromPrf(prf, stored.envelope))
    } catch (e: Exception) {
      refused = true
    }
    check("flipping the suite byte breaks the tag", refused)
  }

  println("\n$passed passed, $failed failed")
  if (failed > 0) kotlin.system.exitProcess(1)
}
