package com.google.android.gms.maps;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

/** OURS. A stand-in for the maps SDK's SupportMapFragment; see GoogleMap for why it exists. */
public class SupportMapFragment extends Fragment {

  public void getMapAsync(MapView.OnMapReadyCallback callback) { if (callback != null) callback.onMapReady(null); }

  @Nullable @Override
  public View onCreateView(LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
    return new View(requireContext());
  }
}
