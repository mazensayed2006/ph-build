/*
 * The three keys that belong to this device and to nothing else: `historyKey`, `escrowKey` and
 * `dbSecret`.
 *
 * They are not account fields the ported store knows about, so they live here: a private
 * SharedPreferences file, every value sealed with an AES-256-GCM key that lives in the Android
 * Keystore and never leaves it. On a phone with a TEE or StrongBox the key material is hardware-bound,
 * and even without one it is not readable by another app or by a backup of the prefs file.
 *
 * Android-only: compiled by the app module, not by the JVM self-test.
 */
package org.thoughtcrime.securesms.recovery

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class RecoveryLocalKeys(context: Context) {

  private val prefs = context.applicationContext.getSharedPreferences("ph-recovery-keys", Context.MODE_PRIVATE)

  fun historyKey(): ByteArray = get(KEY_HISTORY) ?: newKey(KEY_HISTORY)

  fun escrowKey(): ByteArray = get(KEY_ESCROW) ?: newKey(KEY_ESCROW)

  fun databaseSecret(): ByteArray = get(KEY_DB) ?: newKey(KEY_DB)

  fun setHistoryKey(value: ByteArray) = put(KEY_HISTORY, value)

  fun setEscrowKey(value: ByteArray) = put(KEY_ESCROW, value)

  fun setDatabaseSecret(value: ByteArray) = put(KEY_DB, value)

  private fun newKey(name: String): ByteArray {
    val value = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
    put(name, value)
    return value
  }

  private fun put(name: String, value: ByteArray) {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, wrappingKey())
    val sealed = cipher.iv + cipher.doFinal(value)
    prefs.edit().putString(name, Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
  }

  private fun get(name: String): ByteArray? {
    val stored = prefs.getString(name, null) ?: return null
    val sealed = Base64.decode(stored, Base64.NO_WRAP)
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, wrappingKey(), GCMParameterSpec(128, sealed.copyOfRange(0, 12)))
    return cipher.doFinal(sealed.copyOfRange(12, sealed.size))
  }

  private fun wrappingKey(): SecretKey {
    val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    (keyStore.getEntry(WRAPPING_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
    generator.init(
      KeyGenParameterSpec.Builder(WRAPPING_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()
    )
    return generator.generateKey()
  }

  companion object {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val WRAPPING_ALIAS = "ph-recovery-wrapping"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KEY_HISTORY = "history"
    private const val KEY_ESCROW = "escrow"
    private const val KEY_DB = "db"
  }
}
