package org.signal.imageeditor.core;

/* Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

/**
 * Their rotation snapping (RotationSnap.kt): every 90 degrees, within 5 degrees of it.
 * The result object is their RotationSnapResult.
 */
public final class RotationSnap {

  private static final double SNAP_ANGLE_RADIANS = Math.PI / 2.0;
  private static final double SNAP_THRESHOLD_RADIANS = Math.toRadians(5.0);

  public static final class Result {
    public final double angleRadians;
    public final boolean snapped;

    Result(double angleRadians, boolean snapped) {
      this.angleRadians = angleRadians;
      this.snapped = snapped;
    }
  }

  private static Result snapToAngle(double angleRadians) {
    double snappedAngle = Math.round(angleRadians / SNAP_ANGLE_RADIANS) * SNAP_ANGLE_RADIANS;
    if (Math.abs(angleRadians - snappedAngle) <= SNAP_THRESHOLD_RADIANS) return new Result(snappedAngle, true);
    return new Result(angleRadians, false);
  }

  public static Result snapToAngle(double baseAngleRadians, double relativeAngleRadians) {
    double absoluteAngle = baseAngleRadians + relativeAngleRadians;
    Result snappedAbsoluteAngle = snapToAngle(absoluteAngle);
    return new Result(snappedAbsoluteAngle.angleRadians - baseAngleRadians, snappedAbsoluteAngle.snapped);
  }

  private RotationSnap() {}
}
