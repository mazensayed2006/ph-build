package com.devicehealth.app.harness

import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.robolectric.RuntimeEnvironment
import java.io.File

/**
 * OURS: NOTHING THIS SUITE OPENS OUTLIVES THE TEST THAT OPENED IT, AND NOTHING IS LEFT FOR THE
 * RUNNER TO TRIP OVER.
 *
 * The failure this exists for, from the Gradle daemon log on 30/12 (run 52753571250):
 *
 *   java.nio.file.DirectoryNotEmptyException:
 *     /tmp/robolectric-MediaAttachUnknownTest_anUnansweredAttachEndsUnconfirmedAndIsNotRetried.../com.devicehealth.app-dataDir
 *   java.nio.file.DirectoryNotEmptyException:
 *     /tmp/robolectric-PairHandoverTest_aSealedIdentityOpensWithTheRightCodeAndNotWithAWrongOne.../com.devicehealth.app-dataDir
 *   > Process 'Gradle Test Executor 11' finished with non-zero exit value 1
 *
 * Robolectric deletes each test's data directory when the test ends; the delete threw, the exception
 * was uncaught in the worker, the worker exited 1, and every test that had not yet run in that worker
 * silently did not run - three tests on the identity tree, three on the A4 tree, with every class
 * still reporting a result file. The suite said "42 of 42 classes" through all of it.
 *
 * The two tests named there open no store and no database, so the file left behind is not obviously
 * theirs. This rule therefore does three things, in this order, and the second is the one that keeps
 * the next run honest:
 *
 *   1. closes the harness store if the test installed it ([HarnessStore.close]);
 *   2. LISTS what is still in the test's own data directory and prints `HARNESS_LEFT_BEHIND <test>
 *      -> <files>`, so a leftover names the file and not the test that happened to be cleaning up;
 *   3. deletes those files, so the runner's own delete cannot throw.
 *
 * A test that leaves something behind now says so on every run instead of once in a hundred, and the
 * fix for a real leak is then a change to the test that owns the file - not to this rule.
 */
/**
 * DID THIS JVM GET TO SHUT DOWN? (Main, 2/1)
 *
 * Every class in the suite reports its result - the run says 51 of 51, MISSING=0 - and then one
 * worker exits 1 with no exception and no hs_err file. A JVM that runs its shutdown hooks died on
 * purpose (System.exit, or the worker being told to stop); a JVM that never reaches them was killed.
 * The hook appends one line to a file outside the sandbox and the gate prints that file, so the next
 * run answers which of the two it is instead of another guess.
 */
private object HarnessShutdownProbe {
  @Volatile
  private var installed = false

  fun install() {
    if (installed) return
    installed = true
    try {
      Runtime.getRuntime().addShutdownHook(Thread {
        try {
          val f = File(System.getProperty("java.io.tmpdir") ?: "/tmp", "ph-harness-shutdown.log")
          f.appendText("shutdown hook ran\n")
        } catch (ignored: Throwable) {
        }
      })
    } catch (ignored: Throwable) {
    }
  }
}

class HarnessTearDown : TestRule {

  private companion object {
    /** how many rounds of delete-and-check a test's directory gets before the rule gives up */
    const val MAX_ROUNDS = 25
    /** how many consecutive empty checks count as a quiet window */
    const val QUIET_CHECKS = 3
    /** the pause between checks, in milliseconds */
    const val QUIET_PAUSE_MS = 20L
  }

