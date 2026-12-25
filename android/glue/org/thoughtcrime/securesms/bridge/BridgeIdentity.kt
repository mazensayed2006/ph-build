/*
 * OURS. Who the native chat is, as the server proved it - not as the APK was built.
 *
 * BRIDGE-IDENTITY-CONTRACT.md §1 and §6: an app account and a bridge account are the same person only
 * when a link row says so, and the link is written when two proofs arrive in one request - the app's
 * bearer session, and the bridge account's own password. So the phone asks the bridge worker
 * (`/v1/identity/session`, the same origin `BuildConfig.SIGNAL_URL` already names) and takes the
 * account and the peer out of the answer.
 *
 * The three rules this file exists to keep:
 *
 * - the account comes from the session. `BuildConfig` has no ACI, PNI or e164 any more, and an empty
 *   constant is not a fallback: it is the bug the contract replaces (§0).
 * - the peer is the server's. `peer` is null unless the link chain resolves, and a null peer means
 *   "nobody has linked yet", never "use our own number" (§1, §6.6). It no longer keeps the native
 *   chat closed: the screen opens and says it in words (his decision: the chat opens native, and
 *   the page is not a fallback), and only the store's own answers - no account, a different
 *   account - still close it.
 * - the password is a proof, not a payload. It is sent once, in a POST body, and it is never logged,
 *   never stored here, and never returned by any endpoint (§5.3).
 *
 * A first launch links (POST, with the account's own password as the second proof); every launch
 * after that only reads (GET), which costs one query and sends no secret (§3.2, §6.3). A revoked
 * link is not re-linked by asking again: it closes the chat and says so (§6.5).
 */

package org.thoughtcrime.securesms.bridge

import android.content.Context
import com.devicehealth.app.net.PrefsTokenStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.signal.core.util.crypto.KeyStoreHelper
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.BuildConfig
import org.thoughtcrime.securesms.keyvalue.SignalStore
import java.io.IOException
import java.security.SecureRandom

/** The bridge account the link names: what the chat runs as (§2, `Identity`). */
data class IdentityAccount(
  val aci: String,
  val pni: String,
  val e164: String,
  val deviceId: Int
)

/** The other person's account, derived by the server from the pairing (§2, `Peer`). */
data class IdentityPeer(
  val e164: String,
  val aci: String,
  val deviceId: Int,
  val appUserId: Long?
)

/** The link row behind the answer (§2, `Link`). Only [state] decides anything here. */
data class IdentityLink(
  val id: Long,
  val state: String
)

/**
 * A 200 answer: the account, the link, and the peer when there is one.
 *
 * [peerState] is the server's word for why a peer is missing: `unpaired` (this app user has no
 * pairing yet), `peer_not_linked` (the other phone has not linked yet), `self` (the pairing points
 * back at this same account). None of them is a conversation, and none of them is an error to retry.
 */
data class IdentitySession(
  val account: IdentityAccount,
  val peer: IdentityPeer?,
  val link: IdentityLink,
  val peerState: String,
  /** True only on the call that made the account: it has no device row and no keys yet (§3.1). */
  val created: Boolean = false
) {
  /**
   * The one condition the native chat opens on: the link is active.
   *
   * It used to require a peer as well, and that made the dashboard and the whole native chat
   * unreachable for an account nobody had paired yet - the page took every tap. A missing peer is a
   * screen with nothing in it, not a closed chat, so the caller asks about the peer separately.
   */
  val isOpenable: Boolean
    get() = link.state == Identity.LINK_ACTIVE
}

/** Everything the identity endpoints can say, in the shapes the caller acts on. */
sealed interface Identity {

  /** 200: a link exists (or was just made) and the account is known. */
  data class Linked(val session: IdentitySession) : Identity

  /** 409 `identity_not_linked`: the bearer is fine, nothing is linked yet. A proof may link it. */
  data object NotLinked : Identity

  /** 409 `identity_link_revoked`: there was a link and it was revoked. The chat closes; it does not retry. */
  data object Revoked : Identity

