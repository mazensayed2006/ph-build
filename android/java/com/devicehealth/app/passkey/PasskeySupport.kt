/* OURS: whether this device can run a passkey ceremony at all.

   The task's floor is Android 9 (API 28), and this app's minSdk is 26, so the answer is a runtime one
   and not a build one. From API 34 the platform ships its own credential provider; below that the
   ceremony goes through Play services, which speaks passkeys from API 28. There is no API that says
   whether a person has actually set a provider up, so a capable device is assumed willing and finds
   out otherwise when the sheet comes back empty (PasskeyFailure.NO_CREDENTIAL).

   Nothing here throws: an unsupported device hides the button, it does not break the screen. */
package com.devicehealth.app.passkey

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

object PasskeySupport {

  /** The first version whose Play services carries a passkey provider. */
  const val FIRST_SUPPORTED_API = 28

  /** The first version that ships the provider itself. */
  const val PLATFORM_PROVIDER_API = 34

  private const val PLAY_SERVICES = "com.google.android.gms"

  @JvmStatic
  fun isSupported(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= PLATFORM_PROVIDER_API) return true
    if (Build.VERSION.SDK_INT < FIRST_SUPPORTED_API) return false
    return hasPlayServices(context)
  }

  private fun hasPlayServices(context: Context): Boolean {
    return try {
      context.packageManager.getApplicationInfo(PLAY_SERVICES, 0).enabled
    } catch (e: PackageManager.NameNotFoundException) {
      false
    }
  }
}
