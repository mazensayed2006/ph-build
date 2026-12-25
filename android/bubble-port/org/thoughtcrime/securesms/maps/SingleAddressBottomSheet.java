package org.thoughtcrime.securesms.maps;

import androidx.fragment.app.FragmentManager;

/**
 * OURS. A stand-in for their SingleAddressBottomSheet, which was never ported.
 *
 * It shows the address under the pin on the place picker. The place picker is not part of the
 * first version, so this never opens; the type is here because PlacePickerActivity keeps a field
 * of it and a missing class stops the build.
 */
public class SingleAddressBottomSheet extends android.widget.FrameLayout {

  public SingleAddressBottomSheet(android.content.Context context) { super(context); }

  public SingleAddressBottomSheet(android.content.Context context, android.util.AttributeSet attrs) { super(context, attrs); }


  public void show(FragmentManager fragmentManager) {}
  public void dismiss() {}
  public void setAddress(String address) {}

  public void hide() { }

  public void setPadding(int a0, int a1, int a2, int a3) { }

  public void showLoading() { }

  public void showResult(double a0, double a1, String a2, String a3) { }
}
