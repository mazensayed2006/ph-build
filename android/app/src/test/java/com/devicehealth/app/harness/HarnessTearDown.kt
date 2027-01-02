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

  override fun apply(base: Statement, description: Description): Statement =
    object : Statement() {
      override fun evaluate() {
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
        } catch (ignored: Throwable) {
        }
        try {
          base.evaluate()
        } finally {
          threads(description)
          try {
            HarnessStore.close()
          } catch (ignored: Throwable) {
          }
          sweep(description)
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
    } catch (ignored: Throwable) {
    }
    if (live.isNotEmpty()) {
      println("HARNESS_THREADS " + description.methodName + " -> " + live.sorted().take(25).joinToString(" | "))
    }
  }

  private fun sweep(description: Description) {
    val dataDir: File? = try {
      RuntimeEnvironment.getApplication().filesDir?.parentFile
    } catch (t: Throwable) {
      null
    }
    val dir = dataDir ?: return
    if (!dir.exists()) return
    val left = ArrayList<String>()
    try {
      dir.walkTopDown().forEach { f -> if (f.isFile) left.add(f.name) }
    } catch (ignored: Throwable) {
    }
    if (left.isNotEmpty()) {
      println("HARNESS_LEFT_BEHIND " + description.methodName + " -> " + left.take(12).joinToString(","))
    }
    /* NOT DELETED, AND THAT IS THE FIX. The first version of this rule deleted the leftovers, and the
       next run died with `java.nio.file.NoSuchFileException: /tmp/robolectric-MediaTransferStateTest_...
       /com.devicehealth.app-dataDir` (run 52768310129): Robolectric's own teardown walks that directory
       and does not expect a test to have emptied it underneath it. The crash the rule exists for was an
       open database, and closing the store is what fixed it - the listing is the evidence for the next
       one. A rule that removes files to stop a complaint about files is the same mistake as a sleep. */
  }
}
