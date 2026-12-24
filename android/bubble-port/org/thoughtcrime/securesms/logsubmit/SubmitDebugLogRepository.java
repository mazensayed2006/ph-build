package org.thoughtcrime.securesms.logsubmit;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * OURS. Their debug-log uploader, with the thirty log sections taken out.
 *
 * The original collects device state, database dumps, thread dumps and the last N lines of logcat
 * into a file and uploads it. This build has none of the thirty section classes and no endpoint to
 * upload to, and a device-health app that quietly gathers a thread dump is a bad idea besides.
 *
 * The type and the two entry points the callers use are here; both hand back nothing rather than a
 * URL. Callers already treat an empty result as "no log", so they carry on unchanged.
 */
public class SubmitDebugLogRepository {

  /** Always calls back with an empty result, on the calling thread. */
  public void buildAndSubmitLog(Consumer<Optional<String>> callback) {
    callback.accept(Optional.empty());
  }

  /** Always returns an empty result. */
  public Optional<String> buildAndSubmitLogSync(long timestamp) {
    return Optional.empty();
  }
}
