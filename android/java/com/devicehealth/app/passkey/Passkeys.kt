/* OURS: the two ceremonies, from the button to the answer.

   A registration is four steps and a sign-in is four steps, and every one of them can end in a
   different thing a person has to be told (bridge/PASSKEY-API.md): the options route refuses, the
   provider's sheet is dismissed, the device has no provider, the provider refuses the origin, the
   verify route refuses the answer. This file runs the steps in order, turns each of those into one
   PasskeyFailure, and hands the result back on the main thread. Nothing here builds a view or picks
   a word: the screen does both.

   No account is chosen here and none is passed. The parameters come from the server, which minted
   them for the session that asked, and the provider shows the device's own accounts so the person
   picks one. `user.id` is the handle the server issued, never something this client invents.

   The PRF extension is not part of this version. When it is, it is one more key in the create and get
   options and one more field in the answer, and it belongs here rather than in the protocol file. */
package com.devicehealth.app.passkey

import android.app.Activity
import android.util.Log
import com.devicehealth.app.Trace
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialNoCreateOptionException
import androidx.credentials.exceptions.CreateCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.exceptions.publickeycredential.CreatePublicKeyCredentialDomException
import androidx.credentials.exceptions.publickeycredential.GetPublicKeyCredentialDomException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

object Passkeys {

  private const val TAG = "Passkeys"

  /* OURS: the passkey routes live on the app's own worker now, not on the bridge.
     They were on the bridge, whose database is Turso, while the session that issued the request is
     minted by the app's worker into D1 - so a real session never resolved there and every ceremony
     ended in a 401 the screen showed as "that passkey didn't work" (his report, 251149872). One
     database and one origin: the routes are mounted on the app's worker, and the credential is
     scoped to the host that holds the account. This must stay the app's own origin - it is the RP
     ID the phone's provider checks against the asset links that origin publishes. */
  private val PASSKEY_ORIGIN = com.devicehealth.app.Endpoints.base().trimEnd('/')

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  /** Whether the screens should offer a passkey at all. */
  @JvmStatic
  fun isSupported(activity: Activity): Boolean = PasskeySupport.isSupported(activity)

  /**
   * Adds a passkey to the account [token] belongs to.
   *
   * The token is passed in rather than read from a store: the account screen already holds the
   * page's own session, and a second copy of it is a second session waiting to drift.
   */
  @JvmStatic
  fun register(activity: Activity, token: String?, callback: PasskeyCallback) {
    scope.launch {
      callback.onResult(runRegister(activity, token))
    }
  }

  /** Signs in with any passkey this device holds for the relying party, and returns the session. */
  @JvmStatic
  fun signIn(activity: Activity, callback: PasskeyCallback) {
    scope.launch {
      callback.onResult(runSignIn(activity))
    }
  }

  /**
   * Whether the account [token] belongs to already holds a passkey.
   *
   * The row asks this on open. A device that cannot run a ceremony answers `supported = false` and
   * the row says so instead of vanishing, and a call that fails leaves `registered` false rather
   * than putting an error on a screen nobody asked a question of.
   */
  @JvmStatic
  fun status(activity: Activity, token: String?, callback: PasskeyStateCallback) {
    val supported = PasskeySupport.isSupported(activity)
    scope.launch {
      var registered = false
      var known = supported && !token.isNullOrBlank()
      if (known) {
        try {
          registered = withContext(Dispatchers.IO) { PasskeyApi(PASSKEY_ORIGIN).status(token) }
        } catch (e: PasskeyRefusal) {
          Trace.fail("passkey.status", e)
          known = false
        } catch (e: PasskeyFormatException) {
          Trace.fail("passkey.status.malformed", e)
          known = false
        } catch (e: IOException) {
          Trace.fail("passkey.status.io", e)
          known = false
        } catch (e: Throwable) {
          Trace.fail("passkey.status.crash", e)
          known = false
        }
      }
      callback.onState(PasskeyState.of(registered, supported, known))
    }
  }

