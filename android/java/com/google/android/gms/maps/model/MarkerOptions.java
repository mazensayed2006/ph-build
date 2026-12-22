package com.google.android.gms.maps.model;

/** OURS. A stand-in for the maps SDK's MarkerOptions; see LatLng for why it exists. */
public final class MarkerOptions {

  private LatLng position;

  public MarkerOptions position(LatLng position) { this.position = position; return this; }
  public MarkerOptions title(String title) { return this; }
  public MarkerOptions snippet(String snippet) { return this; }
  public MarkerOptions draggable(boolean draggable) { return this; }
  public LatLng getPosition() { return position; }
  public MarkerOptions(Object... args) { }
}
