package com.google.android.gms.maps.model;

/**
 * OURS. A stand-in for the maps SDK's LatLng, which this build does not depend on.
 *
 * The location screen is not part of the first version, but two ported files still name this type
 * and a missing class is a compile error that stops the whole build. The shape here is only what
 * those two files use: a pair of doubles that reads back.
 */
public final class LatLng {

  public final double latitude;
  public final double longitude;

  public LatLng(double latitude, double longitude) {
    this.latitude = latitude;
    this.longitude = longitude;
  }

  public double getLatitude() { return latitude; }
  public double getLongitude() { return longitude; }

  @Override public String toString() { return "lat/lng: (" + latitude + "," + longitude + ")"; }
  public LatLng(Object... args) { this(0d, 0d); }
}
