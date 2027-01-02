package com.devicehealth.app

/*
 * OURS. Two things this app has to do before any ported screen can run, and one rule about where
 * the app is allowed to come back to.
 *
 * 1. Start their dependency graph. `SignalStore`, `SignalDatabase` and every view model behind the
 *    conversation read `AppDependencies.requireApplication()` / `requireProvider()`, and both throw
 *    until `AppDependencies.init(...)` has run. In their app that happens in
 *    `ApplicationContext.onCreate` (`bubble-port/org/thoughtcrime/securesms/ApplicationContext.java:443`);
 *    this app had no `Application` at all, so a native screen would have thrown on its first store
 *    access. It is wrapped: if their graph refuses to start on this build, the health page still
 *    opens. The disguise is the one thing that must never fail because of the port.
 *
 * 2. Keep the chat where it belongs. The health page is the app's front door and the thing it comes
 *    back to; the conversation is a screen behind the hidden entry and the PIN. The page's own chat
 *    has always followed that rule (`__phPause` sends the page home, `__phResume` puts the health
 *    page back in front). The native chat has to follow it too, or leaving the app from it would
 *    put the conversation in front of whoever picks the phone up, with no PIN in the way.
 *
 *    So: when the *whole app* leaves the foreground with the conversation on top, the conversation
 *    closes. The health page underneath is what is left, so opening the app again lands on it, and
 *    the PIN is asked again before the chat opens. A screen of ours opening on top of the chat (the
 *    camera, the profile, the picker) never reaches that branch: those start before the chat stops,
 *    so the count below never falls to zero.
 *
 * 3. And what a return is allowed to show. Closing the conversation was not enough: he left the app
 *    on the account screen, came back from the task switcher, and it put him straight back there -
 *    and on into the other party's profile. So the resume path decides once, for every screen: a
 *    return lands on the health home, always. Not the conversation, not a profile, not settings,
 *    and not a PIN prompt either. Whatever was open stays in the back stack underneath; it is
 *    simply not the first thing on the glass. See onActivityResumed below.
 */

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import org.conscrypt.ConscryptSignal
import org.signal.aesgcmprovider.AesGcmProvider
import org.signal.core.util.AppForegroundObserver
import org.signal.core.util.PartAuthorityUris
import org.signal.remoteconfig.RemoteConfig
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.dependencies.AppRemoteConfigDependencies
import org.thoughtcrime.securesms.dependencies.ApplicationDependencyProvider
import java.security.Security

class PhoneHealthApp : Application(), Application.ActivityLifecycleCallbacks {

  /** the last media sweep a return to the app asked for, and the least time between two. */
  private var lastMediaReconcile = 0L
  private val MEDIA_RECONCILE_EVERY_MS = 60_000L

  companion object {
    private const val TAG = "PhoneHealthApp"

    /**
     * Why their dependency graph did not start on this launch, or null when it did.
     *
     * The app is built to open the health page whatever happens here, so a failure used to be a
     * line in a log nobody can read. It is kept because it is the root cause behind the chat not
     * opening: the store refuses every write when it never started, and the screen that reports a
     * refused write can say this too.
     */
    @Volatile
    var initFailure: String? = null
      private set

    private fun describe(t: Throwable): String {
      val message = t.message
      return t.javaClass.simpleName + ": " + (if (message.isNullOrBlank()) "no message" else message)
    }
  }

  /** Activities of this app that are started and not yet stopped. Zero means the app is away. */
  private var started = 0

  /* true between "the app came back" and the first screen that resumes on the way in */
  private var returnedFromBackground = false

  override fun attachBaseContext(base: Context) {
    /* their plain-text key/value store is read before anything else (their
       ApplicationContext.attachBaseContext does the same, line 657); it needs no database */
    try {
      org.signal.storage.keyvalue.PlainTextKeyValueStore.init(base, BuildConfig.VERSION_CODE)
    } catch (t: Throwable) {
      Log.w(TAG, "the plain-text store did not start", t)
    }
    super.attachBaseContext(base)
  }

