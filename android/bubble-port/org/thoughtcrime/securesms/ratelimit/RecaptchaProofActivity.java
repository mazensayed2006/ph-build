package org.thoughtcrime.securesms.ratelimit;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.activity.result.contract.ActivityResultContract;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * OURS. A stand-in for RecaptchaProofActivity, which this tree does not carry.
 *
 * Theirs opens a web view, runs their captcha and reports whether the proof was accepted. This build
 * does not run their captcha, so the contract is here - the rate-limit sheet registers it - and the
 * screen closes straight away saying the proof was not completed.
 */
public class RecaptchaProofActivity extends Activity {

  @Override
  protected void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    setResult(RESULT_CANCELED);
    finish();
  }

  /** Theirs: what the rate-limit sheet registers to ask for a proof. */
  public static class RecaptchaProofContract extends ActivityResultContract<Void, Boolean> {

    @Override
    public @NonNull Intent createIntent(@NonNull Context context, @Nullable Void unused) {
      return new Intent(context, RecaptchaProofActivity.class);
    }

    @Override
    public @NonNull Boolean parseResult(int resultCode, @Nullable Intent intent) {
      return resultCode == RESULT_OK;
    }
  }
}
