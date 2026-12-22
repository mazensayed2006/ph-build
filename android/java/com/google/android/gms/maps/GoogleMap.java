package com.google.android.gms.maps;

import android.graphics.Bitmap;

import com.google.android.gms.maps.model.CameraPosition;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.MapStyleOptions;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;

/**
 * OURS. A stand-in for the maps SDK's GoogleMap, which this build does not depend on.
 *
 * Two ported files name it - the location snapshot and the place picker - and neither is part of
 * the first version. Adding the maps SDK would pull Play Services into an app that has no business
 * asking for it, so the type is here with the members those two files call and no behaviour: the
 * callbacks never fire and the camera never moves.
 */
public interface GoogleMap {

  int MAP_TYPE_NORMAL = 1;

  Marker addMarker(MarkerOptions options);
  void setBuildingsEnabled(boolean enabled);
  void setMapType(int type);
  void setMapStyle(MapStyleOptions style);
  void setMyLocationEnabled(boolean enabled);
  void setPadding(int left, int top, int right, int bottom);
  void moveCamera(CameraUpdate update);
  void animateCamera(CameraUpdate update);
  void snapshot(SnapshotCallback callback);

  UiSettings getUiSettings();
  CameraPosition getCameraPosition();

  void setOnMapLoadedCallback(OnMapLoadedCallback callback);
  void setOnCameraIdleListener(OnCameraIdleListener listener);
  void setOnCameraMoveStartedListener(OnCameraMoveStartedListener listener);
  void setOnMapClickListener(OnMapClickListener listener);

  interface SnapshotCallback { void onSnapshotReady(Bitmap bitmap); }
  interface OnMapLoadedCallback { void onMapLoaded(); }
  interface OnCameraIdleListener { void onCameraIdle(); }
  interface OnCameraMoveStartedListener { void onCameraMoveStarted(int reason); }
  interface OnMapClickListener { void onMapClick(LatLng point); }

  /** OURS: the gesture switches the snapshot turns off. */
  final class UiSettings {
    public void setAllGesturesEnabled(boolean enabled) {}
    public void setZoomControlsEnabled(boolean enabled) {}
    public void setMyLocationButtonEnabled(boolean enabled) {}
  }
  public static Object MAP_TYPE_NORMAL;
}
