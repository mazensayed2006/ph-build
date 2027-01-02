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
 * theirs. This rule therefore does these things, in this order, and the second is the one that keeps
 * the next run honest:
 *
 *   1. closes the harness store if the test installed it ([HarnessStore.close]);
 *   2. WAITS for the threads this test started, with one budget for the whole test, and names the
 *      ones that outlived it in `HARNESS_THREADS_ALIVE`;
 *   3. LISTS what is still in the test's own data directory and prints `HARNESS_LEFT_BEHIND <test>
 *      -> <files>`, so a leftover names the file and not the test that happened to be cleaning up.
 *
 * The wait is the fix for 2/1, and its scope is the whole point: it is limited to threads that did
 * not exist when the test began, so it can only ever wait on work this test started. The first
 * attempt interrupted every live thread in the JVM - Robolectric's teardown, the test worker's pipes
 * - and two gates then sat in the test step for 28 minutes against a normal 7. Nothing here touches a
 * thread it did not see born, and nothing here interrupts anything.
 *
 * A test that leaves something behind now says so on every run instead of once in a hundred, and the
 * fix for a real leak is then a change to the test that owns the file - not to this rule.
 */
class HarnessTearDown : TestRule {

  override fun apply(base: Statement, description: Description): Statement =
    object : Statement() {
      override fun evaluate() {
        /* WHO WAS ALREADY HERE. Ids, not stacks: walking the thread group suspends nothing, while
           getAllStackTraces() stops the world to read every stack and can wait on a thread inside a
           native call - in a rule that runs after all 291 tests, that is the difference between a
           teardown and a hang. */
        val before = liveThreads().map { it.id }.toSet()
        try {
          base.evaluate()
        } finally {
          try {
            HarnessStore.close()
          } catch (ignored: Throwable) {
          }
          /* THE APP'S OWN WRITER, STOPPED (Main, 2/1). Trace's writer is an infinite loop that
             rewrites trace.txt and perf.txt whenever a line is pending; it never ends, so it outlives
             the test that started it and puts a file in the next test's data directory while
             Robolectric is deleting it. The evidence is the crash itself: the test whose directory
             failed had no live thread of its own, and its own directory was clean when this rule
             looked at it. */
          try {
            com.devicehealth.app.Trace.shutdown()
          } catch (ignored: Throwable) {
          }
          quiesce(description, before)
          sweep(description)
        }
      }
    }

  /**
   * THE THREADS THIS TEST STARTED, GIVEN THE BUDGET TO FINISH, AND NAMED IF THEY DO NOT.
   *
   * A thread alive here that was not alive before the test ran was started by the test or by the code
   * under it - the media outbox, a trace flush, an OkHttp dispatcher. Those are the writers that make
   * Robolectric's own delete throw, and they are the only ones this rule will wait for.
   *
   * The budget is for the test, not per thread, so a thread that never returns cannot hang the suite.
   * Daemons get a much smaller share on purpose: they are pools that are meant to outlive a test, and
   * waiting two seconds on each of them in 291 tests would turn a 7-minute suite into a 20-minute one.
   * A survivor is printed rather than hidden - a rule that said nothing would let a real leak look
   * like a clean teardown.
   */
  private fun quiesce(description: Description, before: Set<Long>) {
    val started = liveThreads().filter { it.id !in before }
    if (started.isEmpty()) return
    println("HARNESS_THREADS " + description.methodName + " -> " + names(started))
    val deadline = System.currentTimeMillis() + JOIN_BUDGET_MS
    var daemonBudget = DAEMON_BUDGET_MS
    for (t in started) {
      val now = System.currentTimeMillis()
      val left = if (t.isDaemon) {
        minOf(daemonBudget, deadline - now)
      } else {
        deadline - now
      }
      if (left <= 0L) continue
      try {
        t.join(left)
      } catch (ignored: Throwable) {
      }
      if (t.isDaemon && t.isAlive) daemonBudget = maxOf(0L, daemonBudget - 25L)
    }
    val survivors = started.filter { it.isAlive }
    if (survivors.isNotEmpty()) {
      println("HARNESS_THREADS_ALIVE " + description.methodName + " -> " + survivors.size + ": "
        + names(survivors))
    }
  }

  private fun names(live: List<Thread>): String =
    live.map { it.name + if (it.isDaemon) "(daemon)" else "(NOT a daemon)" }.sorted().take(25)
      .joinToString(" | ")

  /**
   * THE FILES THE TEST LEFT, REMOVED - THE DIRECTORIES LEFT ALONE.
   *
   * Robolectric deletes each test's data directory when the test ends, and a file that appears while
   * it walks the tree makes that delete throw `DirectoryNotEmptyException`, which kills the worker
   * after 291 passing tests. This rule cannot wait for that writer: the log says so - the test whose
   * directory failed had no live thread of its own, so the writer was started by an earlier test and
   * is still running (24 of them after everyDeclaredActivityStarts: CameraX, lottie, glide,
   * signal-logcat).
   *
   * So the files go, and only the files. The first version of this rule emptied the whole data
   * directory and the next run died with `NoSuchFileException` because Robolectric's teardown expects
   * the path to exist; here every directory stays, so the delete finds an empty tree instead of a
   * missing one.
   *
   * TWICE, WITH A PAUSE (Main, 2/1): a writer that is still running puts a file back immediately, and
   * one sweep leaves that window open. Two short re-reads, no open-ended wait.
   */
  private fun sweep(description: Description) {
    val dataDir: File? = try {
      RuntimeEnvironment.getApplication().filesDir?.parentFile
    } catch (t: Throwable) {
      null
    }
    val dir = dataDir ?: return
    if (!dir.exists()) return
    var removed = 0
    var listed = false
    for (attempt in 0..2) {
      val files = ArrayList<File>()
      try {
        dir.walkTopDown().forEach { f -> if (f.isFile) files.add(f) }
      } catch (ignored: Throwable) {
      }
      if (files.isEmpty()) return
      if (!listed) {
        listed = true
        println("HARNESS_LEFT_BEHIND " + description.methodName + " -> "
          + files.map { it.name }.take(12).joinToString(","))
      }
      for (f in files) {
        try {
          if (f.delete()) removed++
        } catch (ignored: Throwable) {
        }
      }
      if (attempt < 2) {
        try {
          Thread.sleep(15L)
        } catch (ignored: InterruptedException) {
          Thread.currentThread().interrupt()
          return
        }
      }
    }
    val still = ArrayList<String>()
    try {
      dir.walkTopDown().forEach { f -> if (f.isFile) still.add(f.name) }
    } catch (ignored: Throwable) {
    }
    println("HARNESS_SWEPT " + description.methodName + " -> removed=" + removed
      + " left=" + still.size + (if (still.isEmpty()) "" else ": " + still.take(8).joinToString(",")))
  }

  private companion object {
    /** the whole test's budget for letting its own non-daemon threads go, not a budget per thread */
    const val JOIN_BUDGET_MS = 2000L

    /** what all of the test's daemon threads share between them */
    const val DAEMON_BUDGET_MS = 200L

    /** the runner's own threads: never this rule's business, whatever their state */
    val SKIP = setOf("main", "Test worker", "Signal Catcher", "Finalizer", "Reference Handler",
      "Common-Cleaner", "Attach Listener", "Notification Thread", "DestroyJavaVM")

    /**
     * EVERY LIVE THREAD, READ WITHOUT SUSPENDING ANYTHING. A walk of the root thread group gives the
     * same list as getAllStackTraces() and costs nothing; getAllStackTraces() stops the world.
     */
    fun liveThreads(): List<Thread> {
      val out = ArrayList<Thread>()
      try {
        var root = Thread.currentThread().threadGroup
        while (root?.parent != null) root = root.parent
        val group = root ?: return out
        var size = group.activeCount() * 2 + 16
        while (true) {
          val batch = arrayOfNulls<Thread>(size)
          val n = group.enumerate(batch, true)
          for (i in 0 until n) {
            val t = batch[i] ?: continue
            if (!t.isAlive) continue
            if (t.name in SKIP) continue
            out.add(t)
          }
          if (n < size || size > 8192) break
          size *= 2
        }
      } catch (ignored: Throwable) {
      }
      return out
    }
  }
}