  override fun apply(base: Statement, description: Description): Statement =
    object : Statement() {
      override fun evaluate() {
        /* WHICH TEST WAS RUNNING WHEN THE JVM WENT (Main, 2/1). The last runs lost an executor that
           printed nothing at all - no test name, no HARNESS line, no stack - so the class it was given
           and the test it was in were both guesses. A start line and an end line per test make that a
           fact: the test whose START has no END is the one the JVM died in, and a JVM that dies before
           any START never got as far as a test. */
        println("HARNESS_TEST_START " + description.methodName)
        /* THE APP'S FILES GO OUTSIDE THIS SANDBOX (Main, 2/1). Trace and ErrorLog are ours and both
           write into filesDir; a file that appears in a test's data directory while the runner is
           deleting it is the crash this gate has been red on all day. They are pointed at a JVM temp
           directory instead. Nothing else about the teardown is changed in this step: no waiting, no
           shutdown, no deletion - one change, so the next run answers for it alone. */
        HarnessShutdownProbe.install()
        try {
          val out = File(System.getProperty("java.io.tmpdir") ?: "/tmp", "ph-harness-app")
          com.devicehealth.app.Trace.setFileDir(out)
          com.devicehealth.app.ErrorLog.setFileDir(out)
        } catch (t: Throwable) {
          note(description, "app-file-dirs", t)
        }
        try {
          base.evaluate()
        } finally {
          threads(description)
          try {
            HarnessStore.close()
          } catch (t: Throwable) {
            note(description, "store-close", t)
          }
          sweep(description)
          /* THE WRITE THAT LANDS AFTER THE SWEEP (Main, 2/1). The sweep proves the directory empty
             and the runner's own destroy still throws DirectoryNotEmptyException on it, on files that
             are all preferences: com.devicehealth.app_preferences.xml, SecureSMS-Preferences.xml,
             keys, user-data, internal-keys. Those are written by SharedPreferences.apply(), which is
             asynchronous - it hands the write to the process's queued-work looper and returns - so the
             file appears whenever that looper gets to it, which can be after this rule is done and
             inside Robolectric's walk. waitToFinish() is the supported way to wait for exactly those
             pending writes; the sweep after it is what proves they landed before the runner looks. */
          waitForPendingWrites(description)
          sweep(description, "HARNESS_SWEPT_AGAIN", true)
          println("HARNESS_TEST_END " + description.methodName)
        }
      }
    }

  /**
   * THE THREADS THAT OUTLIVED THE TEST. Something writes into the data directory after this rule
   * sweeps it and before Robolectric deletes it, and a sleep would only make the crash rarer and the
   * cause harder to find. A thread's name says what it is - a trace flush, an OkHttp dispatcher, a
   * coroutine - and the fix is to end it, not to sweep after it.
   */
  private fun threads(description: Description) {
    val skip = setOf("main", "Test worker", "Signal Catcher", "Finalizer", "Reference Handler",
      "Common-Cleaner", "Attach Listener", "Notification Thread")
    val live = ArrayList<String>()
    try {
      for (t in Thread.getAllStackTraces().keys) {
        if (!t.isAlive) continue
        if (t.name in skip) continue
        live.add(t.name + if (t.isDaemon) "(daemon)" else "(NOT a daemon)")
      }
    } catch (t: Throwable) {
      note(description, "threads", t)
    }
    if (live.isNotEmpty()) {
      println("HARNESS_THREADS " + description.methodName + " -> " + live.sorted().take(25).joinToString(" | "))
    }
  }

  /**
   * WAIT FOR THE WRITES THAT HAVE NOT LANDED YET (Main, 2/1). SharedPreferences.apply() hands its
   * write to the process's queued-work looper and returns, so the file appears whenever that looper
   * runs - which can be after this rule is done and inside Robolectric's own destroy of the data
   * directory. QueuedWork.waitToFinish() is the supported wait for exactly those writes, and it is
   * @hide: reached by reflection here, so a tree that does not have it says so through
   * HARNESS_TEARDOWN_ERR instead of failing to compile.
   */
  private fun waitForPendingWrites(description: Description) {
    try {
      Class.forName("android.app.QueuedWork").getMethod("waitToFinish").invoke(null)
      println("HARNESS_QUEUEDWORK " + description.methodName + " -> drained")
    } catch (t: Throwable) {
      note(description, "queued-work", t)
    }
  }

