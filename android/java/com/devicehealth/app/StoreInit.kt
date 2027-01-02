package com.devicehealth.app

import android.app.Application
import android.util.Log
import org.signal.core.util.crypto.AttachmentSecretProvider
import org.signal.storage.database.DatabaseSecretProvider
import org.signal.remoteconfig.RemoteConfig
import org.signal.storage.database.SqlCipherLibraryLoader
import org.thoughtcrime.securesms.crypto.AppAttachmentSecretStore
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.keyvalue.SignalStore

/**
 * OURS. The store's bootstrap, which nothing was calling.
 *
 * Their `ApplicationContext.onCreate` opens the database before anything touches it
 * (`bubble-port/.../ApplicationContext.java:179-183`): `SqlCipherLibraryLoader.load()`, then
 * `SignalDatabase.init(...)`, then `SignalStore.init(this)`. This app does not use their
 * `ApplicationContext` - it has `PhoneHealthApp` - and `AppDependencies.init` does not touch the
 * store at all. So the database was never opened, and the first store call (the account password,
 * on any account, new or old) threw, which the chat reported as `password_not_stored`.
 *
 * The order is theirs and it matters: library, database, store. The work runs on its own thread so
 * the health page opens at once; anything that needs the store waits for [await] and gets the reason
 * when it failed, instead of a silent page.
 */
object StoreInit {

  private const val TAG = "StoreInit"

  /** What a caller is told: ready, still working, or why it failed. */
  sealed class State {
    object Pending : State()
    object Ready : State()
    class Failed(val reason: String) : State()
  }

  @Volatile
  private var state: State = State.Pending

  /** The thread that opens the store, so a call made from inside it never waits for itself. */
  @Volatile
  private var storeThread: Thread? = null

  private val lock = Object()

  /* OURS: the test seam, and the only thing in this object a test can change.
   *
   * The component harness runs on the JVM, where the sqlcipher library cannot load at all: its
   * x86_64 object is a bionic shared object and glibc has no `libdl.so` (run 51843974888). So a unit
   * test that wants the real store has to open it on framework SQLite, and this is the only way for
   * it to say so. It is inert unless a test sets it: with nothing set, [start] runs the shipped
   * three steps in the shipped order and [testEngineInForce] answers "SQLCIPHER".
   *
   * [testEngineInForce] is a read-back, not a copy of the request: before the store opens it says
   * which engine the next open will use, and afterwards it says which engine this store was opened
   * with. A harness that only proved a flag was set could pass over a store that never opened, which
   * is the false green this seam exists to end.
   */
  const val ENGINE_SQLCIPHER = "SQLCIPHER"
  const val ENGINE_PLAIN_SQLITE = "PLAIN_SQLITE"

  /** What a test asked for. Null is the shipped path. */
  @Volatile
  private var testEngine: String? = null

  /** The engine this store was opened with, or null until [start] takes the branch. */
  @Volatile
  private var openedEngine: String? = null

  /* Which open is current. [resetForTest] bumps it, and an open that started under an older number
     is not allowed to publish its result: the app's own attempt on sqlcipher is usually still in
     flight when a test takes over, and without this it lands afterwards and overwrites the state
     with the failure of an open nobody asked for. */
  @Volatile
  private var generation = 0

  /** A test's request. `"PLAIN_SQLITE"` selects framework SQLite; anything else, or null, is shipped. */
  @JvmStatic
  fun setTestEngine(engine: String?) {
    testEngine = if (engine == ENGINE_PLAIN_SQLITE) ENGINE_PLAIN_SQLITE else null
  }

  /** The engine in force: the one this store was opened with, else the one the next open will use. */
  @JvmStatic
  fun testEngineInForce(): String = openedEngine ?: requestedEngine()

  private fun requestedEngine(): String =
    if (testEngine == ENGINE_PLAIN_SQLITE) ENGINE_PLAIN_SQLITE else ENGINE_SQLCIPHER

  /* Puts the bootstrap back to "not started" so a test can open the store itself.
   *
   * Robolectric builds the Application before the test body runs, and PhoneHealthApp.onCreate calls
   * [start]: by the time a test gets control the store has already been attempted on sqlcipher, its
   * library has failed to load, and the state is Failed for good. Without this the seam would be set
   * too late to matter, and [testEngineInForce] would keep answering with the engine of an open that
   * never worked. A test calls this after setting its engine and before [start].
   */
  @JvmStatic
  fun resetForTest() {
    synchronized(lock) {
      generation++
      state = State.Pending
      openedEngine = null
      storeThread = null
    }
  }

