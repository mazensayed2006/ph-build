package com.devicehealth.app;

/**
 * OURS. Backup is not available in this build, and this is the sentence that says why.
 *
 * `ArchiveApiV2` - the client for Signal's backup service - is built from
 * `BuildConfig.BACKUP_SERVER_PUBLIC_PARAMS`, which is empty here: the zkgroup type those bytes carry
 * does not exist in the libsignal this app was generated with, and this app has no Signal backup
 * server to talk to anyway. Parsing the empty array threw `InvalidInputException`, which libsignal's
 * `FilterExceptions` turned into `AssertionError: Unexpected checked exception class ...`, and the
 * first screen that touched backup died inside a dependency graph instead of saying what was wrong.
 *
 * A named exception with the constant in the message is the same failure without the mystery: it is
 * thrown where the backup API is built, caught and logged where the backup screen asks for it, and
 * asserted in `ZkGroupParamsTest` so a build that ships a blank constant fails on the JVM.
 */
public class BackupUnavailableException extends IllegalStateException {

  public BackupUnavailableException(String message) {
    super(message);
  }

  public BackupUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
