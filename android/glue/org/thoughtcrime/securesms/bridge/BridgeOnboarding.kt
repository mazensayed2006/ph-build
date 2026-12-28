/*
 * OURS. The half of setting the chat up that the identity route cannot do by itself.
 *
 * A creation returns an account with no device row and no keys, so `whoami` answers 401 until the
 * phone registers its own keys (BRIDGE-IDENTITY-CONTRACT.md §3.1). This is that step, and it is the
 * call the app already knows: the ported registration data layer's own `POST /v1/registration`, with
 * the identity keys and the signed prekeys it builds, then `registerAccountLocally`, which is what
 * writes the account into the store.
 *
 * No verification session and no code: the bridge does not check a session id on `/v1/registration`,
 * and the code round trip would be two extra requests with no security behind them. The one thing
 * that must be right is the password - the same one the identity call made the account with, because
 * a different password on re-registration replaces the credential and revokes the link (§3.1, §5.6).
 * It is read from the store, which is where step 2 put it.
 *
 * The order is fixed and each step is a refusal, not a retry:
 *
 * 1. the password from the store - no password, no setup;
 * 2. the registration itself, with the number the link named;
 * 3. the store compared against the link (`BridgeAccountSeeder`): a different account is a mismatch,
 *    nothing is written and the chat stays on the page;
 * 4. `whoami` once. A 200 is the proof the device row exists; anything else is "not ready yet".
 *
 * Nothing here loops: every step runs once per attempt, and an attempt is one tap on the hidden entry.
 */

package org.thoughtcrime.securesms.bridge

import android.content.Context
import org.signal.core.util.logging.Log
import org.signal.core.models.ServiceId
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.registration.data.LocalRegistrationMetadataUtil
import org.thoughtcrime.securesms.registration.data.RegistrationData
import org.thoughtcrime.securesms.registration.data.RegistrationRepository
import org.thoughtcrime.securesms.registration.data.network.RegisterAccountResult

object BridgeOnboarding {

  private val TAG = Log.tag(BridgeOnboarding::class)

  sealed interface Result {
    /** Keys registered, store matches the link, `whoami` answers 200. */
    data object Ready : Result

    data class NotReady(val step: String) : Result
  }

