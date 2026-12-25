package com.google.android.gms.maps.model;

/** OURS. A stand-in for the maps SDK's Marker; see LatLng for why it exists. */
public final class Marker {

  public void remove() {}
  public void setPosition(LatLng position) {}
  public LatLng getPosition() { return null; }
  public void setTitle(String title) {}
  public void showInfoWindow() {}
}
