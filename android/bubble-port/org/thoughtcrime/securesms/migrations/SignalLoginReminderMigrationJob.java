package org.thoughtcrime.securesms.migrations;

/**
 * OURS. A stand-in for SignalLoginReminderMigrationJob, which this tree does not carry.
 *
 * Theirs asks people who registered long ago to set a recovery password. This build has no such
 * reminder, and the job manager does not file it.
 */
public class SignalLoginReminderMigrationJob {

  /** Theirs: the name the job manager would file this migration under. */
  public static final String KEY = "SignalLoginReminderMigrationJob";
}
