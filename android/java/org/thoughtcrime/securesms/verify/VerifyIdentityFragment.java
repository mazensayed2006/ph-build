package org.thoughtcrime.securesms.verify;

/**
 * OURS. A stand-in for VerifyIdentityFragment, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. Members are
 * added as the call sites name them; nothing here does any work.
 */
public class VerifyIdentityFragment extends androidx.fragment.app.Fragment {

  public static VerifyIdentityFragment create(android.os.Parcelable recipient,
                                              android.os.Parcelable identity,
                                              boolean verified) {
    return new VerifyIdentityFragment();
  }
}
