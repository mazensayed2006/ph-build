package org.thoughtcrime.securesms.lock.v2;

import android.os.Bundle;

import androidx.annotation.NonNull;

/**
 * OURS. The arguments the create-a-PIN screen takes: whether the person forgot the old PIN and
 * whether they are changing one rather than making the first.
 */
public class CreateSvrPinFragmentArgs {

  private final boolean isForgotPin;
  private final boolean isPinChange;

  private CreateSvrPinFragmentArgs(boolean isForgotPin, boolean isPinChange) {
    this.isForgotPin = isForgotPin;
    this.isPinChange  = isPinChange;
  }

  public boolean getIsForgotPin() {
    return isForgotPin;
  }

  public boolean getIsPinChange() {
    return isPinChange;
  }

  public static @NonNull CreateSvrPinFragmentArgs fromBundle(@NonNull Bundle bundle) {
    return new CreateSvrPinFragmentArgs(bundle.getBoolean("isForgotPin"), bundle.getBoolean("isPinChange"));
  }

  public @NonNull Bundle toBundle() {
    Bundle bundle = new Bundle();
    bundle.putBoolean("isForgotPin", isForgotPin);
    bundle.putBoolean("isPinChange", isPinChange);
    return bundle;
  }

  public static class Builder {

    private boolean isForgotPin;
    private boolean isPinChange;

    public @NonNull Builder setIsForgotPin(boolean isForgotPin) {
      this.isForgotPin = isForgotPin;
      return this;
    }

    public @NonNull Builder setIsPinChange(boolean isPinChange) {
      this.isPinChange = isPinChange;
      return this;
    }

    public @NonNull CreateSvrPinFragmentArgs build() {
      return new CreateSvrPinFragmentArgs(isForgotPin, isPinChange);
    }
  }
}
