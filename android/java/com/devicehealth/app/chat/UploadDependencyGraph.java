package com.devicehealth.app.chat;

/**
 * OURS. A stand-in for UploadDependencyGraph, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. Members are
 * added as the call sites name them; nothing here does any work.
 */
public class UploadDependencyGraph {

  public UploadDependencyGraph() { }

  public UploadDependencyGraph(Object... args) { }

  /**
   * Theirs: builds the upload order for a batch of messages, asking the caller to store each
   * attachment before it is uploaded.
   */
  public static UploadDependencyGraph create(
      @androidx.annotation.NonNull java.util.List<?> messages,
      @androidx.annotation.NonNull org.thoughtcrime.securesms.jobmanager.JobManager jobManager,
      @androidx.annotation.NonNull java.util.function.Function<org.thoughtcrime.securesms.attachments.Attachment, org.thoughtcrime.securesms.attachments.DatabaseAttachment> insertAttachment) {
    return new UploadDependencyGraph();
  }
}
