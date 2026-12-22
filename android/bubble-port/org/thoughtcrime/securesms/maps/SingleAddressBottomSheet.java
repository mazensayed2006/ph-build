package org.thoughtcrime.securesms.maps;

import androidx.fragment.app.FragmentManager;

/**
 * OURS. A stand-in for their SingleAddressBottomSheet, which was never ported.
 *
 * It shows the address under the pin on the place picker. The place picker is not part of the
 * first version, so this never opens; the type is here because PlacePickerActivity keeps a field
 * of it and a missing class stops the build.
 */
public class SingleAddressBottomSheet {

  public void show(FragmentManager fragmentManager) {}
  public void dismiss() {}
  public void setAddress(String address) {}
}
