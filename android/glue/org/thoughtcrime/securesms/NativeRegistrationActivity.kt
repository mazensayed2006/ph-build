/*
 * The registration entry point the ported screens still name, and nothing more.
 *
 * It used to be a screen of its own: number, code, done, driving `BridgeRegistration`. Registration
 * by number is cancelled (his decision): an account is made by signing in, and the bridge account is
 * made from that session, so the fields and the code step had no business being there any more.
 *
 * But the ported registration module still builds its intents here - `RegistrationIntents` returns
 * `NativeRegistrationActivity.intent(context)` from all three of its factories, and
 * `PassphraseRequiredActivity`'s transfer, restore and resume paths return the same - so deleting the
 * class took the build down with it (four unresolved references in Kotlin and three in Java).
 *
 * So it stays, as a door with one hinge: whatever asks for "registration" lands on the app's own
 * sign-in, which is the only registration this app has. Nothing is asked for here - no number, no
 * code, no password.
 */

package org.thoughtcrime.securesms

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle

class NativeRegistrationActivity : Activity() {

  companion object {
    /* The app's sign-in, by name: it is public in its own package, and this class has no business
       importing the screen it only redirects to. A name is also what keeps the two packages apart. */
    private const val SIGN_IN = "com.devicehealth.app.NativeLoginActivity"

    @JvmStatic
    fun intent(context: Context): Intent = Intent(context, NativeRegistrationActivity::class.java)
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    try {
      startActivity(Intent().setClassName(this, SIGN_IN))
    } catch (t: Throwable) {
      /* nothing to open: closing is better than an empty screen with no way on */
    }

    finish()
  }
}
