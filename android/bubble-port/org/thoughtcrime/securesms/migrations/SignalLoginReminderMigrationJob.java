package org.thoughtcrime.securesms.migrations;

/**
 * OURS. A stand-in for SignalLoginReminderMigrationJob, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class SignalLoginReminderMigrationJob {
  /** Theirs: the name the job manager files this migration under. */
  public static final String KEY = "SignalLoginReminderMigrationJob";

  /** OURS: the factory the call site builds this with; it carries no state yet. */
  public static class Factory implements org.thoughtcrime.securesms.jobmanager.Job.Factory<SignalLoginReminderMigrationJob> {
    public Factory() { }
    public Factory(Object... args) { }

    @Override
    public @androidx.annotation.NonNull SignalLoginReminderMigrationJob create() {
      throw new UnsupportedOperationException("this migration is not carried over");
    }

    @Override
    public @androidx.annotation.NonNull String getJobType() {
      return KEY;
    }
  }
}
