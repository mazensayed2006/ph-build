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
  public static class Factory {
    public Factory() { }
    public Factory(Object... args) { }
  }
}
