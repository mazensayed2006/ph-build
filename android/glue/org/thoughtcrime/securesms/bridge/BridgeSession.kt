/*
 * The app half of the bridge session: the account the chat runs as.
 *
 * `android/BRIDGE-DESIGN.md` §3.3 (account creation, whoami) and §9 B6. Registration proper is
 * deferred, so this build runs on one account seeded into `bridge_accounts` on the Worker. The values
 * that seed is made of come from `BuildConfig` (see `PATCHES.md`, patch 5) and are written into the
 * app's own store before the chat opens, which is what `DynamicCredentialsProvider` reads back:
 * `SignalStore.account()` → aci, pni, e164, servicePassword, deviceId.
 *
 * Nothing here depends on the ported store: the store's account API (`AccountValues`) is not in the
 * tree yet, so [BridgeAccountSeeder] writes through [AccountSeedTarget] and the binding to
 * `SignalStore.account()` is a patch applied once that class lands.
 */

package org.thoughtcrime.securesms.bridge

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.signal.core.util.logging.Log
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The single bridge account this build runs as. One device, so `deviceId` is always 1.
 */
data class SeededAccount(
  val aci: String,
  val pni: String,
  val e164: String,
  val password: String,
  val deviceId: Int = 1
)

object BridgeSession {

  private val TAG = Log.tag(BridgeSession::class)

  private const val WHOAMI_PATH = "/v1/accounts/whoami"

  sealed interface Check {
    /**
     * The Worker knows this account and the password still works. [peer] is the other account's
     * e164, the one the conversation is with; it is null when the Worker has only this account,
     * and a build that gets null must not open a conversation at all.
     */
    data class Valid(val aci: String, val pni: String, val e164: String, val peer: String?) : Check

    /** 401: the seeded password does not match the Worker's row. Re-seed the account. */
    data object Unauthorized : Check

    /** The Worker could not be reached, or answered something we do not understand. */
    data class Failed(val error: IOException) : Check
  }

  /**
   * Asks the Worker who we are, with the credentials the app is about to run as. Called once before
   * the chat opens: it is the cheapest way to tell "the account is seeded correctly" from "the chat
   * is about to fail every send with 401".
   */
  suspend fun verify(
    baseUrl: String,
    account: SeededAccount,
    client: OkHttpClient = defaultClient()
  ): Check = withContext(Dispatchers.IO) {
    val request = Request.Builder()
      .url(baseUrl.trimEnd('/') + WHOAMI_PATH)
      .header("Authorization", Credentials.basic(username(account), account.password))
      .get()
      .build()

    try {
      client.newCall(request).execute().use { response ->
        val body = response.body?.string().orEmpty()

        when (response.code) {
          200 -> {
            val json = JSONObject(body)
            Check.Valid(
              aci = json.optString("uuid"),
              pni = json.optString("pni"),
              e164 = json.optString("number"),
              /* additive field: a Worker that predates it answers without it */
              peer = json.optString("peer", "").takeIf { it.isNotBlank() && it != "null" }
            )
          }

          401 -> {
            Log.w(TAG, "The Worker rejected the seeded credentials")
            Check.Unauthorized
          }

          else -> {
            Log.w(TAG, "whoami failed with status ${response.code}")
            Check.Failed(IOException("whoami failed with status ${response.code}"))
          }
        }
      }
    } catch (e: IOException) {
      Log.w(TAG, "whoami failed in transport", e)
      Check.Failed(e)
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
  fun setAci(aci: String)
  fun setPni(pni: String)
  fun setE164(e164: String)
  fun setServicePassword(password: String)
  fun setDeviceId(deviceId: Int)
  fun setRegistered(registered: Boolean)
}

/**
 * Writes the seeded account into the store exactly once, in the order the store expects: identity,
 * then the password the transport authenticates with, then the flag the app reads to decide whether
 * it has an account at all.
 *
 * Idempotent: an account already registered is left alone, so a reinstall that has a real
 * registration (B6) is never overwritten by the seed.
 */
object BridgeAccountSeeder {

  private val TAG = Log.tag(BridgeAccountSeeder::class)

  /** @return true if the seed was written, false if the store already had an account. */
  fun seed(account: SeededAccount, target: AccountSeedTarget): Boolean {
    if (target.isRegistered()) {
      Log.i(TAG, "The store already has an account; not seeding")
      return false
    }

    target.setAci(account.aci)
    target.setPni(account.pni)
    target.setE164(account.e164)
    target.setServicePassword(account.password)
    target.setDeviceId(account.deviceId)
    target.setRegistered(true)

    Log.i(TAG, "Seeded the bridge account ${account.aci} for ${account.e164}")
    return true
  }
}