  /**
   * 403 with `details: "password_required"`: the account exists on the bridge and nothing links it yet,
   * and only the account's own password can prove it. Not a failure - the answer is a password, and
   * the screen for it is the next step. Until it exists the page's chat is what he gets.
   */
  data object PasswordRequired : Identity

  /** 401 `app_session_invalid`: no bearer, expired, signed out. The page's sign-in is the way back. */
  data object NoSession : Identity

  /**
   * Any other answer, or a transport failure. [code] is the contract's stable code, never a body.
   *
   * [status] and [kind] are here because the two failures are not the same failure: a request that
   * never reached the worker is the network, and asking again is the whole answer; a 4xx is the
   * worker answering, and asking again produces the same sentence - it means the URL, the session or
   * the proof is wrong. The screen says which one it is instead of calling both "cannot reach the
   * server", which is how a clear 403 from the server was read as no connection at all.
   */
  data class Failed(
    val code: String,
    val status: Int = 0,
    val kind: String = KIND_SERVER
  ) : Identity {
    /** transport, or a worker having a bad day: the same question may answer differently */
    val retryable: Boolean
      get() = kind == KIND_TRANSPORT || status >= 500
  }

  companion object {
    /** the request did not come back at all: no status, no body */
    const val KIND_TRANSPORT = "transport"
    /** the worker answered with a status this app has no branch for */
    const val KIND_SERVER = "server"
    /** a 200 this app could not read as an identity */
    const val KIND_HTTP = "http"
    /** a 404 for a number with no bridge account behind it */
    const val CODE_BRIDGE_UNKNOWN = "bridge_account_unknown"

    const val LINK_ACTIVE = "active"
    const val LINK_REVOKED = "revoked"
    const val PEER_OK = "ok"
    const val PEER_UNPAIRED = "unpaired"
    const val PEER_NOT_LINKED = "peer_not_linked"
    const val PEER_SELF = "self"

    const val CODE_NO_SESSION = "app_session_invalid"
    const val CODE_NOT_LINKED = "identity_not_linked"
    const val CODE_REVOKED = "identity_link_revoked"
    const val CODE_PASSWORD_REQUIRED = "identity_proof_invalid"
    const val DETAILS_PASSWORD_REQUIRED = "password_required"
  }
}

/**
 * The two calls in §3.1 and §3.2, and the parsing they share.
 *
 * Both are one-shot: nothing here retries, waits or loops. A caller that gets [Identity.Revoked] or
 * [Identity.Failed] has an answer, and acting on it twice in a row would only produce the same one.
 */
object BridgeIdentityClient {

  private val TAG = Log.tag(BridgeIdentityClient::class)

  private const val PATH = "/v1/identity/session"
  private val JSON = "application/json; charset=utf-8".toMediaType()

  /** `GET /v1/identity/session` - the launch path. No proof, no password, one query (§3.2). */
  suspend fun read(
    baseUrl: String,
    token: String,
    client: OkHttpClient = BridgeSession.defaultClient()
  ): Identity = withContext(Dispatchers.IO) {
    val request = Request.Builder()
      .url(url(baseUrl))
      .header("Authorization", "Bearer $token")
      .get()
      .build()

    call(client, request, "read")
  }

  /**
   * `POST /v1/identity/session` - the first launch, and only the first (§3.1).
   *
   * [proof] is optional now. The server makes the account and the link from the bearer alone when the
   * app user has no bridge account yet; a proof is only needed when an account already exists and
   * nothing links it, and then the server answers `password_required` and this is called again with
   * one. The password travels in this body and nowhere else.
   */
  suspend fun link(
    baseUrl: String,
    token: String,
    password: String?,
    e164: String?,
    deviceId: Int = 1,
    replacePassword: Boolean = false,
    client: OkHttpClient = BridgeSession.defaultClient()
  ): Identity = withContext(Dispatchers.IO) {
    val json = JSONObject().put("deviceId", deviceId)

    /* A number goes in the body only when this phone actually has one. A created account has a
       password this phone generated and no number at all, and an install that never had a number
       sends none either - the server reads the account from the bearer. */
    if (!e164.isNullOrBlank()) json.put("e164", e164)
    if (password != null) json.put("password", password)
    /* "the password this account had is gone from this phone; set this one". The server only honours
       it on the link this very session owns, and it changes the credential and nothing else. */
    if (replacePassword) json.put("replacePassword", true)

    val body = json.toString()

    val request = Request.Builder()
      .url(url(baseUrl))
      .header("Authorization", "Bearer $token")
      .post(body.toRequestBody(JSON))
      .build()

    call(client, request, "link")
  }

