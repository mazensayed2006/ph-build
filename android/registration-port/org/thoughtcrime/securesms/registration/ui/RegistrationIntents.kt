/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.registration.ui

import android.content.Context
import android.content.Intent

/**
 * Builds intents for launching the registration flow.
 *
 * There is no registration flow in this app: an account is made by signing in, and the bridge
 * account is made from that session (his decision - registration by number is cancelled). Every
 * factory therefore opens the app's own sign-in, which is the only registration there is.
 *
 * By name, not by class: the screen lives in the app's own package and this module must not import
 * it. The class that used to sit between these factories and that screen
 * (`NativeRegistrationActivity`) was a door with one hinge and nothing else; it is gone, and the
 * hinge is here.
 */
object RegistrationIntents {

  private const val SIGN_IN = "com.devicehealth.app.NativeLoginActivity"

  private fun signIn(context: Context): Intent = Intent().setClassName(context, SIGN_IN)

  @JvmStatic
  fun newIntentForNewRegistration(context: Context): Intent {
    return signIn(context)
  }

  @JvmStatic
  fun newIntentForReRegistration(context: Context): Intent {
    return signIn(context)
  }

  @JvmStatic
  fun newIntentForReLinkDevice(context: Context): Intent {
    /* Linking a device is the new registration module's flow, and that module is not in this app.
       Our own screen is the only registration there is. */
    return signIn(context)
  }
}