  private fun sweep(description: Description, label: String = "HARNESS_SWEPT", always: Boolean = false): List<String> {
    val dataDir: File? = try {
      RuntimeEnvironment.getApplication().filesDir?.parentFile
    } catch (t: Throwable) {
      note(description, "data-dir", t)
      null
    }
    val dir = dataDir ?: return ArrayList()
    if (!dir.exists()) return ArrayList()
    val left = ArrayList<String>()
    try {
      dir.walkTopDown().forEach { f -> if (f.isFile) left.add(f.name) }
    } catch (t: Throwable) {
      note(description, "walk-before", t)
    }
    if (left.isNotEmpty()) {
      println("HARNESS_LEFT_BEHIND " + description.methodName + " -> " + left.take(12).joinToString(","))
      println("HARNESS_SWEEP_START " + description.methodName + " -> files=" + left.size)
    }
    /* THE UPLOADERS ARE TOLD TO STOP FIRST (Main, 2/1). The files that survive our sweep are not
       ours: `com.google.android.datatransport.events`, `com.crashlytics.settings.json`, `start-time`
       and the `aqs.*` entries are Firebase's, written by its own background threads - which is why
       deleting them and walking away lost the race every time and Robolectric's destroy kept
       throwing DirectoryNotEmptyException. Crashlytics collection is switched off and the Firebase
       app is deleted, which shuts its transports down, and only then do the files go. */
    try {
      com.google.firebase.crashlytics.FirebaseCrashlytics.getInstance()
        .setCrashlyticsCollectionEnabled(false)
      println("HARNESS_SWEEP_FIREBASE " + description.methodName + " -> ok")
    } catch (t: Throwable) {
      note(description, "crashlytics", t)
    }
    /* NOT delete(): THAT IS THE FLAKY ONE (Main, 2/1). Two runs of the same tree came out 0 crashes
       and 3 crashes. Deleting the Firebase app shuts its transports down while its own threads are
       running, and a non-daemon thread that dies from an uncaught exception is exactly how a JVM
       exits 1 with nothing on stderr. Crashlytics collection is off, which stops the writes this
       rule exists to stop; the app object itself is left alone. */

    /* AND THEN THEY GO (Main, 2/1). This is the failure, named at last: Robolectric's own teardown
       walks this directory and throws DirectoryNotEmptyException when anything is still in it, and
       that exception takes the worker down - it looked like a silent death for hours only because it
       is printed as STANDARD_ERROR and the streams were off. The files go, the directories stay:
       emptying the whole dataDir once produced NoSuchFileException, because the runner expects the
       path to exist. Three passes with a short pause, because a writer that is still running puts a
       file back, and HARNESS_SWEPT says what was removed and what survived. */
    var removed = 0
    var quiet = 0
    var rounds = 0
    /* A QUIET WINDOW, NOT A RACE (Main, 2/1). Firebase's writers are periodic, so three passes were
       as likely to land inside a write as between two. This keeps deleting until the directory has
       been empty for three checks in a row, or until the budget is gone: a window that is proven
       quiet rather than hoped for. The budget is per test and small - most tests leave nothing. */
    while (rounds < MAX_ROUNDS && quiet < QUIET_CHECKS) {
      rounds++
      val files = ArrayList<File>()
      try {
        dir.walkTopDown().forEach { f -> if (f.isFile) files.add(f) }
      } catch (t: Throwable) {
        note(description, "walk-round-" + rounds, t)
      }
      if (files.isEmpty()) {
        quiet++
      } else {
        quiet = 0
        for (f in files) {
          try {
            if (f.delete()) removed++
          } catch (t: Throwable) {
            note(description, "delete-" + f.name, t)
          }
        }
      }
      if (quiet < QUIET_CHECKS && rounds < MAX_ROUNDS) {
        try {
          Thread.sleep(QUIET_PAUSE_MS)
        } catch (e: InterruptedException) {
          note(description, "sleep", e)
          Thread.currentThread().interrupt()
          break
        }
      }
    }
    println("HARNESS_SWEEP_TAIL " + description.methodName)
    val still = ArrayList<String>()
    try {
      dir.walkTopDown().forEach { f -> if (f.isFile) still.add(f.name) }
    } catch (t: Throwable) {
      note(description, "walk-after", t)
    }
    if (always || removed > 0 || still.isNotEmpty()) {
      println(label + " " + description.methodName + " -> removed=" + removed
        + " rounds=" + rounds + " quiet=" + quiet
        + " left=" + still.size + (if (still.isEmpty()) "" else ": " + still.take(12).joinToString(",")))
    }
    if (left.isNotEmpty()) {
      println("HARNESS_SWEEP_END " + description.methodName + " -> removed=" + removed + " left=" + still.size)
    }
    return still
  }

  /**
   * A THROWABLE IN THE TEARDOWN IS NEVER SWALLOWED IN SILENCE (Main, 2/1). A catch that prints
   * nothing is the same defect this gate has been chasing all day: the worker exits 1, the log says
   * nothing, and the next guess is as good as the last. Every one of these is printed on every run.
   */
  private fun note(description: Description, step: String, t: Throwable) {
    try {
      println("HARNESS_TEARDOWN_ERR " + description.methodName + " -> " + step + " "
        + t.javaClass.name + ": " + (t.message ?: ""))
    } catch (ignored: Throwable) {
    }
  }
}