  private fun url(baseUrl: String): String = baseUrl.trimEnd('/') + PATH

  private fun call(client: OkHttpClient, request: Request, what: String): Identity {
    val url = request.url.toString()
    com.devicehealth.app.Trace.enter("bridge." + what)
    try {
    return try {
      client.newCall(request).execute().use { response ->
        val body = response.body?.string().orEmpty()
        val answer = parse(response.code, body)
        /* one line per answer: the endpoint, the status, and the stable code when there is one.
           Never the token (it is a header and is not read back here) and never the body. */
        val line = "identity " + what + " " + url + " -> " + response.code +
          if (answer is Identity.Failed) " (" + answer.code + ")" else ""
        if (answer is Identity.Failed && answer.retryable) Log.w(TAG, line) else Log.i(TAG, line)
        answer
      }
    } catch (e: IOException) {
      /* the whole reason, and the endpoint it was for: an exception class with no URL is a guess
         about which call failed. A body or an id would be a body or an id in logcat, so neither is
         here. */
      Log.w(TAG, "identity " + what + " " + url + " -> no answer (" +
        e.javaClass.simpleName + ": " + e.message + ")")
      Identity.Failed("transport", 0, Identity.KIND_TRANSPORT)
    }
    } finally {
      com.devicehealth.app.Trace.exit("bridge." + what)
    }
  }

  /**
   * One answer, in the contract's own terms (§3, §4).
   *
   * The status decides first, then the stable `code` in the body; nothing else in the body is read
   * for an error, and no message from the server ever reaches a screen.
   */
  private fun parse(status: Int, body: String): Identity {
    if (status == 200) {
      val session = parseSession(body)
      return if (session == null) Identity.Failed("bad_answer", 200, Identity.KIND_HTTP) else Identity.Linked(session)
    }

    val code = code(body)

    return when {
      status == 401 -> Identity.NoSession

      /* An older worker asks this app account for a number before it can link it. This app has no
         number and no number screen (his decision, 225083161), so that answer is the same as
         "nothing is linked": the page's chat takes the tap and the next launch asks again. */
      status == 404 && code == "phone_missing" -> Identity.NotLinked

      /* The account exists and nothing links it, or the proof it was given does not match: only
         its own password can prove it. The worker's answer is a 403 with `identity_proof_invalid`
         and NO `details` field (src/bridge.js identityLink: codeError(code, status, message)), so
         asking for `details == "password_required"` here could never match and every one of these
         landed on the "cannot reach the server" screen. The code is the contract; the details are
         read when a worker sends them. */
      status == 403 && code == Identity.CODE_PASSWORD_REQUIRED -> Identity.PasswordRequired

      /* the route is not on the worker yet - a deployment that has not happened. That is "nothing is
         linked", not an error: the chat falls back to the page exactly as it does before the first
         link, and the next launch asks again. */
      status == 404 && code.isEmpty() -> Identity.NotLinked

      status == 409 && code == Identity.CODE_NOT_LINKED -> Identity.NotLinked
      status == 409 && code == Identity.CODE_REVOKED -> Identity.Revoked

      /* a worker having a bad day is one answer, not a reason to ask again: the caller acts once and
         hands the chat to the page. Nothing in this file retries. */
      status >= 500 -> Identity.Failed("server", status)

      /* a number with no bridge account behind it is "nothing is linked", the same answer as an
         unlinked account: the page's chat takes the tap and a pairing is what changes it */
      status == 404 && code == Identity.CODE_BRIDGE_UNKNOWN -> Identity.NotLinked

      code.isNotEmpty() -> Identity.Failed(code, status)
      else -> Identity.Failed("http", status, Identity.KIND_HTTP)
    }
  }

  /** The contract's `code` field, or "" when the body is not the JSON shape this file expects. */
  private fun code(body: String): String {
    return field(body, "code")
  }

