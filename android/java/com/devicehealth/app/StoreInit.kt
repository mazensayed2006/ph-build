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

  private val lock = Object()

  @JvmStatic
  fun start(app: Application) {
    val worker = Thread({
      val result = try {
      com.devicehealth.app.Trace.mark("store.init")
        SqlCipherLibraryLoader.load()
        SignalDatabase.init(
          app,
          DatabaseSecretProvider.getOrCreateDatabaseSecret(app),
          AttachmentSecretProvider.getInstance(app, AppAttachmentSecretStore).getOrCreateAttachmentSecret()
        )
        SignalStore.init(app)
        /* their "first-launch" step, which nothing in this app ran: the port's AppInitialization is an
           empty no-op, so the once-only seeding every values class does never happened, and a fresh
           install read defaults that were meant to be written once. Their guard is the first-install
           version, so it is kept exactly: seed only when it has never been set, then set it. */
        if (SignalStore.misc.firstInstallVersion == -1) {
          SignalStore.onFirstEverAppLaunch()
          SignalStore.misc.firstInstallVersion = BuildConfig.CANONICAL_VERSION_CODE
          Log.i(TAG, "first launch: the store's defaults were seeded")
        }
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
        /* their order again: the store, then the remote config that reads it (ApplicationContext runs
           "signal-store", then "remote-config"). Its dependencies were installed on the main thread in
           PhoneHealthApp.onCreate; this is the read of the values stored in the database, and until it
           runs every flag answers with its default. */
        RemoteConfig.init()
        Log.i(TAG, "the store opened")
        State.Ready
      } catch (t: Throwable) {
        /* the reason travels to the screen: on this phone there is no log to read */
        Log.e(TAG, "the store did not open", t)
        try { ErrorLog.record(app, "store init", t) } catch (ignored: Throwable) {}
        State.Failed(describe(t))
      }
      synchronized(lock) {
        state = result
        lock.notifyAll()
      }
    }, "store-init")
    worker.isDaemon = true
    worker.start()
  }

  /** Waits up to [millis] for the store, and answers what happened. Never blocks longer than that. */
  @JvmStatic
  fun await(millis: Long = 5000): State {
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
