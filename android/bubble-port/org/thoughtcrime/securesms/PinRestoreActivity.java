package org.thoughtcrime.securesms;

/**
 * OURS. A stand-in for their PinRestoreActivity, which was not carried over.
 *
 * Their version asks for the Signal PIN when a restore needs it. Our app never asks: registration
 * is finished before the app is handed over, so the screen is named by one intent and never opens.
 * It stays a real Activity so that intent is well formed, and it finishes at once if it ever is.
 */
public class PinRestoreActivity extends BaseActivity {

  @Override protected void onStart() {
    super.onStart();
    finish();
  }
}