  /**
   * The passkeys this account holds, for the sheet that can remove one.
   *
   * Off the main thread, and every failure named the way a ceremony's is: the sheet has to be able
   * to say why it is empty instead of showing an empty list as if the account had none.
   */
  @JvmStatic
  fun list(activity: Activity, token: String?, callback: PasskeyListCallback) {
    val supported = PasskeySupport.isSupported(activity)
    scope.launch {
      if (!supported) {
        callback.onList(null, PasskeyFailure.UNSUPPORTED, null)
        return@launch
      }
      try {
        val body = withContext(Dispatchers.IO) { PasskeyApi(PASSKEY_ORIGIN).list(token) }
        callback.onList(PasskeyProtocol.credentialsFrom(body), null, null)
      } catch (e: PasskeyRefusal) {
        Trace.fail("passkey.list." + e.failure.name.lowercase(java.util.Locale.US), e)
        callback.onList(null, e.failure, e.message)
      } catch (e: PasskeyFormatException) {
        Trace.fail("passkey.list.malformed", e)
        callback.onList(null, PasskeyFailure.MALFORMED, e.message)
      } catch (e: IOException) {
        Trace.fail("passkey.list.io", e)
        callback.onList(null, PasskeyFailure.NETWORK, e.message)
      } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
      } catch (e: Throwable) {
        Trace.fail("passkey.list.crash", e)
        callback.onList(null, PasskeyFailure.CEREMONY_FAILED, describe(e))
      }
    }
  }

  /** Removes one of this account's own passkeys. The session is the authority; the id is a handle. */
  @JvmStatic
  fun remove(activity: Activity, token: String?, credentialId: String, callback: PasskeyRemoveCallback) {
    if (token.isNullOrBlank()) {
      callback.onRemoved(false, 0, PasskeyFailure.NO_SESSION, null)
      return
    }
    if (credentialId.isBlank()) {
      callback.onRemoved(false, 0, PasskeyFailure.BAD_REQUEST, null)
      return
    }
    scope.launch {
      try {
        val remaining = withContext(Dispatchers.IO) {
          PasskeyApi(PASSKEY_ORIGIN).remove(token, credentialId)
        }
        Trace.mark("passkey.removed+" + remaining)
        callback.onRemoved(true, remaining, null, null)
      } catch (e: PasskeyRefusal) {
        Trace.fail("passkey.remove." + e.failure.name.lowercase(java.util.Locale.US), e)
        callback.onRemoved(false, 0, e.failure, e.message)
      } catch (e: PasskeyFormatException) {
        Trace.fail("passkey.remove.malformed", e)
        callback.onRemoved(false, 0, PasskeyFailure.MALFORMED, e.message)
      } catch (e: IOException) {
        Trace.fail("passkey.remove.io", e)
        callback.onRemoved(false, 0, PasskeyFailure.NETWORK, e.message)
      } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
      } catch (e: Throwable) {
        Trace.fail("passkey.remove.crash", e)
        callback.onRemoved(false, 0, PasskeyFailure.CEREMONY_FAILED, describe(e))
      }
    }
  }

  private suspend fun runRegister(activity: Activity, token: String?): PasskeyOutcome {
    if (!PasskeySupport.isSupported(activity)) {
      Trace.mark("passkey.unsupported api=" + android.os.Build.VERSION.SDK_INT)
      return PasskeyOutcome.failed(PasskeyFailure.UNSUPPORTED)
    }
    if (token.isNullOrBlank()) return PasskeyOutcome.failed(PasskeyFailure.NO_SESSION)

    Trace.mark("passkey.register")
    return try {
      val api = PasskeyApi(PASSKEY_ORIGIN)
      val options = withContext(Dispatchers.IO) { api.registerOptions(token) }
      /* what the server asked the provider for, in one line: the rpId is the one thing the platform
         checks against the asset links, and a wrong one fails inside the sheet with nothing on this
         side to read. The challenge and the handle are lengths, never values. */
      Trace.mark("passkey.options " + shapeOf(options.publicKey))
      val answer = create(activity, options)
      val body = PasskeyProtocol.registerVerifyBody(options.challengeId, answer)
      Trace.mark("passkey.verify")
      withContext(Dispatchers.IO) { api.registerVerify(body) }
      Trace.mark("passkey.registered")
      PasskeyOutcome.success(null)
    } catch (e: PasskeyRefusal) {
      Trace.fail("passkey.register." + e.failure.name.lowercase(java.util.Locale.US), e)
      outcome(e)
    } catch (e: PasskeyFormatException) {
      Log.w(TAG, "The registration answer was not what the contract describes.", e)
      Trace.fail("passkey.register.malformed", e)
      PasskeyOutcome.failed(PasskeyFailure.MALFORMED, null, e.message)
    } catch (e: IOException) {
      Trace.fail("passkey.register.io", e)
      PasskeyOutcome.failed(PasskeyFailure.NETWORK, null, e.message)
    } catch (e: kotlinx.coroutines.CancellationException) {
      throw e
    } catch (e: Throwable) {
      /* Anything else used to escape this function and the coroutine with it: the callback was
         never called, so the screen kept its old word and said nothing at all. A failure nobody
         hears is worse than a failure with a vague sentence - this one names its own class. */
      Log.w(TAG, "The registration ceremony threw where it had no business throwing.", e)
      Trace.fail("passkey.register.crash", e)
      PasskeyOutcome.failed(PasskeyFailure.CEREMONY_FAILED, null, describe(e))
    }
  }

  private suspend fun runSignIn(activity: Activity): PasskeyOutcome {
    if (!PasskeySupport.isSupported(activity)) {
      Trace.mark("passkey.unsupported api=" + android.os.Build.VERSION.SDK_INT)
      return PasskeyOutcome.failed(PasskeyFailure.UNSUPPORTED)
    }

    Trace.mark("passkey.signin")
    return try {
      val api = PasskeyApi(PASSKEY_ORIGIN)
      val options = withContext(Dispatchers.IO) { api.loginOptions() }
      Trace.mark("passkey.signin.options rp=" + rpIdOf(options.publicKey))
      val answer = assert(activity, options)
      val body = PasskeyProtocol.loginVerifyBody(options.challengeId, answer)
      Trace.mark("passkey.signin.verify")
      val session = withContext(Dispatchers.IO) { api.loginVerify(body) }
      Trace.mark("passkey.signin.done")
      PasskeyOutcome.success(session)
    } catch (e: PasskeyRefusal) {
      Trace.fail("passkey.signin." + e.failure.name.lowercase(java.util.Locale.US), e)
      outcome(e)
    } catch (e: PasskeyFormatException) {
      Log.w(TAG, "The sign-in answer was not what the contract describes.", e)
      Trace.fail("passkey.signin.malformed", e)
      PasskeyOutcome.failed(PasskeyFailure.MALFORMED, null, e.message)
    } catch (e: IOException) {
      Trace.fail("passkey.signin.io", e)
      PasskeyOutcome.failed(PasskeyFailure.NETWORK, null, e.message)
    } catch (e: kotlinx.coroutines.CancellationException) {
      throw e
    } catch (e: Throwable) {
      Log.w(TAG, "The sign-in ceremony threw where it had no business throwing.", e)
      Trace.fail("passkey.signin.crash", e)
      PasskeyOutcome.failed(PasskeyFailure.CEREMONY_FAILED, null, describe(e))
    }
  }

  /** Step two of a registration: the provider's own sheet, then its answer. */
  private suspend fun create(activity: Activity, options: PasskeyOptions): RegistrationAnswer {
    val requestJson = PasskeyProtocol.createRequestJson(options.publicKey)
    /* the whole object, in the report, before it is handed to the platform: every field in it is
       public (a challenge, the rp id, an opaque user handle, the algorithms), and when the provider
       answers "the data is not valid" this string is the only way to see which field it means */
    Trace.mark("passkey.create.request " + requestJson.take(600))
    Trace.mark("passkey.sheet")
    val response = try {
      CredentialManager.create(activity).createCredential(
        context = activity,
        request = CreatePublicKeyCredentialRequest(requestJson = requestJson)
      )
    } catch (e: CreateCredentialException) {
      record("create", e, options, activity)
      throw ceremonyFailure(e)
    }
    Trace.mark("passkey.sheet.done")

    if (response !is CreatePublicKeyCredentialResponse) {
      Log.w(TAG, "The provider answered a registration with another credential type.")
      throw PasskeyRefusal(PasskeyFailure.CEREMONY_FAILED, null, "the provider answered with another credential type")
    }

    val answer = PasskeyProtocol.registrationAnswer(response.registrationResponseJson)
    val stripped = Attestation.withoutAttestation(Base64Url.decode(answer.attestationObject))
    return answer.copy(attestationObject = Base64Url.encode(stripped))
  }

  /** Step two of a sign-in: the provider offers the passkeys this device holds, and signs. */
  private suspend fun assert(activity: Activity, options: PasskeyOptions): AssertionAnswer {
    val requestJson = PasskeyProtocol.getRequestJson(options.publicKey)
    Trace.mark("passkey.sheet")
    val response = try {
      CredentialManager.create(activity).getCredential(
        context = activity,
        request = GetCredentialRequest(listOf(GetPublicKeyCredentialOption(requestJson = requestJson)))
      )
    } catch (e: GetCredentialException) {
      record("get", e, options, activity)
      throw ceremonyFailure(e)
    }
    Trace.mark("passkey.sheet.done")

    val credential = response.credential
    if (credential !is PublicKeyCredential) {
      Log.w(TAG, "The provider answered a sign-in with another credential type.")
      throw PasskeyRefusal(PasskeyFailure.CEREMONY_FAILED, null, "the provider answered with another credential type")
    }

    return PasskeyProtocol.assertionAnswer(credential.authenticationResponseJson)
  }

  /**
   * The provider's refusal, written down before it is turned into a sentence.
   *
   * A toast is two lines and the screen cuts it - "create: android.cr..." was all anyone could read
   * of the one failure that mattered. This puts the whole thing where the device report already
   * collects it: the trace (class name, message, the provider's own `type`, the rpId the server
   * asked for) and the error log (the exception with its cause chain). `Trace.fail` writes the
   * stack of the step, so the report carries where in the ceremony it stopped as well.
   */
  private fun record(step: String, e: Exception, options: PasskeyOptions, context: android.content.Context) {
    val type = when (e) {
      is CreateCredentialException -> e.type
      is GetCredentialException -> e.type
      else -> null
    }
    val message = when (e) {
      is CreateCredentialException -> e.errorMessage?.toString()
      is GetCredentialException -> e.errorMessage?.toString()
      else -> e.message
    }
    val createDom = (e as? CreatePublicKeyCredentialDomException)?.domError?.javaClass?.simpleName
    val getDom = (e as? GetPublicKeyCredentialDomException)?.domError?.javaClass?.simpleName
    val dom = createDom ?: getDom
    /* one string, built as a list: a line that starts with `+` is not a continuation in Kotlin, it
       is a unary plus on the string above it, and that does not compile */
    Trace.mark(listOf(
      "passkey.$step.provider",
      "cls=" + e.javaClass.name,
      "type=" + (type ?: "-"),
      "rp=" + rpIdOf(options.publicKey),
      "msg=" + (message ?: "-").replace('\n', ' ').take(300),
      "dom=" + (dom ?: "-")
    ).joinToString(" "))
    Trace.fail("passkey." + step + ".provider", e)

    /* and the same row where the worker's table can read it. The trace ring is on the phone, and a
       DOM refusal that only exists there is a refusal nobody here can look at: the same lesson the
       carrier rows taught. Nothing in this row can be a secret - a class name, the provider's type,
       the rpId, its sentence, and the DOM code. */
    try {
      val fields = org.json.JSONObject()
      fields.put("result", "failed")
      fields.put("step", step)
      fields.put("cls", e.javaClass.name)
      if (!type.isNullOrEmpty()) fields.put("type", type)
      fields.put("rp", rpIdOf(options.publicKey))
      if (!message.isNullOrEmpty()) fields.put("msg", message.replace('\n', ' ').take(300))
      if (!dom.isNullOrEmpty()) fields.put("dom", dom)
      val app = context.applicationContext
      Thread({
        try {
          // main-thread-ok: inside the thread started just above, never the UI
          kotlinx.coroutines.runBlocking {
            com.devicehealth.app.net.HttpWorkerApi.forApp(app).diagClient("passkey", step, fields)
          }
        } catch (t: Throwable) {
          /* a diagnostic never costs the ceremony */
        }
      }, "passkey-diag").start()
    } catch (t: Throwable) {
      /* nothing to add */
    }
  }

  /** The rpId the server sent, for the trace. "-" when the options carried none.
   *
   * TWO SHAPES, ONE ANSWER. The two ceremonies carry it differently, and both are correct: a create
   * sends `rp: {id, name}` and a get sends `rpId` as a plain string. This read only the first, so
   * every sign-in line in the trace said `rp=-` - the one field that says whether the phone was
   * asked for the origin the asset links are published on, missing from the ceremony that needs it
   * most. Read both; the object wins when both are present. */
  private fun rpIdOf(publicKey: JsonObject): String {
    return try {
      val rp = publicKey["rp"] as? JsonObject
      val id = rp?.get("id") as? JsonPrimitive
      if (id != null) return id.content
      val flat = publicKey["rpId"] as? JsonPrimitive ?: return "-"
      flat.content
    } catch (t: Throwable) {
      "-"
    }
  }

  private fun stringOf(publicKey: JsonObject, key: String): String? {
    return try { (publicKey[key] as? JsonPrimitive)?.content } catch (t: Throwable) { null }
  }

  /**
   * What the server asked the provider for, as a shape rather than as values: the rpId, how long
   * the challenge and the user handle are, how many algorithms were offered and how many
   * credentials were excluded. A request the platform will refuse is refused for one of those, and
   * this line says which one is off without putting a challenge or an account handle in a report
   * the person may share.
   */
  private fun shapeOf(publicKey: JsonObject): String {
    return try {
      val rp = publicKey["rp"] as? JsonObject
      val user = publicKey["user"] as? JsonObject
      val alg = (publicKey["pubKeyCredParams"] as? kotlinx.serialization.json.JsonArray)?.size ?: 0
      val excl = (publicKey["excludeCredentials"] as? kotlinx.serialization.json.JsonArray)?.size ?: 0
      val sel = publicKey["authenticatorSelection"] as? JsonObject
      listOf(
        "rp=" + rpIdOf(publicKey),
        "ch=" + (stringOf(publicKey, "challenge")?.length ?: 0),
        "user=" + (user?.let { stringOf(it, "id")?.length } ?: 0),
        "alg=" + alg,
        "excl=" + excl,
        "rk=" + (sel?.let { stringOf(it, "residentKey") } ?: "-")
      ).joinToString(" ")
    } catch (t: Throwable) {
      "unreadable"
    }
  }

  /** A provider that turned the ceremony down, said in the one word the screen needs. */
  private fun ceremonyFailure(e: CreateCredentialException): PasskeyRefusal {
    return when (e) {
      is CreateCredentialCancellationException -> PasskeyRefusal(PasskeyFailure.CANCELED, null, "the passkey sheet was dismissed")
      is CreateCredentialNoCreateOptionException -> PasskeyRefusal(PasskeyFailure.UNSUPPORTED, null, "no provider can create a passkey here")
      is CreateCredentialProviderConfigurationException -> PasskeyRefusal(PasskeyFailure.UNSUPPORTED, null, "the provider is not configured")
      is CreatePublicKeyCredentialDomException -> domFailure(e)
      /* the provider's own words, not ours: `type` is the exception class it chose and
         `errorMessage` is what it wrote about it */
      else -> PasskeyRefusal(PasskeyFailure.CEREMONY_FAILED, null, providerWords("create", e))
    }
  }

  private fun ceremonyFailure(e: GetCredentialException): PasskeyRefusal {
    return when (e) {
      is GetCredentialCancellationException -> PasskeyRefusal(PasskeyFailure.CANCELED, null, "the passkey sheet was dismissed")
      is NoCredentialException -> PasskeyRefusal(PasskeyFailure.NO_CREDENTIAL, null, "this device holds no passkey for the account")
      is GetPublicKeyCredentialDomException -> domFailure(e)
      else -> PasskeyRefusal(PasskeyFailure.CEREMONY_FAILED, null, providerWords("get", e))
    }
  }

  /**
   * What the provider said, in its own terms.
   *
   * `CredentialException.type` is the class the provider picked ("androidx.credentials.TYPE_...")
   * and `errorMessage` is the sentence it attached. Both are the only account of a refusal that
   * exists anywhere: the platform does not log it for us and the screen used to flatten it into
   * "Something went wrong".
   */
  private fun providerWords(step: String, e: Exception): String {
    val type: String? = when (e) {
      is CreateCredentialException -> e.type
      is GetCredentialException -> e.type
      else -> e.javaClass.simpleName
    }
    val message: String? = when (e) {
      is CreateCredentialException -> e.errorMessage?.toString()
      is GetCredentialException -> e.errorMessage?.toString()
      else -> e.message
    }
    /* the class first: a CreateCredentialProviderConfigurationException and a plain
       CreateCredentialException can carry the same `type` on different devices, and the class is
       what says which one happened */
    return listOf(step, e.javaClass.simpleName, type, message)
      .filter { !it.isNullOrBlank() }.joinToString(": ")
  }

  /** A class name and a message: what an unexpected throw is called, for the sentence and the trace. */
  private fun describe(e: Throwable): String {
    val message = e.message
    return if (message.isNullOrBlank()) e.javaClass.simpleName else e.javaClass.simpleName + ": " + message
  }

  /**
   * OURS: a DOM refusal, named by its own code.
   *
   * `DomError.toString()` is `Class@hash` and nothing else - the screen showed
   * "androidx.credentials.exceptions.domerrors.DataError@4b1a0f0" and the trace carried the same
   * empty string, which is why this failure survived three rounds of guessing. The code is on the
   * exception: `type` is `.../androidx.credentials.TYPE_DATA_ERROR` and `errorMessage` is the
   * platform's own sentence. Both are read here, the class name is kept beside them, and the whole
   * thing goes to the trace before it becomes a sentence on the screen.
   */
  private fun domFailure(e: CreatePublicKeyCredentialDomException): PasskeyRefusal =
    domRefusal("create", e.type, e.errorMessage?.toString(), e.domError?.javaClass?.simpleName)

  private fun domFailure(e: GetPublicKeyCredentialDomException): PasskeyRefusal =
    domRefusal("get", e.type, e.errorMessage?.toString(), e.domError?.javaClass?.simpleName)

  private fun domRefusal(step: String, type: String?, message: String?, dom: String?): PasskeyRefusal {
    val words = listOf(step, dom ?: "DomError", type, message)
      .filter { !it.isNullOrBlank() }.joinToString(": ")
    Log.w(TAG, "The provider turned the ceremony down: " + words)
    Trace.mark("passkey.dom " + words.take(300))
    Trace.fail("passkey.dom." + step, IllegalStateException(words))
    val origin = words.contains("NotAllowed", ignoreCase = true) ||
      words.contains("Security", ignoreCase = true) ||
      words.contains("origin", ignoreCase = true) ||
      words.contains("ORIGIN", ignoreCase = true)
    return if (origin) {
      PasskeyRefusal(PasskeyFailure.ORIGIN_NOT_ALLOWED, null, words)
    } else {
      PasskeyRefusal(PasskeyFailure.CEREMONY_FAILED, null, words)
    }
  }

  private fun outcome(e: PasskeyRefusal): PasskeyOutcome {
    if (e.failure == PasskeyFailure.NETWORK) {
      Log.w(TAG, "A passkey route did not answer.")
    }
    return PasskeyOutcome.failed(e.failure, e.code, e.message)
  }
}
