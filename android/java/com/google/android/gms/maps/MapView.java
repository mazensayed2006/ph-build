package com.google.android.gms.maps;

import android.content.Context;
import android.os.Bundle;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/**
 * OURS. A stand-in for the maps SDK's MapView; see GoogleMap for why it exists.
 *
 * It is a real View so the ported layout that names it still inflates. getMapAsync calls back with
 * null, so anything waiting for a map waits for nothing - which is the honest behaviour of a build
 * that has no maps in it.
 */
public class MapView extends FrameLayout {

  public MapView(Context context) { super(context); }
  public MapView(Context context, AttributeSet attrs) { super(context, attrs); }
  public MapView(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }

  public void onCreate(Bundle savedInstanceState) {}
  public void onResume() {}
  public void onPause() {}
  public void onStart() {}
  public void onStop() {}
  public void onDestroy() {}
  public void onLowMemory() {}
  public void onSaveInstanceState(Bundle outState) {}

  public void getMapAsync(OnMapReadyCallback callback) { if (callback != null) callback.onMapReady(null); }

  public interface OnMapReadyCallback { void onMapReady(GoogleMap googleMap); }
  public static Object OnMapReadyCallback = null;
}
