package com.google.android.gms.maps.model;

import android.content.Context;

/** OURS. A stand-in for the maps SDK's MapStyleOptions; see LatLng for why it exists. */
public final class MapStyleOptions {

  public static MapStyleOptions loadRawResourceStyle(Context context, int resourceId) {
    return new MapStyleOptions();
  }
  public static <T> T loadRawResourceStyle(Object... args) { return null; }
  public MapStyleOptions(Object... args) { }
}