  override fun onCreate() {
    /* OURS, 30/12: THE DEBUG BUILD CAN BE TOLD WHERE TO SEND ITS OWN TRAFFIC, FIRST OF ALL.
     *
     * An instrumented run creates this Application before any test code runs, so the loopback guard
     * the JVM harness uses (LoopbackRunner) cannot cover it: by the time a @Before could set a base,
     * the launch flush below has already posted to the live worker. The address therefore travels in
     * the DEBUG manifest (`android/app/src/debug/AndroidManifest.xml`) and is read here, before
     * anything else, only in a debug build. A release build has no such entry and is unchanged. */
    if (BuildConfig.DEBUG) {
      try {
        val info = packageManager.getApplicationInfo(packageName, android.content.pm.PackageManager.GET_META_DATA)
        val base = info.metaData?.getString("ph.test.base")
        if (!base.isNullOrBlank()) Endpoints.testBase = base
      } catch (t: Throwable) {
        /* no entry, no package manager answer: the shipping address stands */
      }
    }
    Perf.begin("cold.start")
    /* THE OUTBOX IS FLUSHED BY THE PROCESS, NOT BY THE SCREEN. A message typed with no network has
       to leave when the network returns even if the chat was closed in between - and on this app
       that is the common case, because a person who sees "no connection" puts the phone away. The
       callback is registered once, here, and its only job is to send what is waiting. */
    try {
      com.devicehealth.app.net.NetWatch.start(this)
    } catch (t: Throwable) {
      com.devicehealth.app.Trace.mark("net.watch.start-failed")
    }
    /* OURS: AN INSTALLED UPDATE LEAVES ITS APK BEHIND. files/update is read by the installer and by
       nothing else, so a file for the build that is running, or for an older one, is dead weight -
       about 76 MB each, and before this nothing ever removed one. On a thread, once per launch, and
       it deletes only what is provably finished (UpdateFiles.sweep explains each rule). */
    try {
      Thread({
        try {
          com.devicehealth.app.update.UpdateFiles.sweep(this)
        } catch (t: Throwable) {
          /* a sweep that cannot run must never take the launch with it */
        }
      }, "update-sweep").start()
    } catch (t: Throwable) {
      /* no thread, no sweep: the row still deletes its own file when the install answers */
    }
    /* OURS: their logger, switched on.

       `Log` starts on NoopLogger and only `Log.initialize` replaces it - and the one call that does
       that in this tree is in their ApplicationContext (line 395), a class this app does not use at
       all. So every `Log.w` the bridge writes went nowhere: no logcat line, nothing to read back on
       a phone with no adb attached. That is why a failure inside `ChatEntry` was a screen saying
       "The account is still being set up" and no record of what threw.

       AndroidLogger is the logcat half, and logcat is the half a build can read back: the report
       screen reads it with `logcat -d --pid` and puts it in the file that gets shared. Their
       PersistentLogger is deliberately NOT in this list yet - its constructor opens the log
       database with the store's key, and at this point in the launch the store has not been opened
       (it is opened off this thread in StoreInit). A database open on the main thread before the
       store is the exact freeze this app has spent a week chasing; when the store is up it can be
       added, in one line, from there.

       `Log` here is `android.util.Log` (this file imports it), so their logger is named in full. */
    try {
      org.signal.core.util.logging.Log.initialize(org.signal.core.util.logging.AndroidLogger)
    } catch (t: Throwable) {
      Log.w(TAG, "their logger did not start", t)
    }

    /* OURS: crashes reach us without anybody copying anything.

       First thing in onCreate, before a screen, a theme or their dependency graph can die: the
       crash reporter is started and told which build and which install this is. The steps that led
       to a crash are not set here - Trace feeds those from the paths it already measures, so the
       report arrives with the last steps the app took instead of a bare stack. Never fatal: a
       reporting failure is a line in the log, and the health page still opens. */
    try {
      CrashReporting.install(this)
    } catch (t: Throwable) {
      Log.w(TAG, "crash reporting did not start", t)
    }

    /* a theme chosen by hand is the app's, and AppCompat carries it to every screen after this */
    NativeTheme.applyStored(this)
    super.onCreate()

    /* the feature flags (android/FEATURE-FLAGS.md): the cached answer and the local override file are
       read here, once, and the worker is asked on a background thread. A failure leaves every area
       on, which is the direction this must fail in. */
    try {
      FeatureFlags.install(this)
    } catch (t: Throwable) {
      Log.w(TAG, "the feature flags did not install", t)
    }

    /* Two of their singletons that only their ApplicationContext ever initialized, and this app has
       no such class: a call missing here is missing everywhere, and it shows up much later as a
       crash that does not name its cause.

       RemoteConfig: the network stack reads it - AccountManagerFactory reads
       RemoteConfig.okHttpAutomaticRetry() and RemoteConfig.groupLimits() on the way into
       registration - and until initDependencies runs, every read throws
       UninitializedPropertyAccessException: lateinit property dependencies has not been initialized.
       That was the chat's "The chat is not ready yet (registration: ...)".

       PartAuthorityUris: every attachment uri is built from it, and it was initialized only in their
       ApplicationContext (and lazily on the first avatar request).

       Both are a field assignment and need no database, so they happen here, before anything can read
       them. RemoteConfig's stored values are loaded later, in StoreInit, because reading those needs
       the store. */
    /* Their "security-provider" step, which only their ApplicationContext ran: AES/GCM and Conscrypt
       are inserted at the front of the JCA list, and their crypto code asks for them by name. Without
       it the platform provider answers instead. Their startup list runs this before the store is
       opened, and so does this.

       Conscrypt needs its native library; on a build without it checkAvailability() throws, and that
       must not take the health page down with it - so it is caught and logged, and the platform
       provider stays in place. */
    try {
      val aes = Security.insertProviderAt(AesGcmProvider(), 1)
      if (aes < 0) Log.e(TAG, "the AES/GCM provider was not installed")
      val conscrypt = Security.insertProviderAt(ConscryptSignal.newProvider(), 2)
      if (conscrypt < 0) Log.w(TAG, "the Conscrypt provider was not installed; it may already be present")
    } catch (t: Throwable) {
      Log.w(TAG, "the security providers were not installed", t)
    }

    try {
      RemoteConfig.initDependencies(AppRemoteConfigDependencies)
    } catch (t: Throwable) {
      Log.e(TAG, "the remote config dependencies were not installed", t)
      if (initFailure == null) initFailure = describe(t)
    }

    try {
      PartAuthorityUris.init(packageName)
    } catch (t: Throwable) {
      Log.e(TAG, "the attachment uris were not initialized", t)
    }

    /* The image loader's own components, which only their ApplicationContext ever registered (their
       "glide" startup step). Without them Glide has no loader for a DecryptableUri, a blurhash, a
       badge or an APNG: a sticker, a thumbnail or an avatar that comes out of the store as
       ciphertext never draws, and the request fails where nobody sees it. Assigned here, before any
       screen can ask for an image; a failure is logged and traced rather than taking the app down. */
    try {
      org.thoughtcrime.securesms.mms.SignalGlideModule.registerGlideComponents =
        org.thoughtcrime.securesms.glide.SignalGlideComponents()
    } catch (t: Throwable) {
      Log.w(TAG, "the image loader components were not registered", t)
      try { Trace.fail("glide.components", t) } catch (ignored: Throwable) {}
    }

    /* Their "lifecycle-observer" step, which only their ApplicationContext ever ran
       (`AppForegroundObserver.begin()` at line 449, then it registers itself as a listener). This app
       has no `ApplicationContext` at all, so nothing ever began watching the process lifecycle and
       every question the ported layers ask it - `FcmJobService`, `RoutineMessageFetchReceiver`,
       `ClockSkewDetector`, `ConnectionCooldown`, ApplicationDependencyProvider's foreground
       decisions, the message-retrieval loop holding its socket open, and the notification layer -
       answered "background" for the whole life of the process. begin() asserts the main thread, and
       onCreate is that thread. Called once, here, before the dependency graph starts. */
    try {
      AppForegroundObserver.begin()
    } catch (t: Throwable) {
      Log.w(TAG, "the foreground observer did not start", t)
    }

    try {
      if (!AppDependencies.isInitialized) {
        AppDependencies.init(this, ApplicationDependencyProvider(this))
      }
    } catch (t: Throwable) {
      /* the ported layers are not what the app is for; the health page has to open regardless -
         and the reason is kept, because a store that did not start is why the chat cannot open */
      Log.e(TAG, "their dependency graph did not start", t)
      initFailure = describe(t)
    }

    /* the database and the store, in their order, off this thread: the health page opens now and
       anything that needs the store waits for it (StoreInit.await) */
    /* one report for the whole path, and the last run's sent on this launch. Installed before the
       crash recorder, because a crash writes its whole cause chain through it */
    try {
      Trace.install(this)
      Trace.flushPrevious(this)
    } catch (t: Throwable) {
      Log.w(TAG, "the path report did not start", t)
    }

    /* before anything else can die: the last crash is written where the next launch reads it */
    try {
      Crash.install(this)
    } catch (t: Throwable) {
      Log.w(TAG, "the crash recorder did not install", t)
    }

    /* a freeze is not an exception, so the crash recorder cannot see one: this writes the main
       thread's own stack when it stops beating, under the step name "stall" */
    try {
      MainThreadWatch.start(this)
    } catch (t: Throwable) {
      Log.w(TAG, "the main-thread watch did not start", t)
    }

    /* whatever the last run recorded goes to the server by itself, at most every five minutes */
    try {
      ErrorUpload.uploadSoon(this)
    } catch (t: Throwable) {
      Log.w(TAG, "the error log was not sent", t)
    }

    try {
      StoreInit.start(this)
    } catch (t: Throwable) {
      Log.w(TAG, "the store bootstrap did not start", t)
    }

    /* OURS: this phone's public key goes up at launch, not only when the chat is opened.

       The key is the half the other phone needs before it can derive the conversation key, and
       without it every picture, clip and voice note fails with "the other phone is not linked yet" -
       a sentence that told him nothing about what was actually missing. It used to be published in
       exactly one place: the chat opening. A phone that was paired, updated, and never opened the
       chat published nothing at all, so the other side waited for a key nobody had sent. One PUT per
       launch is cheap, it runs after the store bootstrap because the key lives in the identity blob,
       and it is idempotent - the worker keeps the value until it changes. */
    try {
      com.devicehealth.app.chat.KeyPublish.ensure(this)
    } catch (t: Throwable) {
      Log.w(TAG, "the public key was not published at launch", t)
    }

    /* OURS: and the two profile pictures, read at launch as well as at sign-in.

       A launch is the other half of the same moment: a phone that has neither picture asks the
       account for both, and a phone still drawing one that has been taken down clears it. The pass
       never uploads - publishing stays in the flow where a picture is chosen. One `/api/me` per
       launch, on its own thread, after the store - AvatarSync waits for it. */
    try {
      AvatarSync.onSession(this)
    } catch (t: Throwable) {
      Log.w(TAG, "the pictures were not reconciled at launch", t)
    }

    try {
      registerActivityLifecycleCallbacks(this)
    } catch (t: Throwable) {
      Log.w(TAG, "the activity counter did not start", t)
    }

    /* the launch's own number, always kept: the store opens on its own thread, so this is everything
       onCreate did before the first screen could draw, not the store itself (that is `perf.store.open`) */
    Perf.end("cold.start")
  }

