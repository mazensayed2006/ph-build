/*
 * OURS: the jobs whose work is a Signal server call, on a build that has no Signal server.
 *
 * This app talks to one Worker of its own (`src/api.js`) and nothing else. A slice of Signal's job
 * tree still exists in the tree because the store, the conversation and the scheduler are theirs,
 * and a few of those jobs are enqueued without anyone asking: at startup, from a listener, or at the
 * head of a decrypt chain. Each of them ends in `SignalNetwork.*` or in a chat connection, and this
 * transport has neither - `WorkerChatConnection.runWithChatConnection` throws
 * `UnsupportedOperationException` by design, so the job fails fatally, is enqueued again on the next
 * launch, and the only thing the run leaves behind is a stack trace. PreKeysSyncJob was the one he
 * saw: `KeysApiV2.getPreKeyCounts` through `SignalWebSocket`.
 *
 * The fix is not a try/catch in sixty jobs. `JobManagerFactories` registers this factory for every
 * job key whose work is a server call we do not run, so the job finishes successfully and does
 * nothing, and no enqueue path - ours, a listener's, a migration's, a chain's - can reach the throw.
 *
 * The send jobs are deliberately not on that list: a send that reports success and delivers nothing
 * is worse than a send that fails in the open, and those rows are the ones the screen has a retry
 * button for.
 */
package org.thoughtcrime.securesms.jobs

import com.devicehealth.app.Trace
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.jobmanager.Job

class BridgeOnlyJob private constructor(
  parameters: Parameters,
  private val factoryKey: String
) : Job(parameters) {

  private companion object {
    val TAG = Log.tag(BridgeOnlyJob::class.java)
  }

  override fun getFactoryKey(): String = factoryKey

  override fun serialize(): ByteArray? = null

  override fun run(): Result {
    Log.i(TAG, "Skipping $factoryKey: this build has no Signal server, and the work it does is not ours")
    Trace.mark("job.bridge-only")
    return Result.success()
  }

  override fun onFailure() = Unit

  class Factory(private val factoryKey: String) : Job.Factory<BridgeOnlyJob> {
    override fun create(parameters: Parameters, serializedData: ByteArray?): BridgeOnlyJob {
      return BridgeOnlyJob(parameters, factoryKey)
    }
  }
}
