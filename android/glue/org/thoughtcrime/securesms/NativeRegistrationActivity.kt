/*
 * The registration screen: number, code, done.
 *
 * The ported registration UI is not in this tree (its activity is Signal's `feature/registration` Gradle
 * module, which is not published), so this is the smallest honest replacement: two fields, two buttons,
 * a spinner and an error line. It calls [BridgeRegistration], which drives the ported
 * `RegistrationRepository` — session, code, register, then `registerAccountLocally`, which is what
 * writes the identity keys and the account into the store.
 *
 * When it succeeds the app has its own account and its own keys: the seeded account in `BuildConfig`
 * and the password in `local.properties` are no longer needed.
 */

package org.thoughtcrime.securesms

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.devicehealth.app.R
import kotlinx.coroutines.launch
import org.signal.core.util.Base64
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.bridge.BridgeRegistration
import org.thoughtcrime.securesms.util.DynamicNoActionBarTheme
import java.security.SecureRandom

class NativeRegistrationActivity : PassphraseRequiredActivity() {

  companion object {
    private val TAG = Log.tag(NativeRegistrationActivity::class.java)

    @JvmStatic
    fun intent(context: Context): Intent = Intent(context, NativeRegistrationActivity::class.java)
  }

  private val theme = DynamicNoActionBarTheme()

  private lateinit var numberInput: EditText
  private lateinit var codeInput: EditText
  private lateinit var sendCode: Button
  private lateinit var confirm: Button
  private lateinit var progress: ProgressBar
  private lateinit var error: TextView

  /** The account password the client generates and keeps, per BRIDGE-DESIGN.md §3.3. */
  private val password: String by lazy { newPassword() }

  private var sessionId: String? = null

  override fun onPreCreate() {
    theme.onCreate(this)
  }

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    setContentView(R.layout.bridge_registration)

    numberInput = findViewById(R.id.bridge_number)
    codeInput = findViewById(R.id.bridge_code)
    sendCode = findViewById(R.id.bridge_send_code)
    confirm = findViewById(R.id.bridge_confirm)
    progress = findViewById(R.id.bridge_progress)
    error = findViewById(R.id.bridge_error)

    codeInput.visibility = View.GONE
    confirm.visibility = View.GONE
    progress.visibility = View.GONE
    error.visibility = View.GONE

    sendCode.setOnClickListener { requestCode() }
    confirm.setOnClickListener { submitCode() }
  }

  override fun onResume() {
    super.onResume()
    theme.onResume(this)
  }

  private fun requestCode() {
    val number = numberInput.text?.toString()?.trim().orEmpty()
    if (number.isEmpty() || !number.startsWith("+")) {
      showError("Enter the number with its country code, starting with +.")
      return
    }

    setBusy(true)

    lifecycleScope.launch {
      when (val step = BridgeRegistration.start(this@NativeRegistrationActivity, number, password)) {
        is BridgeRegistration.Step.CodeSent -> {
          sessionId = step.sessionId
          setBusy(false)
          sendCode.visibility = View.GONE
          codeInput.visibility = View.VISIBLE
          confirm.visibility = View.VISIBLE
          codeInput.requestFocus()
        }

        is BridgeRegistration.Step.Failed -> {
          setBusy(false)
          showError("Could not start registration (${step.step}: ${step.detail}).")
        }

        is BridgeRegistration.Step.Registered -> setBusy(false)
      }
    }
  }

  private fun submitCode() {
    val activeSession = sessionId ?: return
    val number = numberInput.text?.toString()?.trim().orEmpty()
    val code = codeInput.text?.toString()?.trim().orEmpty()

    if (code.length !in 4..8) {
      showError("Enter the code you were given (4 to 8 digits).")
      return
    }

    setBusy(true)

    lifecycleScope.launch {
      when (val step = BridgeRegistration.submitCode(this@NativeRegistrationActivity, activeSession, number, password, code)) {
        is BridgeRegistration.Step.Registered -> {
          Log.i(TAG, "Registered ${step.e164} as ${step.aci}")
          startActivity(NativeConversationActivity.intent(this@NativeRegistrationActivity))
          finish()
        }

        is BridgeRegistration.Step.Failed -> {
          setBusy(false)
          showError("Registration failed (${step.step}: ${step.detail}).")
        }

        is BridgeRegistration.Step.CodeSent -> setBusy(false)
      }
    }
  }

  private fun setBusy(busy: Boolean) {
    progress.visibility = if (busy) View.VISIBLE else View.GONE
    sendCode.isEnabled = !busy
    confirm.isEnabled = !busy
    if (busy) {
      error.visibility = View.GONE
    }
  }

  private fun showError(message: String) {
    error.text = message
    error.visibility = View.VISIBLE
  }

  private fun newPassword(): String {
    val bytes = ByteArray(24)
    SecureRandom().nextBytes(bytes)
    return Base64.encodeWithoutPadding(bytes)
  }
}
