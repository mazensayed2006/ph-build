package com.devicehealth.app.harness

import android.util.Base64
import com.devicehealth.app.MediaCipher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.security.SecureRandom

/**
 * THE CONVERSATION KEY AND THE RING, WITHOUT A PHONE.
 *
 * The requirement is one sentence: a file sealed before a reconnect still opens after it. Two things
 * have to hold for that, and both are checked here rather than on a device, because a device gives
 * one sample a run and this gives every case in a second.
 *
 * 1. The conversation key is derived once and kept. Deriving it again after the identity changes is
 *    what made every file openable only in the minutes between arrival and the next rotation.
 * 2. Every key the install has derived is kept, newest first, and opening tries them in turn. This
 *    is the second line of defence for files sealed before the stored key existed.
 */
@RunWith(RobolectricTestRunner::class)
class ConversationKeyTest {

  /** closes the store and sweeps the data dir: see HarnessTearDown for why */
  @get:Rule
  val tearDown = HarnessTearDown()

  @get:Rule
  val temp = TemporaryFolder()

  private fun randomKey(): ByteArray {
    val key = ByteArray(32)
    SecureRandom().nextBytes(key)
    return key
  }

  @Test
  fun `the stored conversation key is the one that comes back`() {
    val dir = temp.newFolder("files")
    assertNull("a fresh install has no stored key", MediaCipher.storedKeyIn(dir))

    val first = randomKey()
    MediaCipher.storeKeyIn(dir, first)
    assertArrayEquals(first, MediaCipher.storedKeyIn(dir))

    /* stored again - a re-pair, a reconnect, a second derivation - and the answer must not move */
    MediaCipher.storeKeyIn(dir, first)
    assertArrayEquals(first, MediaCipher.storedKeyIn(dir))
  }

  @Test
  fun `the ring keeps every key it was given, newest first, without duplicates`() {
    val dir = temp.newFolder("ring")
    assertTrue(MediaCipher.ringIn(dir).isEmpty())

    val a = randomKey()
    val b = randomKey()
    MediaCipher.rememberIn(dir, a)
    MediaCipher.rememberIn(dir, b)
    assertEquals("two derived keys, two entries", 2, MediaCipher.ringIn(dir).size)

    val ring = MediaCipher.ringIn(dir)
    assertArrayEquals("newest first", b, ring[0].key)
    assertArrayEquals("then the older one", a, ring[1].key)

    MediaCipher.rememberIn(dir, b)
    assertEquals("the same key twice is still one entry", 2, MediaCipher.ringIn(dir).size)

    /* and it survives a fresh read of the file, which is what the device does on every derivation */
    assertEquals(2, MediaCipher.ringIn(File(dir.absolutePath)).size)
  }

  @Test
  fun `a file sealed with an older key still opens after the key rotates`() {
    val dir = temp.newFolder("open")
    val oldKey = randomKey()
    val newKey = randomKey()

    /* a picture sealed before the rotation */
    val sealedWithOld = MediaCipher(oldKey).seal("the picture's bytes".toByteArray())
    assertNotNull(sealedWithOld)

    /* the phone after the rotation: the new key is current, the old one is in the ring */
    MediaCipher.rememberIn(dir, oldKey)
    MediaCipher.rememberIn(dir, newKey)

    val current = MediaCipher(newKey)
    MediaCipher.ringIn(dir).filter { !it.key.contentEquals(newKey) }.forEach { current.addOlderKey(it.key) }

    val opened = current.open(sealedWithOld!!)
    assertNotNull("a file sealed before the rotation must still open", opened)
    assertEquals("the picture's bytes", String(opened!!))
  }

  @Test
  fun `a file sealed with a key nobody kept does not open`() {
    val stranger = MediaCipher(randomKey()).seal("not ours".toByteArray())
    assertNotNull(stranger)
    assertNull("a key we never had opens nothing", MediaCipher(randomKey()).open(stranger!!))
  }

  @Test
  fun `the key file holds the key in the open, and nothing else`() {
    val dir = temp.newFolder("shape")
    val key = randomKey()
    MediaCipher.storeKeyIn(dir, key)
    MediaCipher.rememberIn(dir, key)

    val lines = File(dir, "ph_conv_key.txt").readLines().filter { it.isNotBlank() }
    assertEquals("one line, and nothing after it", 1, lines.size)

    /* THE THIRD FIELD IS THE POINT. The record carries the fingerprint of the peer key it was derived
       from, so a phone whose peer re-minted can tell its stored key is stale and derive again instead
       of sealing with a key the other side no longer has - which is what left one phone with 33
       messages it could not open. This test pinned two fields from before that existed. */
    val parts = lines[0].trim().split(" ")
    assertEquals("the time, the key, and the peer key it came from", 3, parts.size)
    assertArrayEquals("and the key is in the open, second", key, Base64.decode(parts[1], Base64.NO_WRAP))

    val ring = File(dir, "ph_conv_keys.txt").readText().trim()
    assertTrue("the ring has the same key", ring.contains(Base64.encodeToString(key, Base64.NO_WRAP)))
  }
}