  suspend fun complete(context: Context, session: IdentitySession, baseUrl: String): Result {
    val password = StoreAccount.password(context)

    if (password == null) {
      Log.w(TAG, "The store has no account password; nothing can be registered")
      return Result.NotReady("password")
    }

    val number = session.account.e164

    /* An account with no number is the normal case now (his decision, 225083161): nothing is refused
       for the missing number. The Basic username of the registration is the ACI, which is the name
       the bridge worker finds the row by when there is no e164 to present (§3.1).

       The test is "+" and not isBlank: a number that is present but not an E.164 is not a name the
       bridge can look an account up by, and it answers 400 instead of registering. Only a real
       number is presented; anything else presents the ACI. */
    val username = if (number.startsWith("+")) number else session.account.aci

    if (username.isBlank()) {
      Log.w(TAG, "The link names neither a number nor an ACI; there is nothing to register")
      return Result.NotReady("name")
    }

    /* THE ACI, AND ITS IDENTITY PAIR, BEFORE ANYTHING READS THEM (fresh install, 28/12).

       A phone that signed in with a username and a password has the app's session and nothing else.
       The ported registration below generates an identity pair "if the store had none", but it reads
       the pair while it builds, so on a clean install it threw before it got that far: the chat showed
       "The chat is not ready yet (registration: NullPointerException: no message at
       AccountValues.getAciIdentityKey)" - PH-C8C6 - on build 9252e1a2 (device journey 52260699629,
       and every clean install before it).

       So both facts are written here, where the link's own identity is already in hand and nothing has
       read the store yet. Nothing for a phone that already has its pair, no escrow, no recovery
       material: the same two writes the bridge seeding makes, in the only order that works. */
    try {
      val account = SignalStore.account
      if (account.aci == null && session.account.aci.isNotBlank()) {
        account.setAci(ServiceId.ACI.parseOrThrow(session.account.aci))
        com.devicehealth.app.Trace.mark("onboarding.aci-set")
      }
      if (account.aci != null && !account.hasAciIdentityKey()) {
        account.generateAciIdentityKeyIfNecessary()
        com.devicehealth.app.Trace.mark("onboarding.aci-key-generated")
      }
    } catch (t: Throwable) {
      com.devicehealth.app.Trace.mark("onboarding.aci-key-failed " + t.javaClass.simpleName)
    }

    /* OURS: and the same pair, through the one place that also covers the two states the block above
       cannot: a store that says the pair is set and will not read it (the getter then throws for
       ever, because `generateAciIdentityKeyIfNecessary` returns early on the public half alone), and
       a pair handed in by a restore. Idempotent, so on the phone the block above just served this
       costs nothing and writes nothing. */
    /* OURS: and when it cannot, the sentence names the cause. "identity" alone was the whole of what
       a device run could say about the same refusal, which is a build spent guessing. */
    val bridge = org.thoughtcrime.securesms.recovery.RecoveryStoreBridge(context)
    val identityReady = try {
      bridge.ensureAciIdentity()
    } catch (t: Throwable) {
      com.devicehealth.app.Trace.fail("identity.aci.ensure", t)
      return Result.NotReady("identity: " + StoreAccount.describe(t) + StoreAccount.frameOf(t))
    }
    if (!identityReady) {
      Log.w(TAG, "The account identity could not be written; registration cannot run without it")
      return Result.NotReady("identity: " + bridge.aciIdentityFailure)
    }

    /* the same body the ported registration flow sends, and the same password it was created with */
    val registrationData = RegistrationData(
      code = "",
      e164 = number,
      password = password,
      registrationId = RegistrationRepository.getRegistrationId(),
      profileKey = RegistrationRepository.getProfileKey(number),
      fcmToken = RegistrationRepository.getFcmToken(context),
      pniRegistrationId = RegistrationRepository.getPniRegistrationId(),
      recoveryPassword = null,
      username = username
    )

    val registered = try {
      com.devicehealth.app.Trace.enter("registration")
      try {
        RegistrationRepository.registerAccount(context, null, registrationData)
      } finally {
        com.devicehealth.app.Trace.exit("registration")
      }
    } catch (t: Throwable) {
      Log.w(TAG, "The registration call itself failed", t)
      /* Two ways out of a screen that only has room for one line: the frame it stopped in, on the
         screen, and the whole stack in the log the phone uploads by itself (ErrorLog -> api/errors).
         Without both, a failure here is a message nobody can act on - which is where this one
         started: an AssertionError from inside the registration, with nothing to point at. */
      try { com.devicehealth.app.ErrorLog.record(context, "registration", t) } catch (ignored: Throwable) {}
      /* the TLS reading rides along: the same "Trust anchor" failure means two different things, and
         which one it is decides whether the build is old or the phone refuses our chain */
      val tls = try { com.devicehealth.app.BridgeTls.describe() } catch (ignored: Throwable) { "" }
      return Result.NotReady("registration: " + StoreAccount.describe(t) + StoreAccount.frameOf(t) + tls
          + com.devicehealth.app.BridgeTls.cycle(t))
    }

    if (registered !is RegisterAccountResult.Success) {
      Log.w(TAG, "The keys were not registered; the chat stays on the page")
      /* which answer it was, and what it was carrying: a 422 and a dead network read the same
         from the word "registration", and they need different things done about them */
      val cause = try {
        registered.getCause()
      } catch (t: Throwable) {
        null
      }
      return Result.NotReady("registration: " + registered.javaClass.simpleName
          + (if (cause != null) " - " + StoreAccount.describe(cause) else ""))
    }

    /* Two steps, each with its own name on the screen. "store" alone cost a build cycle: the account
       was registered and the failure said only that word, so neither the step nor the exception
       could be read off the phone. */
    val metadata = try {
      /* registerAccount() generated the identity keys if the store had none, so they exist by now
         and are the ones the server just stored. There is no PIN in this build, so no reglock. */
      com.devicehealth.app.Trace.enter("store.metadata")
      LocalRegistrationMetadataUtil.createLocalRegistrationMetadata(
        localAciIdentityKeyPair = SignalStore.account.aciIdentityKey,
        localPniIdentityKeyPair = SignalStore.account.pniIdentityKey,
        registrationData = registrationData,
        remoteResult = registered.accountRegistrationResult,
        reglockEnabled = false
      )
    } catch (t: Throwable) {
      Log.w(TAG, "The account was registered but its metadata could not be built", t)
      try { com.devicehealth.app.ErrorLog.record(context, "store:metadata", t) } catch (ignored: Throwable) {}
      return Result.NotReady("store:metadata: " + StoreAccount.describe(t) + StoreAccount.frameOf(t))
    }

    try {
      com.devicehealth.app.Trace.exit("store.metadata")
      com.devicehealth.app.Trace.enter("store.write")
      RegistrationRepository.registerAccountLocally(context, metadata)
      com.devicehealth.app.Trace.exit("store.write")

      /* a token that arrived before this install had an account was kept on the phone */
      runCatching { org.thoughtcrime.securesms.gcm.BridgeFcmService.flushStoredToken(context) }
    } catch (t: Throwable) {
      Log.w(TAG, "The account was registered but could not be written into the store", t)
      try { com.devicehealth.app.ErrorLog.record(context, "store:write", t) } catch (ignored: Throwable) {}
      return Result.NotReady("store:write: " + StoreAccount.describe(t) + StoreAccount.frameOf(t)
          + com.devicehealth.app.BridgeTls.cycle(t))
    }

    /* the store the transport will read, compared against the account the server linked */
    val seeded = try {
      BridgeAccountSeeder.seed(session.account, StoreAccount.password(context), SignalStoreAccountSeedTarget())
    } catch (t: Throwable) {
      Log.w(TAG, "The store could not be read after registration", t)
      SeedResult.NoProof
    }

    if (seeded == SeedResult.IdentityMismatch) {
      Log.w(TAG, "The store holds a different account than the link; nothing was written")
      return Result.NotReady("mismatch")
    }

    val account = SeededAccount(
      aci = session.account.aci,
      pni = session.account.pni,
      e164 = session.account.e164,
      password = password,
      deviceId = session.account.deviceId
    )

    if (!BridgeSession.whoamiOk(baseUrl, account)) {
      Log.w(TAG, "whoami still refuses the account; the chat stays on the page")
      return Result.NotReady("whoami")
    }

    Log.i(TAG, "The account has its keys, its device row and a valid session")
    return Result.Ready
  }
}
