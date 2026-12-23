/*
 * RETIRED, and kept in the tree on purpose. His decision (225083161): there is no phone number
 * anywhere in the app - no real one and no made-up one. The identity route no longer waits for a
 * number, an older worker's `phone_missing` is read as "nothing is linked", and nothing opens this
 * screen any more: ChatEntry used to, and that call is gone. ENABLED is false and the manifest
 * declares it with android:enabled="false", which is what makes it unreachable rather than merely
 * unused.
 *
 * To bring it back: set ENABLED true here, drop android:enabled from its <activity>, and start it
 * from ChatEntry again. Nothing else in it has been changed.
 *
 * OURS, for the record. The one number the chat account is created on, and the screen that asks for it.
 *
 * The identity route makes a bridge account on `users.phone`, and it refuses with `404 phone_missing`
 * when the app account has none (BRIDGE-IDENTITY-CONTRACT.md §3.1). Nothing can derive that number,
 * so this is where a person types it: once, on the phone that owns the account, before the chat can
 * open natively.
 *
 * It is a screen, not a dialog, because it is part of setting the chat up and it has to survive a
 * rotation and come back to itself. The rules are the worker's own: `+` and 7 to 15 digits, checked
 * here first so a typo is answered on the screen instead of by a round trip.
 *
 * The number is sent to the app's own worker (`POST /api/account/phone`) with the session this phone
 * already has. A refusal is shown inline and the screen stays open; only a stored number finishes it.
 */

package com.devicehealth.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.devicehealth.app.net.HttpWorkerApi
import com.devicehealth.app.net.WorkerException
import kotlinx.coroutines.launch
import java.util.Locale

class NativePhoneActivity : AppCompatActivity() {

  companion object {
    private const val TAG = "NativePhone"

    /* the switch: false, and nothing opens this screen (see the header) */
    const val ENABLED = false

    /** `+` and 7 to 15 digits: the worker's own rule, so the two agree. */
    private val NUMBER = Regex("^\\+[1-9]\\d{6,14}$")

    fun intent(context: Context): Intent = Intent(context, NativePhoneActivity::class.java)
  }

  private lateinit var field: EditText
  private lateinit var save: Button
  private lateinit var error: TextView

  private val arabic: Boolean
    get() = Locale.getDefault().language.startsWith("ar")

  /** The phone's language decides; the pair is written where it is used, as everywhere else here. */
  private fun L(ar: String, en: String): String = if (arabic) ar else en

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (!ENABLED) {
      finish()
      return
    }
    Recents.on(this)
    setContentView(build())
  }

  private fun build(): LinearLayout {
    val root = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(24), dp(32), dp(24), dp(24))
      setBackgroundColor(getColor(R.color.bg))
    }

    root.addView(TextView(this).apply {
      text = L("رقم المحادثة", "Chat number")
      textSize = 20f
      setTextColor(getColor(R.color.native_health_text))
    })

    root.addView(TextView(this).apply {
      text = L("الرقم اللي حساب المحادثة هيتعمل عليه. بيتحفظ مرة واحدة على السيرفر.", "The number the chat account is created on. It is stored once, on the server.")
      setTextColor(getColor(R.color.native_health_text))
      setPadding(0, dp(8), 0, dp(16))
    })

    field = EditText(this).apply {
      inputType = InputType.TYPE_CLASS_PHONE
      hint = "+201005613464"
      setSingleLine(true)
    }
    root.addView(field)

    error = TextView(this).apply {
      visibility = TextView.GONE
      setTextColor(getColor(R.color.native_accent))
      setPadding(0, dp(8), 0, dp(8))
    }
    root.addView(error)

    save = Button(this).apply {
      text = L("حفظ", "Save")
      setOnClickListener { submit() }
    }
    root.addView(save)

    return root
  }

  private fun submit() {
    val number = field.text?.toString()?.trim().orEmpty()

    if (!NUMBER.matches(number)) {
      show(L("الرقم لازم يبدأ بـ+ ويكون من ٧ لـ١٥ رقم.", "The number starts with + and has 7 to 15 digits."))
      return
    }

    show(null)
    save.isEnabled = false

    lifecycleScope.launch {
      try {
        HttpWorkerApi.forApp(this@NativePhoneActivity).setPhone(number)
        setResult(RESULT_OK)
        finish()
      } catch (e: WorkerException.Http) {
        /* 400 is this number, anything else is the server: both stay on this screen */
        save.isEnabled = true
        show(
          if (e.status == 400) {
            L("الرقم مش مقبول. راجعه وجرب تاني.", "That number was not accepted. Check it and try again.")
          } else {
            L("السيرفر مش راضي يحفظ الرقم دلوقتي.", "The server would not store the number just now.")
          }
        )
      } catch (e: WorkerException.Unauthorized) {
        save.isEnabled = true
        show(L("الجلسة انتهت. سجّل الدخول تاني.", "The session has ended. Sign in again."))
      } catch (e: Throwable) {
        save.isEnabled = true
        Log.w(TAG, "the number could not be stored", e)
        show(L("مفيش اتصال بالسيرفر.", "No connection to the server."))
      }
    }
  }

  private fun show(message: String?) {
    if (message == null) {
      error.visibility = TextView.GONE
      return
    }
    error.text = message
    error.visibility = TextView.VISIBLE
  }

  private fun dp(value: Int): Int = Math.round(value * resources.displayMetrics.density)
}
