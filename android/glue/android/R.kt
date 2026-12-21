/* OURS, not theirs. Their modules each have their own R; this app is one module, so the
   names their ported code asks of android are forwarded to our own R.
   Generated from the call sites - including the ones that import it under an alias such as
   CoreUiR - and filtered to names our res dirs define. */
package android

object R {
    object id {
        val content = com.devicehealth.app.R.id.content
    }
}