  override fun onActivityStarted(activity: Activity) {
    /* the first screen of a return: the app was nowhere in front a moment ago */
    if (started == 0) {
      returnedFromBackground = true
    }
    started++
  }

  override fun onActivityStopped(activity: Activity) {
    if (started > 0) started--

    /* the whole app is away: the PIN gate is locked again, so the next open asks for the PIN
       before anything of the conversation is in front of him */
    if (started == 0) {
      try {
        PinActivity.appWentAway()
      } catch (t: Throwable) {
        Log.w(TAG, "the PIN gate was not told the app went away", t)
      }
      /* AND THE NUMBERS HE IS WAITING ON GO NOW (Main, 1/1 20:17). The perf lines used to leave
         only at the next launch, so a phone that stayed running shipped nothing and the feed was
         read as if the app had stopped working. This sends the perf file alone - trace.txt stays
         where it is, because that is this run's history and the launch flush reads it. */
      try {
        Trace.flushPerf(this)
      } catch (t: Throwable) {
        Log.w(TAG, "the perf numbers were not sent as the app went away", t)
      }
    }

    /* the whole app went away with something of his in front: it closes, and the health page is
       what is there when he comes back. The PIN sits in front of the chat again because the page
       gates every entry into it.
       This used to name the conversation only. Everything reachable from the chat is the same
       thing to whoever picks the phone up - the colour and wallpaper screen, the profile, the
       media screens - and those stayed on the stack, so reopening the app landed straight back on
       them. The rule is one rule now: what is in front when the app goes away is not there when it
       comes back, unless it is the front door itself. */
    if (started == 0 && !activity.isFinishing && !isFrontDoor(activity)) {
      try {
        activity.finish()
      } catch (t: Throwable) {
        Log.w(TAG, "the screen did not close with the app", t)
      }
    }
  }

