package com.google.android.gms.maps.model;

/** OURS. A stand-in for the maps SDK's CameraPosition; see LatLng for why it exists. */
public final class CameraPosition {

  public final LatLng target;
  public final float  zoom;

  public CameraPosition(LatLng target, float zoom) {
    this.target = target;
    this.zoom = zoom;
  }
}