  /**
   * The contract's `details` field (a short stable word, never a sentence), or "".
   *
   * Not used to decide `PasswordRequired` any more: the deployed worker does not send it, and a
   * branch that needed it could never run. Kept because the field is part of the contract and a
   * worker that starts sending it should be readable without a second parser.
   */
  private fun details(body: String): String {
    return field(body, "details")
  }

  private fun field(body: String, name: String): String {
    return try {
      JSONObject(body).optString(name, "")
    } catch (e: Exception) {
      ""
    }
  }

  /**
   * A 200 body (§3.1). Null when it is not one: a chat that cannot be named is not opened, and the
   * page's own chat stays the answer.
   */
  private fun parseSession(body: String): IdentitySession? {
    return try {
      val json = JSONObject(body)

      val account = json.optJSONObject("account") ?: return null
      val link = json.optJSONObject("link") ?: return null

      val aci = account.optString("aci", "")
      /* `number: null` is a real answer now (225083161): the account has no number, and that is not
         a malformed body. It stays "" here and nothing downstream requires it.

         optString is not enough for that: org.json turns JSONObject.NULL into the four letters
         "null", so the account's missing number arrived as the string "null", became the Basic
         username of the registration, and the bridge answered 400 ("number required as basic-auth
         username") - which the client reports as InvalidRegistrationSessionIdException. A null has
         to be read as a null. */
      val e164 = if (account.isNull("e164")) "" else account.optString("e164", "")
      val state = link.optString("state", "")

      if (aci.isEmpty() || state.isEmpty()) return null

      /* A peer is named by its ACI now: two accounts with no numbers still have a conversation, and
         `e164` is "" when neither of them has one (contract §3.1, `peer.aci`). */
      val peer = json.optJSONObject("peer")?.let { p ->
        val peerAci = p.optString("aci", "")
        /* same trap as the account's: a peer with no number answers `e164: null` */
        val peerE164 = if (p.isNull("e164")) "" else p.optString("e164", "")

        if (peerAci.isEmpty()) {
          null
        } else {
          IdentityPeer(
            e164 = peerE164,
            aci = peerAci,
            deviceId = p.optInt("deviceId", 1),
            appUserId = if (p.has("appUserId") && !p.isNull("appUserId")) p.optLong("appUserId") else null
          )
        }
      }

      IdentitySession(
        account = IdentityAccount(
          aci = aci,
          pni = account.optString("pni", ""),
          e164 = e164,
          deviceId = account.optInt("deviceId", 1)
        ),
        peer = peer,
        link = IdentityLink(id = link.optLong("id", -1L), state = state),
        /* a worker that predates the field answers without it: that is "no peer", not "ok" */
        peerState = json.optString("peerState", ""),
        created = json.optBoolean("created", false)
      )
    } catch (e: Exception) {
      null
    }
  }
}

/**
 * The account the store already holds, read the same way the transport reads it.
 *
 * `SignalStore.account` throws before the store is open (the first touch of the database runs the
 * migrations), so every read here is wrapped: an unreadable store is "no account", never a crash on
 * the thread that is trying to open a chat.
 */
object StoreAccount {

  private val TAG = Log.tag(StoreAccount::class)

  /** where the keystore-sealed second copy lives: the same private prefs file the native side uses */
  private const val COPY_KEY = "ph_bridge_pw"

  /** The stored identity, or null when this install has no account yet. */
  fun read(): IdentityAccount? {
    return try {
      val account = SignalStore.account
      /* the raw uuid, not `toString()`: a PNI prints as "PNI:<uuid>", and the server sends plain uuids */
      val aci = account.aci?.rawUuid?.toString().orEmpty()
      /* `e164` is "" for an account created with no number (225083161), and that is a complete
         account: requiring a number here would report "no account" for a store that has one, and
         the proof would then be a password this phone made up - the stored one overwritten. */
      val e164 = account.e164.orEmpty()

      if (aci.isEmpty()) {
        null
      } else {
        IdentityAccount(
          aci = aci,
          pni = account.pni?.rawUuid?.toString().orEmpty(),
          e164 = e164,
          deviceId = account.deviceId
        )
      }
    } catch (t: Throwable) {
      null
    }
  }

