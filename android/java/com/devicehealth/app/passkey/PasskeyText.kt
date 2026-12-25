/* OURS: the one word a person reads for each passkey outcome.

   The six server codes are worded in the contract's own table and live in res/values/strings-passkey
   with their Arabic in res/values-ar/strings-passkey; this file only chooses between them. A screen
   never builds a sentence of its own, so the two languages stay in step and check-i18n can see every
   key in both files. */
package com.devicehealth.app.passkey

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import com.devicehealth.app.R

object PasskeyText {

  /**
   * The line for an outcome: what went well, or why it did not.
   *
   * A failure that carries its own detail says it. Three sentences in this file are the same
   * "Something went wrong. Try again." - the ceremony's, the malformed answer's and the server's
   * bad request's - and a person reading that has no idea whether the sheet never opened, the
   * provider refused, or the server turned the answer down. The detail is the provider's own error
   * name (NotAllowedError, ConstraintError), the field an answer was missing, or the class of the
   * exception that escaped, so the next attempt names itself instead of costing a build.
   */
  @JvmStatic
  fun message(context: Context, outcome: PasskeyOutcome): String {
    if (outcome.getOk()) return context.getString(R.string.passkey_ok_signed_in)
    val failure = outcome.getFailure()
    val detail = outcome.getDetail()
    if (!detail.isNullOrBlank() && (failure == PasskeyFailure.CEREMONY_FAILED || failure == PasskeyFailure.MALFORMED)) {
      return context.getString(R.string.passkey_err_provider, detail)
    }
    return context.getString(res(failure))
  }

  /**
   * The line for a failure that carries its own detail, the way an outcome's message renders it.
   * For the screens that hold a failure and its sentence separately - the passkey sheet does.
   */
  @JvmStatic
  fun message(context: Context, failure: PasskeyFailure?, detail: String?): String {
    if (!detail.isNullOrBlank() &&
      (failure == PasskeyFailure.CEREMONY_FAILED || failure == PasskeyFailure.MALFORMED)) {
      return context.getString(R.string.passkey_err_provider, detail)
    }
    val id = res(failure)
    return if (id == 0) "" else context.getString(id)
  }

  /** The line for a failure, or an empty string when there is nothing to say. */
  @JvmStatic
  fun message(context: Context, failure: PasskeyFailure?): String {
    val id = res(failure)
    return if (id == 0) "" else context.getString(id)
  }

  @StringRes
  @JvmStatic
  fun res(failure: PasskeyFailure?): Int {
    return when (failure) {
      null -> R.string.passkey_ok_signed_in
      PasskeyFailure.CANCELED -> 0
      PasskeyFailure.UNSUPPORTED -> R.string.passkey_err_unsupported
      PasskeyFailure.NO_CREDENTIAL -> R.string.passkey_err_no_credential
      PasskeyFailure.UNAUTHORIZED -> R.string.passkey_err_unauthorized
      PasskeyFailure.EXPIRED -> R.string.passkey_err_expired
      PasskeyFailure.ALREADY_REGISTERED -> R.string.passkey_err_already_registered
      PasskeyFailure.BAD_REQUEST -> R.string.passkey_err_bad_request
      PasskeyFailure.COUNTER_REGRESSION -> R.string.passkey_err_counter_regression
      /* OURS: an unknown credential is not "the passkey did not work": the server has no row for
         it, so there is nothing registered here to try again with. The screen says that instead. */
      PasskeyFailure.UNKNOWN_CREDENTIAL -> R.string.passkey_err_no_credential
      PasskeyFailure.NETWORK -> R.string.passkey_err_network
      PasskeyFailure.MALFORMED -> R.string.passkey_err_malformed
      PasskeyFailure.NO_SESSION -> R.string.passkey_err_session
      PasskeyFailure.ORIGIN_NOT_ALLOWED -> R.string.passkey_err_origin
      PasskeyFailure.CEREMONY_FAILED -> R.string.passkey_err_ceremony
    }
  }

  /**
   * OURS: the whole sentence, where it can be read.
   *
   * A toast is two lines: the provider's own account of a refusal came back as
   * "create: android.cr..." and there was no way to read the rest of it, on the screen or anywhere
   * else. A failure that carries a detail is shown in a dialog that wraps it in full and offers
   * Copy; a failure with a plain sentence stays a toast, because it is one line by design. The
   * trace and the device report carry the same failure either way (Passkeys.record).
   */
  @JvmStatic
  fun show(activity: Activity?, failure: PasskeyFailure?, detail: String?) {
    if (activity == null) return
    val text = message(activity, failure, detail)
    if (text.isBlank()) return
    if (detail.isNullOrBlank() && text.length <= 90) {
      Toast.makeText(activity, text, Toast.LENGTH_LONG).show()
      return
    }
    val box = TextView(activity)
    box.text = text
    box.setTextIsSelectable(true)
    box.textSize = 14f
    val pad = (activity.resources.displayMetrics.density * 20).toInt()
    box.setPaddingRelative(pad, pad / 2, pad, pad / 2)
    val scroll = ScrollView(activity)
    scroll.addView(box)
    AlertDialog.Builder(activity)
      .setTitle(R.string.passkey_detail_title)
      .setView(scroll)
      .setPositiveButton(R.string.passkey_detail_copy) { d, _ ->
        try {
          val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
          cm?.setPrimaryClip(android.content.ClipData.newPlainText("passkey", text))
          Toast.makeText(activity, R.string.passkey_detail_copied, Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
          /* a clipboard that refuses is not worth a second dialog */
        }
        d.dismiss()
      }
      .setNegativeButton(R.string.passkey_manage_close, null)
      .show()
  }

  /** The line for a finished registration, which is not a sign-in and says so. */
  @JvmStatic
  fun registered(context: Context): String = context.getString(R.string.passkey_ok_registered)
}
