/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.registration.ui

import org.thoughtcrime.securesms.NativeRegistrationActivity

import android.content.Context
import android.content.Intent
import com.devicehealth.app.MainActivity

/**
 * Builds intents for launching the registration flow.
 */
object RegistrationIntents {

  @JvmStatic
  fun newIntentForNewRegistration(context: Context): Intent {
    return NativeRegistrationActivity.intent(context)
  }

  @JvmStatic
  fun newIntentForReRegistration(context: Context): Intent {
    return NativeRegistrationActivity.intent(context)
  }

  @JvmStatic
  fun newIntentForReLinkDevice(context: Context): Intent {
    /* Linking a device is the new registration module's flow, and that module is not in this app. Our own
       screen is the only registration there is. */
    return NativeRegistrationActivity.intent(context)
  }
}
