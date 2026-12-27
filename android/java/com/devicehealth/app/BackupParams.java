package com.devicehealth.app;

/**
 * OURS. The one rule about the backup zk params: they have to be there before anything is built from
 * them.
 *
 * `ApplicationDependencyProvider.provideArchiveApiV2` is the only caller, and `ZkGroupParamsTest` is
 * the second, so the invariant is checked in both places from one method instead of being copied.
 */
public final class BackupParams {

  private BackupParams() {}

  /**
   * Throws [BackupUnavailableException] when the build carries no backup zk params.
   *
   * @param backupServerPublicParams the bytes `SignalServiceConfiguration` decoded from
   *                                 `BuildConfig.BACKUP_SERVER_PUBLIC_PARAMS`; empty in this build
   */
  public static void require(byte[] backupServerPublicParams) {
    if (backupServerPublicParams == null || backupServerPublicParams.length == 0) {
      throw new BackupUnavailableException(
          "backup is not available in this build: BACKUP_SERVER_PUBLIC_PARAMS is empty, so ArchiveApiV2 has no zk group parameters to work with");
    }
  }
}
