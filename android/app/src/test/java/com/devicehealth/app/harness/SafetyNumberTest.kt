package com.devicehealth.app.harness

import com.devicehealth.app.PeerPublic
import com.devicehealth.app.SafetyNumber
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.Base64

/**
 * OURS. The safety number, which used to prove nothing.
 *
 * It hashed the other account's id and username, so it was not a key and the two phones did not even
 * show the same digits. These hold what makes it worth showing: both phones get the same sixty digits
 * from the two identity keys, either key changing changes them, and a missing key gives nothing
 * rather than a number that looks like a guarantee.
 */
class SafetyNumberTest {

  private fun pair(): String {
    val gen = KeyPairGenerator.getInstance("EC")
    gen.initialize(ECGenParameterSpec("secp256r1"))
    val pub = gen.generateKeyPair().public as ECPublicKey
    return Base64.getEncoder().encodeToString(PeerPublic.raw(pub))
  }

  private val mine = pair()
  private val theirs = pair()

  /** The two phones hash the same two keys, in the same order, so the digits are identical. */
  @Test
  fun bothPhonesShowTheSameNumber() {
    val here = SafetyNumber.of(mine, theirs)
    val there = SafetyNumber.of(theirs, mine)
    assertTrue(here.isNotEmpty())
    assertEquals(here, there)
  }

  /** Sixty digits, twelve groups of five: what the screen shows and a person can read out. */
  @Test
  fun sixtyDigitsInTwelveGroups() {
    val number = SafetyNumber.of(mine, theirs)
    val groups = number.split(" ")
    assertEquals(12, groups.size)
    assertTrue(groups.all { it.length == 5 && it.all { c -> c in '0'..'9' } })
  }

  /** A changed key is a changed number: that is the whole point of showing it. */
  @Test
  fun aChangedKeyChangesTheNumber() {
    val before = SafetyNumber.of(mine, theirs)
    val after = SafetyNumber.of(mine, pair())
    assertNotEquals(before, after)
  }

  /** No key yet is no number, not a number that looks like a guarantee. */
  @Test
  fun aMissingKeyGivesNothing() {
    assertEquals("", SafetyNumber.of("", theirs))
    assertEquals("", SafetyNumber.of(mine, null))
    assertEquals("", SafetyNumber.of(mine, "not a key at all"))
  }

  /** The number is stable: the same two keys always give the same digits. */
  @Test
  fun theSameKeysAlwaysGiveTheSameDigits() {
    assertEquals(SafetyNumber.of(mine, theirs), SafetyNumber.of(mine, theirs))
  }
}
