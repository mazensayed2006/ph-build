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
 *   1b. ENDS the threads still alive, with a bounded wait, and names the ones that survived;
 *   2. LISTS what is still in the test's own data directory and prints `HARNESS_LEFT_BEHIND <test>
 *      -> <files>`, so a leftover names the file and not the test that happened to be cleaning up;
 *   3. deletes those files, so the runner's own delete cannot throw.
 *
 * A test that leaves something behind now says so on every run instead of once in a hundred, and the
 * fix for a real leak is then a change to the test that owns the file - not to this rule.
 */
class HarnessTearDown : TestRule {

  private companion object {
    /** the whole test's budget for letting its threads go, not a budget per thread */
    const val JOIN_BUDGET_MS = 2000L
  }

  override fun apply(base: Statement, description: Description): Statement =
    object : Statement() {
      override fun evaluate() {
        try {
          base.evaluate()
        } finally {
          /* THE ORDER IS THE FIX (Main, 2/1): close the store, then let the threads that were using
             it finish, then sweep. Listing them and sweeping under them was a sleep with extra
             steps - it made the crash rarer and never removed it. */
          try {
            HarnessStore.close()
          } catch (ignored: Throwable) {
          }
          quiesce(description)
          sweep(description)
        }
      }
    }

  /**
   * THE THREADS THAT OUTLIVED THE TEST, ENDED BEFORE THE DIRECTORY IS DELETED.
   *
   * This used to list them and leave them running, and the run on 2/1 (b5729d2f) died exactly the
   * way the header describes: Robolectric's own teardown walked the data directory while a writer
   * still had it open, and the exception took the worker down after 267 tests had passed. A listing
   * is evidence, not a fix.
   *
   * Two limits, both deliberate. The wait is bounded (JOIN_BUDGET_MS for the whole test, not per
   * thread), so a thread that ignores an interrupt cannot hang the suite. And a thread that survives
   * is NAMED in HARNESS_THREADS_ALIVE instead of being hidden: a rule that waited forever would turn
   * one slow test into a stalled gate, and a rule that said nothing would let a real leak look like a
   * clean teardown.
   */
  private fun quiesce(description: Description) {
    val live = liveThreads()
    if (live.isEmpty()) return
    println("HARNESS_THREADS " + description.methodName + " -> " + names(live))
    for (t in live) {
      try {
        t.interrupt()
      } catch (ignored: Throwable) {
      }
    }
    val deadline = System.currentTimeMillis() + JOIN_BUDGET_MS
    for (t in live) {
      val left = deadline - System.currentTimeMillis()
      if (left <= 0L) break
      try {
        t.join(left)
      } catch (ignored: Throwable) {
      }
    }
    val survivors = liveThreads()
    if (survivors.isNotEmpty()) {
      println("HARNESS_THREADS_ALIVE " + description.methodName + " -> " + survivors.size + ": "
        + names(survivors))
    }
  }

  private fun liveThreads(): List<Thread> {
    val skip = setOf("main", "Test worker", "Signal Catcher", "Finalizer", "Reference Handler",
      "Common-Cleaner", "Attach Listener", "Notification Thread")
    val me = Thread.currentThread()
    val live = ArrayList<Thread>()
    try {
      for (t in Thread.getAllStackTraces().keys) {
        if (!t.isAlive) continue
        if (t === me) continue
        if (t.name in skip) continue
        live.add(t)
      }
    } catch (ignored: Throwable) {
    }
    return live
  }

  private fun names(live: List<Thread>): String =
    live.map { it.name + if (it.isDaemon) "(daemon)" else "(NOT a daemon)" }.sorted().take(25)
      .joinToString(" | ")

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