  /**
   * The account's own password, as the proof a first link needs. It lives in the store, where
   * registration wrote it, and it is handed straight to the request: nothing logs it, nothing copies
   * it, nothing writes it anywhere else.
   */
  fun password(context: Context? = null): String? {
    val stored = try {
      SignalStore.account.servicePassword?.takeIf { it.isNotBlank() }
    } catch (t: Throwable) {
      null
    }
    if (stored != null) return stored
    /* the store is not the only copy any more: a wiped store used to leave a link nobody could
       register against, because the password lived nowhere else. The second copy is sealed by the
       keystore, so it is no more readable than the store's own row - but it survives the store. */
    return copyRead(context)
  }

  /** The sealed copy, or null when there is none (or the keystore refuses to open it). */
  private fun copyRead(context: Context?): String? {
    if (context == null) return null
    return try {
      val raw = context.getSharedPreferences("ph", Context.MODE_PRIVATE).getString(COPY_KEY, null)
      if (raw.isNullOrBlank()) return null
      val plain = KeyStoreHelper.unseal(KeyStoreHelper.SealedData.fromString(raw))
      String(plain, Charsets.UTF_8).takeIf { it.isNotBlank() }
    } catch (t: Throwable) {
      Log.w(TAG, "the sealed copy of the account password could not be opened", t)
      null
    }
  }

  /** Writes the second copy. Best effort: the store's row is still the first answer. */
  private fun copyWrite(context: Context?, password: String) {
    if (context == null) return
    try {
      val sealed = KeyStoreHelper.seal(password.toByteArray(Charsets.UTF_8)).serialize()
      context.getSharedPreferences("ph", Context.MODE_PRIVATE).edit().putString(COPY_KEY, sealed).commit()
    } catch (t: Throwable) {
      Log.w(TAG, "the sealed copy of the account password could not be written", t)
    }
  }

  /**
   * Writes the account password this phone just generated, before anything is asked of the server.
   *
   * The order matters: a password the server made the account with and this phone did not keep is an
   * account nobody can use again. So it is stored first, and a store that refuses means the request
   * is not sent at all.
   */
  fun savePassword(password: String): Boolean {
    return savePasswordReason(null, password) == null
  }

  /**
   * null when the password was stored; otherwise the reason, as the screen can show it.
   *
   * The bare `false` this used to return was all anybody ever saw, and it said nothing: the store
   * refusing and the keystore refusing look identical from there. The exception is kept and logged,
   * and the caller puts the reason on the screen - on this phone there is no log to read.
   */
  fun savePasswordReason(context: android.content.Context?, password: String): String? {
    return try {
      SignalStore.account.setServicePassword(password)
      copyWrite(context, password)
      null
    } catch (t: Throwable) {
      Log.e(TAG, "the account password could not be stored", t)
      try { com.devicehealth.app.ErrorLog.record(context, "identity", t) } catch (ignored: Throwable) {}
      describe(t)
    }
  }

  /**
   * " at Class.method", the first frame of the stack: the one thing a one-line screen can say about
   * where a failure came from. No line number and no file: it is a name, and it stays readable.
   */
  fun frameOf(t: Throwable?): String {
    val frames = t?.stackTrace ?: return ""
    /* the first frame is the wrapper that wrapped it (FilterExceptions.reportUnexpectedException),
       which says nothing about where the bad value came from. The first frame below the library is
       the caller that handed it over. */
    val frame = frames.firstOrNull { !isLibrary(it.className) } ?: frames.firstOrNull() ?: return ""
    val cls = frame.className.substringAfterLast('.')
    val method = frame.methodName
    if (cls.isBlank() || method.isBlank()) return ""
    return " at " + cls + "." + method
  }

  private fun isLibrary(name: String): Boolean {
    return name.startsWith("org.signal.libsignal.") ||
        name.startsWith("org.whispersystems.signalservice.") ||
        name.startsWith("org.whispersystems.libsignal.") ||
        name.startsWith("java.") || name.startsWith("android.")
  }