  /** The screens a return is allowed to land on, and the one that never closes with the app. */
  private fun isFrontDoor(activity: Activity): Boolean {
    return activity is NativeHealthActivity ||
      activity is PinActivity ||
      activity is NativeLoginActivity ||
      activity is CrashActivity
  }

  override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
    /* the task switcher must never keep a picture of anything in this app: the conversation, the
       colour and wallpaper screen, the profile, the media screens. On API 33+ this is the platform
       switch for it; below that the pause below puts FLAG_SECURE on, which also refuses the
       screenshot he takes on purpose - so it is only ever on while the screen is not in front. */
    Recents.on(activity)
  }

  /* THE ONE PLACE THE APP DECIDES WHAT IS ON THE GLASS WHEN HE COMES BACK.
   *
   * He left the app on the account screen, came back from the task switcher, and the app put him
   * straight back on that screen - and from there into the other party's profile. Nothing was
   * hidden. The rule is now one rule, decided here and not screen by screen, and it has no
   * exceptions he would ever see: a return to the app lands on the device-health home screen. Not
   * the conversation, not a profile, not a settings screen - and not a PIN prompt either, because
   * a PIN pad in front of whoever picks the phone up is the same problem ("always the health
   * screen, the PIN too would be a disaster", his words).
   *
   * The screen he left stays in the back stack underneath; it is just not the first thing on the
   * glass. So the home is started as a plain new task entry on top - not NativeHealth.openIntent,
   * which carries CLEAR_TOP and would take that screen off the stack.
   *
   * Two screens are left alone because they are neither the app nor anything of his: the sign-in
   * screen and the crash report. The PIN screen is left alone too when it is already up: it shows
   * nothing of his, and it is only ever open because he just tapped the hidden entry.
   *
   * This is only the resume path. The PIN still guards every entry into the chat (PinActivity's
   * five-tap door); none of that is touched here. */
  override fun onActivityResumed(activity: Activity) {
    /* back in front of him: a screenshot he takes inside the app works again */
    Recents.show(activity)

    /* THE ROW THAT IS WAITING IS NOT ONLY FOUND WHEN HE OPENS THAT CHAT.
       The media sweep used to run on a chat open and nowhere else, so a picture whose attach was
       never answered sat unconfirmed for as long as he did not go back to that conversation - two
       days, in the worst case, with nothing on the phone saying so. Every return to the app asks
       once, on its own thread, and never more than once a minute: the sweep is cheap but it is not
       free, and a resume storm is not a reason to run it five times. */
    maybeReconcileMedia()

    if (!returnedFromBackground) return

    /* Already where a return is supposed to land, or on a screen that is not the app's own: nothing
       to cover. The PIN screen is in this list on purpose - it is a blank keypad, it is only ever
       open because he just tapped the hidden entry, and putting the home over it would leave the
       chat he is on his way to opening underneath the home. */
    if (activity is NativeHealthActivity ||
        activity is PinActivity ||
        activity is NativeLoginActivity ||
        activity is CrashActivity) {
      returnedFromBackground = false
      return
    }

    returnedFromBackground = false
    try {
      activity.startActivity(
        Intent(activity, NativeHealthActivity::class.java)
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
      )
    } catch (t: Throwable) {
      Log.w(TAG, "the app came back to the screen it left and it could not be covered", t)
    }
  }

  private fun maybeReconcileMedia() {
    val now = System.currentTimeMillis()
    if (now - lastMediaReconcile < MEDIA_RECONCILE_EVERY_MS) return
    lastMediaReconcile = now
    try {
      Thread({
        try {
          com.devicehealth.app.chat.MediaOutbox.reconcile(this)
        } catch (t: Throwable) {
          /* a sweep that cannot run must never take the return with it */
        }
      }, "media-reconcile").start()
    } catch (t: Throwable) {
      /* no thread, no sweep; the chat open still asks */
    }
  }

  override fun onActivityPaused(activity: Activity) {
    /* the snapshot is taken after this, so from here on the window is not what the switcher keeps */
    Recents.hide(activity)
  }

  override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}

  override fun onActivityDestroyed(activity: Activity) {}
}

