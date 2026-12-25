package org.thoughtcrime.securesms.util;

import androidx.annotation.StyleRes;

import com.devicehealth.app.R;

public class DynamicRegistrationTheme extends DynamicTheme {

  protected @StyleRes int getTheme() {
    return R.style.Signal_DayNight_Registration;
  }
}