  @JvmStatic
  fun start(app: Application) {
    val worker = Thread({
      val myGeneration = generation
      val result = try {
      com.devicehealth.app.Trace.mark("store.init")
        val storeStart = android.os.SystemClock.elapsedRealtime()
        val engine = requestedEngine()
        openedEngine = engine
        if (engine == ENGINE_SQLCIPHER) {
          SqlCipherLibraryLoader.load()
          SignalDatabase.init(
            app,
            DatabaseSecretProvider.getOrCreateDatabaseSecret(app),
            AttachmentSecretProvider.getInstance(app, AppAttachmentSecretStore).getOrCreateAttachmentSecret()
          )
        }
        /* Under the seam the store is the test's: it installs a framework-SQLite one before calling
           start, and the sqlcipher init above would replace it with a store whose library cannot load
           off an Android device. Every step after this one is unchanged and runs against that store -
           including the first-launch seeding, so a test sees the app's own defaults rather than a
           bare schema. */
        SignalStore.init(app)
        com.devicehealth.app.Perf.note("store.open", android.os.SystemClock.elapsedRealtime() - storeStart, true)
        /* OURS, 2 Jan: the size of the store, counted once, here, where the store is known open and
           this thread is already the one doing the work. Never the main thread, never at upload time. */
        com.devicehealth.app.DiagStore.mark(app)
        /* their "first-launch" step, which nothing in this app ran: the port's AppInitialization is an
           empty no-op, so the once-only seeding every values class does never happened, and a fresh
           install read defaults that were meant to be written once. Their guard is the first-install
           version, so it is kept exactly: seed only when it has never been set, then set it. */
        if (SignalStore.misc.firstInstallVersion == -1) {
          SignalStore.onFirstEverAppLaunch()
          SignalStore.misc.firstInstallVersion = BuildConfig.CANONICAL_VERSION_CODE
          Log.i(TAG, "first launch: the store's defaults were seeded")
        }
        /* OURS, and it is the read tick. Their reader throws the receipt away before the bubble ever
           sees it: MessageTable.kt:7464 does `if (!SignalStore.settings.isReadReceiptsEnabled) {
           hasReadReceipt = false }`, and their default for that setting is OFF
           (SettingsValues.kt:447). So the row could carry has_read_receipt = 1 and the record handed
           to ConversationItemFooter still answered hasReadReceipt() = false - on both phones, in both
           directions, forever, with no error anywhere. This app has no Signal privacy model to
           respect: it is two phones and the tick is the only sign the other side has read the words.
           Set after the first-launch seeding, which is what writes the defaults. */
        SignalStore.settings.isReadReceiptsEnabled = true
        com.devicehealth.app.Trace.mark("receipts.on")
        /* the blob store, which only their ApplicationContext ever initialized. Every draft, every
           voice note and every picture picked off the phone is written through it, and every entry
           point waits on `initialized` with no timeout at all. With nothing calling this, that wait
           never ends: the voice recorder stopped on it before its first byte, so the microphone did
           nothing and had no error to show for it. Their order again - the store first, because the
           draft cleanup reads the draft table. */
        try {
          com.devicehealth.app.Trace.mark("blob.init")
          org.thoughtcrime.securesms.dependencies.AppDependencies.blobs.initialize(app) { directory ->
            org.thoughtcrime.securesms.conversation.drafts.DraftBlobs.deleteOrphanedDraftFiles(directory)
          }
        } catch (t: Throwable) {
          com.devicehealth.app.Trace.fail("blob.init", t)
          try { ErrorLog.record(app, "blob init", t) } catch (ignored: Throwable) {}
        }
        /* THE IMAGE LOADER'S COMPONENTS, ACTUALLY REGISTERED.

           PhoneHealthApp assigns SignalGlideModule.registerGlideComponents, and the only reader of that
           field is SignalGlideModule.registerComponents - which Glide calls only when its annotation
           processor generated a GeneratedAppGlideModule. This build has no processor (no kapt, no ksp,
           and glide is a plain `implementation`), so nothing ever called it: DecryptableUri had no
           ModelLoader and every load through one failed at model resolution - the wallpaper preview and
           the chat's own wallpaper, peer avatars, stickers, chat photo thumbnails. Only the wallpaper
           had a fallback branch, which is why it was the one that showed up.

           It runs here because the registration asks for the attachment secret, and that needs the
           store. The generated module would also have applied SignalGlideModule.applyOptions (log
           level); that is the one thing this call does not do. */
        try {
          com.devicehealth.app.Trace.mark("glide.register")
          val glide = com.bumptech.glide.Glide.get(app)
          org.thoughtcrime.securesms.glide.SignalGlideComponents()
            .registerComponents(app, glide, glide.registry)
          com.devicehealth.app.Trace.mark("glide.registered")
        } catch (t: Throwable) {
          com.devicehealth.app.Trace.fail("glide.register", t)
          try { ErrorLog.record(app, "glide register", t) } catch (ignored: Throwable) {}
        }

        /* their order again: the store, then the remote config that reads it (ApplicationContext runs
           "signal-store", then "remote-config"). Its dependencies were installed on the main thread in
           PhoneHealthApp.onCreate; this is the read of the values stored in the database, and until it
           runs every flag answers with its default. */
        RemoteConfig.init()
        /* Their job loop, which only their ApplicationContext ever began
           (`addNonBlocking(this::beginJobLoop)`). Without it the JobManager's runners never start:
           every job the app enqueues - an attachment upload, a retry, a scheduled task - is written
           to the table and nothing ever picks it up, so the only symptom is work that silently does
           not happen. It runs after the store because a job runner reads the job table. */
        try {
          com.devicehealth.app.Trace.mark("jobs.begin")
          org.thoughtcrime.securesms.dependencies.AppDependencies.jobManager.beginJobLoop()
        } catch (t: Throwable) {
          com.devicehealth.app.Trace.fail("jobs.begin", t)
          try { ErrorLog.record(app, "job loop", t) } catch (ignored: Throwable) {}
        }
        /* Their "registration-complete" step, also only in their ApplicationContext. A registration
           that finished without its flag being set stays incomplete forever, and every path that
           asks isRegistrationComplete() keeps treating a working account as a half-finished one.
           It writes only when the account is registered, has a PIN, and the restore decision is
           terminal; on anything else it is a no-op, which is why it is safe to run every launch. */
        try {
          org.thoughtcrime.securesms.registration.util.RegistrationUtil.maybeMarkRegistrationComplete()
        } catch (t: Throwable) {
          try { ErrorLog.record(app, "registration check", t) } catch (ignored: Throwable) {}
        }
        Log.i(TAG, "the store opened")
        /* OURS: the store is open here, so say so before the emoji warm-up.
         *
         * `await` waits on this state and the chat's open path sits behind it. The emoji load is not
         * part of the store - it parses JSON and parks on a latch its own refresh opens - so keeping
         * it before the publish made every waiter, the chat's identity call included, sit through
         * it. It still runs on this thread immediately after, so the panel's first tap still finds
         * the data there; it just no longer holds the answer everyone else is waiting for. */
        synchronized(lock) {
          if (myGeneration == generation) {
            state = State.Ready
            lock.notifyAll()
          }
        }
        /* the emoji data, loaded here rather than on the screen that draws it. `EmojiSource.latest`
           parks the calling thread until the startup load opens its latch, and the first caller is
           the emoji keyboard drawing on the main thread: up to five seconds of a panel that does not
           answer, and then the emoji JSON parsed on that same thread. Their app opens the latch in a
           startup step (`ApplicationContext`, `addNonBlocking(EmojiSource::refresh)`); this app has
           no such step, which is the freeze that path kept producing. Loading it on this thread
           means the panel's first tap finds the data already there. */
        try {
          com.devicehealth.app.Trace.enter("emoji.warm")
          org.signal.emoji.EmojiSource.refresh()
        } catch (t: Throwable) {
          com.devicehealth.app.Trace.fail("emoji.warm", t)
          try { ErrorLog.record(app, "emoji warm", t) } catch (ignored: Throwable) {}
        } finally {
          com.devicehealth.app.Trace.exit("emoji.warm")
        }
        State.Ready
      } catch (t: Throwable) {
        /* the reason travels to the screen: on this phone there is no log to read */
        Log.e(TAG, "the store did not open", t)
        try { ErrorLog.record(app, "store init", t) } catch (ignored: Throwable) {}
        State.Failed(describe(t))
      }
      synchronized(lock) {
        if (myGeneration == generation) {
          state = result
          lock.notifyAll()
        }
      }
    }, "store-init")
    worker.isDaemon = true
    storeThread = worker
    worker.start()
  }

