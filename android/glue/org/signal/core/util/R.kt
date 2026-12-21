/* OURS, not theirs. Their core/util module has its own R; this app is one module, so the
   names their ported code asks of org.signal.core.util are forwarded to our own R.
   Generated from the call sites, filtered to names our res dirs define. */
package org.signal.core.util

object R {
    object string {
        val install_url = com.devicehealth.app.R.string.install_url
        val Invite__lets_switch_to_signal = com.devicehealth.app.R.string.Invite__lets_switch_to_signal
    }
}
