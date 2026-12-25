/*
 * OURS, not theirs. Their version wraps the Google Pay client and its Stripe gateway; this app has
 * no Google Pay, so the class answers that it is unavailable and does nothing else. The call sites
 * stay exactly as theirs are, because the checkout screens still ask whether it is ready.
 */

package org.thoughtcrime.securesms.components.settings.app.subscription

import android.app.Activity
import android.content.Intent
import io.reactivex.rxjava3.core.Completable
import org.signal.core.util.logging.Log
import org.signal.core.util.money.FiatMoney

/** Google Pay is not part of this app, so it is never ready and never returns a token. */
class GooglePayRepository(activity: Activity) {

  companion object {
    private val TAG = Log.tag(GooglePayRepository::class)
  }

  fun isGooglePayAvailable(): Completable {
    return Completable.complete()
  }

  fun requestTokenFromGooglePay(price: FiatMoney, label: String, requestCode: Int) {
    Log.d(TAG, "Google Pay is not part of this app.")
  }

  fun onActivityResult(
    requestCode: Int,
    resultCode: Int,
    data: Intent?,
    expectedRequestCode: Int,
    paymentsRequestCallback: Any?
  ) {
    Log.d(TAG, "Google Pay is not part of this app.")
  }
}
