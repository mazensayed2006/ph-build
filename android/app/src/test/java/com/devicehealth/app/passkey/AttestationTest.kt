/* OURS: the attestation wrapper, checked on a plain JVM.

   The contract verifies one format, `none`, and an authenticator that answers with another one makes
   the ceremony succeed on the phone and fail on the server. The wrapper is the fix, so the tests are
   the two directions: a foreign format comes out as `none` with the authData untouched, and an object
   that is already `none` is left exactly as it arrived. */
package com.devicehealth.app.passkey

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class AttestationTest {

  private val authData = ByteArray(37) { (it * 7).toByte() }

  @Test
  fun readsTheFormatAnAuthenticatorChose() {
    val packed = Attestation.encode("packed", mapOf("alg" to byteArrayOf(1, 2, 3)), authData)
    assertEquals("packed", Attestation.format(packed))
    assertArrayEquals(authData, Attestation.authData(packed))
  }

  @Test
  fun replacesAForeignFormatWithNoneAndKeepsTheAuthData() {
    val packed = Attestation.encode("packed", mapOf("sig" to ByteArray(70) { 9 }), authData)
    val stripped = Attestation.withoutAttestation(packed)
    assertEquals("none", Attestation.format(stripped))
    assertArrayEquals(authData, Attestation.authData(stripped))
  }

  @Test
  fun leavesAnObjectThatIsAlreadyNoneAlone() {
    val none = Attestation.encode("none", emptyMap(), authData)
    assertSame(none, Attestation.withoutAttestation(none))
  }

  @Test
  fun carriesAnAuthDataLongerThanOneByteOfLength() {
    val long = ByteArray(400) { (it % 251).toByte() }
    val packed = Attestation.encode("packed", emptyMap(), long)
    assertEquals("packed", Attestation.format(packed))
    assertArrayEquals(long, Attestation.authData(packed))
    assertArrayEquals(long, Attestation.authData(Attestation.withoutAttestation(packed)))
  }

  @Test
  fun handsBackSomethingItCannotRead() {
    val garbage = byteArrayOf(1, 2, 3, 4)
    assertSame(garbage, Attestation.withoutAttestation(garbage))
    assertNull(Attestation.format(garbage))
  }
}
