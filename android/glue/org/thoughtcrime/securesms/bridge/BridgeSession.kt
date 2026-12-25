/*
 * The bridge account, as data: the proof shape, the Basic username the transport builds, the HTTP
 * client both identity calls share, and the one write into the store.
 *
 * This file no longer decides who the chat is. That answer comes from the server
 * (BRIDGE-IDENTITY-CONTRACT.md, and `BridgeIdentity.kt` next door): the account is the one the link
 * names, the peer is the one the link resolves, and `BuildConfig` carries neither. What is left here
 * is what the transport and the store need once that answer exists.
 *
 * `SignalStore.account()` is what `DynamicCredentialsProvider` reads back - aci, pni, e164,
 * servicePassword, deviceId - and [BridgeAccountSeeder] is the only writer of it, through
 * [AccountSeedTarget] so a test can pass an in-memory store.
 */

package org.thoughtcrime.securesms.bridge

import okhttp3.OkHttpClient
import org.signal.core.util.logging.Log
import java.util.concurrent.TimeUnit

/**
 * The account the chat runs as, in the shape the transport authenticates with. One device, so
 * `deviceId` is 1.
 */
data class SeededAccount(
  val aci: String,
  val pni: String,
  val e164: String,
  val password: String,
  val deviceId: Int = 1
)

object BridgeSession {

  private const val WHOAMI_PATH = "/v1/accounts/whoami"

  /**
   * The transport's own check: `whoami` answers 200 only when the account has a device row, which is
   * what registering the keys creates. An account a creation made answers 401 until then (§3.1), so
   * this is the honest "is the chat ready to run" question, asked once and never retried.
   */
  suspend fun whoamiOk(baseUrl: String, account: SeededAccount): Boolean {
    return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
      val request = okhttp3.Request.Builder()
        .url(baseUrl.trimEnd('/') + WHOAMI_PATH)
        .header("Authorization", okhttp3.Credentials.basic(username(account), account.password))
        .get()
        .build()

      try {
        defaultClient().newCall(request).execute().use { response -> response.code == 200 }
      } catch (t: Throwable) {
        false
      }
    }
  }

  /**
   * The Basic-auth username the Worker expects: `{aci}`, or `{aci}.{deviceId}` off device 1.
   * Same shape `CredentialsProvider.getUsername()` builds.
   */
  fun username(account: SeededAccount): String {
    return if (account.deviceId == 1) account.aci else "${account.aci}.${account.deviceId}"
  }

  fun defaultClient(): OkHttpClient {
    return OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(20, TimeUnit.SECONDS)
      .build()
  }
}

/**
 * Where a seeded account is written. The production implementation is `SignalStore.account()`, which
 * is a patch because `AccountValues` is not in the tree yet; a test can pass an in-memory one.
 */
interface AccountSeedTarget {
  fun isRegistered(): Boolean
  /** The stored aci, or null when the store has no account. Read only: the seed compares, it never guesses. */
  fun aci(): String?
  fun pni(): String?
  fun e164(): String?
  fun setAci(aci: String)
  fun setPni(pni: String)
  fun setE164(e164: String)
  fun setServicePassword(password: String)
  fun setDeviceId(deviceId: Int)
  fun setRegistered(registered: Boolean)
}

/**
 * What a seed did, or refused to do (BRIDGE-IDENTITY-CONTRACT.md §6.4).
 *
 * [IdentityMismatch] is the one that matters: the store holds an account that is not the one the
 * server links this person to. Nothing is written, nothing is cleared, and `setRegistered(false)` is
 * never called - that flag clears the credentials in the store, which is the wipe this result exists
 * to prevent. Getting out of a mismatch is a person's decision (sign out of the native chat).
 */
sealed interface SeedResult {
  /** The store was empty and the account was written. */
  data object Seeded : SeedResult

  /** The store already holds exactly this account. Nothing was written. */
  data object AlreadyMatches : SeedResult

  /** The store holds a different account. Nothing was written, nothing was cleared. */
  data object IdentityMismatch : SeedResult

  /** The store is empty and there is no password to run as, so there is nothing honest to write. */
  data object NoProof : SeedResult
}

/**
 * Writes the account the server linked into the store, once, and only when the store agrees with it.
 *
 * [account] comes from the identity endpoint, never from this build; [password] is the credential the
 * phone generated at registration, and it is the only secret this writes. An account already
 * registered is compared field by field: the same one is left alone, a different one is a mismatch
 * and the store is not touched.
 */
object BridgeAccountSeeder {

  private val TAG = Log.tag(BridgeAccountSeeder::class)

  fun seed(account: IdentityAccount, password: String?, target: AccountSeedTarget): SeedResult {
    if (target.isRegistered()) {
      /* OURS: an account created without a number has no e164 to compare, and the two sides spell
         "no number" differently - the identity endpoint answers "", the store holds nothing at all
         (the seeder refuses to write a blank one). `null == ""` is false, so a phone whose account
         was seeded correctly answered IdentityMismatch on every launch: nothing written, nothing
         cleared, and the account stuck against itself. Both sides are normalised first. */
      val sameE164 = (target.e164() ?: "").trim() == account.e164.trim()
      val same = target.aci() == account.aci &&
        target.pni() == account.pni &&
        sameE164

      if (same) {
        Log.i(TAG, "The store already holds the linked account")
        return SeedResult.AlreadyMatches
      }

      /* the fact, never the values: a mismatch in logcat is a fact, an aci in logcat is a leak */
      Log.w(TAG, "The store holds an account that is not the linked one; nothing was written")
      return SeedResult.IdentityMismatch
    }

    if (password.isNullOrBlank()) {
      Log.w(TAG, "The store is empty and there is no password to run as; nothing was written")
      return SeedResult.NoProof
    }

    target.setAci(account.aci)
    target.setPni(account.pni)
    target.setE164(account.e164)
    target.setServicePassword(password)
    target.setDeviceId(account.deviceId)
    target.setRegistered(true)

    Log.i(TAG, "Seeded the linked account into the store")
    return SeedResult.Seeded
  }
}
