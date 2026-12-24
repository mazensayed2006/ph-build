/*
 * OURS, not theirs. The timer the recovery design asks for: `HistorySync.maybeFlush` every 60 seconds,
 * from a job, never from the screen.
 *
 * The job re-arms itself while recovery is wired, because their job manager runs a job once and this
 * one is a timer. Before recovery is wired there is nothing to flush, so the job ends instead of
 * waking every minute for the life of the install; [RecoveryHistoryWiring.install] enqueues it again
 * the moment there is something to seal.
 *
 * It is in the factory map (`JobManagerFactories`), so a job that is mid-timer when the process dies
 * comes back with the next start instead of being dropped.
 */

package org.thoughtcrime.securesms.bridge.chatstore

import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.jobmanager.Job
import org.thoughtcrime.securesms.jobmanager.impl.NetworkConstraint
import kotlin.time.Duration.Companion.seconds

class HistoryFlushJob private constructor(parameters: Parameters) : Job(parameters) {

  companion object {
    const val KEY = "HistoryFlushJob"

    private val TAG = Log.tag(HistoryFlushJob::class.java)
    private val INTERVAL = 60.seconds

    @JvmStatic
    fun enqueue() {
      AppDependencies.jobManager.add(HistoryFlushJob())
    }
  }

  constructor() : this(
    Parameters.Builder()
      .setQueue(KEY)
      .setMaxInstancesForFactory(1)
      .setMaxAttempts(Parameters.UNLIMITED)
      .addConstraint(NetworkConstraint.KEY)
      .setInitialDelay(INTERVAL.inWholeMilliseconds)
      .build()
  )

  override fun serialize(): ByteArray? = null

  override fun getFactoryKey(): String = KEY

  override fun onFailure() = Unit

  override fun run(): Result {
    if (!RecoveryHistoryWiring.isInstalled) {
      Log.i(TAG, "Recovery is not wired; the timer stops until it is")
      return Result.success()
    }

    RecoveryHistoryWiring.maybeFlush()
    return Result.retry(INTERVAL.inWholeMilliseconds)
  }

  class Factory : Job.Factory<HistoryFlushJob> {
    override fun create(parameters: Parameters, serializedData: ByteArray?): HistoryFlushJob {
      return HistoryFlushJob(parameters)
    }
  }
}