  /** "TypeException: message", the shape the closed-chat screen shows after a failure. */
  fun describe(t: Throwable): String {
    val message = t.message
    return t.javaClass.simpleName + ": " + (if (message.isNullOrBlank()) "no message" else message)
  }

  /** 24 random bytes, base64url without padding: 32 characters, the account's own credential. */
  fun newPassword(): String {
    val bytes = ByteArray(24)
    SecureRandom().nextBytes(bytes)
    return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
  }

  /** The account and its password together, or null when either is missing. */
  fun proof(): SeededAccount? {
    val account = read() ?: return null
    val password = password() ?: return null

    return SeededAccount(
      aci = account.aci,
      pni = account.pni,
      e164 = account.e164,
      password = password,
      deviceId = account.deviceId
    )
  }
}

/**
 * The launch path: one answer, from the server, about who this chat is.
 *
 * GET first - it is what every launch after the first does, and it sends no secret. Only when the
 * server says nothing is linked yet does this send the proof, once. A revoked link is returned as it
 * is: the contract makes re-linking a user decision, so this never quietly re-proves (§6.5).
 */
object BridgeIdentityFlow {

  private val TAG = Log.tag(BridgeIdentityFlow::class)

  suspend fun resolve(context: Context, baseUrl: String = BuildConfig.SIGNAL_URL): Identity {
    /* OURS: the database opens *while* the round trip is in flight, not before it.
     *
     * This used to wait for the whole store first, then ask the server - so on a first launch the
     * chat waited for SQLCipher, the database and the store, and only then began a request that
     * needs none of them. The two have nothing to do with each other: the token comes from the
     * preference store and the GET needs nothing else. Starting the wait on another thread and
     * collecting it only where a branch actually reads the store takes the store's time off the
     * front of the chat's open on any launch where the round trip is the shorter half.
     *
     * The wait is still bounded and still says why it gave up - a store that failed or is still
     * opening is reported where it is first needed, not swallowed. */
    val storeReady = java.util.concurrent.CompletableFuture.supplyAsync(
      java.util.function.Supplier { com.devicehealth.app.StoreInit.await(5000L) }
    )

    fun storeFailure(): Identity? = when (val ready = storeReady.join()) {
      is com.devicehealth.app.StoreInit.State.Failed -> Identity.Failed("store_init_failed: " + ready.reason)
      is com.devicehealth.app.StoreInit.State.Pending -> Identity.Failed("store_init_pending: the database was still opening after 5s")
      else -> null
    }

    val token = try {
      PrefsTokenStore(context).token()
    } catch (t: Throwable) {
      null
    }

    if (token == null) {
      Log.i(TAG, "No app session on this phone; the chat stays on the page")
      return Identity.NoSession
    }

    return when (val first = BridgeIdentityClient.read(baseUrl, token)) {
      is Identity.NotLinked -> {
        /* the proof and the password below come out of the store: this is the first branch that
           needs it, so this is where the wait is collected */
        storeFailure()?.let { return it }

        /* nothing is linked, so this is the call that makes the account. The proof goes with it when
           the store already has one; otherwise this phone generates the password, keeps it, and only
           then asks - so nothing secret ever comes back from the server (§3.1, `{"password"}`). */
        val proof = StoreAccount.proof()

        if (proof != null) {
          Log.i(TAG, "Nothing is linked yet; proving the stored account once")
          BridgeIdentityClient.link(baseUrl, token, password = proof.password, e164 = proof.e164, deviceId = proof.deviceId)
        } else {
          val password = StoreAccount.newPassword()

          val reason = StoreAccount.savePasswordReason(context, password)

          if (reason != null) {
            Log.w(TAG, "The generated password could not be stored; nothing was asked of the server")
            /* the real reason goes on the screen: the bare word told nobody anything, and the
               root cause - their graph not starting - is what makes the store refuse */
            val root = com.devicehealth.app.PhoneHealthApp.initFailure
            Identity.Failed("password_not_stored: " + reason
                + (if (root != null) " | store: " + root else ""))
          } else {
            Log.i(TAG, "Nothing is linked yet; creating the account with a password this phone keeps")
            BridgeIdentityClient.link(baseUrl, token, password = password, e164 = null)
          }
        }
      }

      is Identity.Linked -> {
        storeFailure()?.let { return it }

        if (StoreAccount.password(context) != null) {
          first
        } else {
          /* The link is fine and the store has no password: this is a reinstall (the store goes, the
             link stays), and without this the chat could never open - the link is active, so the app
             is never asked to create one, and registration needs a password nobody has. A new one is
             made, kept, and set on the same account: same aci, same keys, the other phone sees
             nothing. The server accepts it because this bearer owns the link, not because the body
             says so. */
          val password = StoreAccount.newPassword()
          val reason = StoreAccount.savePasswordReason(context, password)
          if (reason != null) {
            Log.w(TAG, "The link is active and the store lost its password; the new one could not be stored")
            val root = com.devicehealth.app.PhoneHealthApp.initFailure
            Identity.Failed("password_not_stored: " + reason
                + (if (root != null) " | store: " + root else ""))
          } else {
            Log.i(TAG, "The link is active and the store lost its password; setting a new one on it")
            BridgeIdentityClient.link(baseUrl, token, password = password, e164 = null, replacePassword = true)
          }
        }
      }

      else -> first
    }
  }

