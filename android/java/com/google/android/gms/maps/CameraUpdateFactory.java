package com.google.android.gms.maps;

import com.google.android.gms.maps.model.LatLng;

/** OURS. A stand-in for the maps SDK's CameraUpdateFactory; see GoogleMap for why it exists. */
public final class CameraUpdateFactory {

  private CameraUpdateFactory() {}

  public static CameraUpdate newLatLngZoom(LatLng latLng, float zoom) { return new CameraUpdate() {}; }
  public static CameraUpdate newLatLng(LatLng latLng) { return new CameraUpdate() {}; }
  public static <T> T newLatLngZoom(Object... args) { return null; }
}