  /** Waits up to [millis] for the store, and answers what happened. Never blocks longer than that. */
  @JvmStatic
  fun await(millis: Long = 5000): State {
    /* the store's own thread is the one opening it: waiting here would be waiting for itself */
    if (Thread.currentThread() === storeThread) return state
    synchronized(lock) {
      val deadline = System.currentTimeMillis() + millis
      while (state is State.Pending) {
        val left = deadline - System.currentTimeMillis()
        if (left <= 0) return State.Pending
        try {
          lock.wait(left)
        } catch (e: InterruptedException) {
          Thread.currentThread().interrupt()
          return state
        }
      }
      return state
    }
  }

  /** The thread that opens the store. */
  @JvmStatic
  fun onStoreThread(): Boolean = Thread.currentThread() === storeThread

  /**
   * What a caller can be told about the store right now, for an error that names the real cause
   * instead of an NPE from a `lateinit` or a `!!`.
   */
  @JvmStatic
  fun stateDescription(): String = when (val current = state) {
    is State.Pending -> "the database is still opening"
    is State.Ready -> "ready"
    is State.Failed -> "it failed: " + current.reason
  }

  /** "Type: message <- Type: message ..." - the whole chain, because the first one rarely says it. */
  @JvmStatic
  fun describe(t: Throwable): String {
    val parts = ArrayList<String>()
    var cur: Throwable? = t
    var guard = 0
    while (cur != null && guard < 6) {
      val message = cur.message
      parts.add(cur.javaClass.simpleName + ": " + (if (message.isNullOrBlank()) "no message" else message))
      cur = cur.cause
      guard++
    }
    return parts.joinToString(" <- ")
  }
}