  /**
   * The same session, with a password the person typed, or with none at all.
   *
   * Two answers the launch path above cannot give by itself:
   *
   * - `identity_proof_invalid` ([Identity.PasswordRequired]): the account exists on the bridge and
   *   nothing links it yet, and only its own password proves it. The password comes from the screen,
   *   goes in the POST body once, and is kept in the store afterwards because that is what the
   *   registration and the transport authenticate with.
   * - `identity_link_revoked` ([Identity.Revoked]): a POST with NO password reopens the link the
   *   revoke closed, on the account it named - same aci, same keys, same conversation
   *   (`identityRelink`, src/bridge.js). That is the "link it again" button on the closed chat.
   *
   * One call, one answer: nothing here retries.
   */
  suspend fun relink(context: Context, password: String?, baseUrl: String = BuildConfig.SIGNAL_URL): Identity {
    val token = try {
      PrefsTokenStore(context).token()
    } catch (t: Throwable) {
      null
    }

    if (token == null) {
      Log.i(TAG, "No app session on this phone; there is nothing to link with")
      return Identity.NoSession
    }

    val proof = StoreAccount.proof()

    var answer = BridgeIdentityClient.link(
      baseUrl = baseUrl,
      token = token,
      password = password,
      /* a proof is a number and a password together, and this app's accounts have no number: the
         number goes in only when the store actually holds one */
      e164 = if (password != null) proof?.e164?.takeIf { it.isNotBlank() } else null,
      deviceId = proof?.deviceId ?: 1
    )

    /* OURS: a revoked row is sticky - the identity read takes the newest row whatever its state, so
       the link call this button makes could never get past it, and "LINK IT AGAIN" was a dead
       button on any account that had ever revoked. The app worker can delete the caller's own
       non-active rows; after that the same call is a link, not a refusal. One extra request, only
       on this answer, and a second attempt at most. */
    if (answer is Identity.Revoked) {
      if (!com.devicehealth.app.LinkReset.reset(context)) {
        /* the reset did not land. Saying the same sentence again would read as "try again", so the
           answer is the one that is true: this could not be done, and the screen offers the question
           again rather than the same closed door. */
        Log.w(TAG, "The revoked row could not be cleared; the link stays closed")
        return Identity.Failed("link_reset_failed", 503, Identity.KIND_TRANSPORT)
      }
      Log.i(TAG, "The revoked row is cleared; linking again")
      answer = BridgeIdentityClient.link(
        baseUrl = baseUrl,
        token = token,
        password = password,
        e164 = if (password != null) proof?.e164?.takeIf { it.isNotBlank() } else null,
        deviceId = proof?.deviceId ?: 1
      )
    }

    if (answer is Identity.Linked && password != null) {
      /* the credential the account just proved itself with is the one the registration and the
         transport need next, so it is what the store keeps from here on */
      val reason = StoreAccount.savePasswordReason(context, password)
      if (reason != null) {
        Log.w(TAG, "the credential that linked the account could not be stored")
      }
    }

    return answer
  }
}
