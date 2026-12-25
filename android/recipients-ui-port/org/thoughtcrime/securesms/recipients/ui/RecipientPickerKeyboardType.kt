package org.thoughtcrime.securesms.recipients.ui

import androidx.compose.ui.text.input.KeyboardType as AndroidKeyboardType

/**
 * OURS. What is left of the recipient picker's companion: the search bar still switches between a
 * text and a phone keyboard, so the enum stays where it was declared rather than moving under it.
 */
object RecipientPicker {

  enum class KeyboardType(
    val wrappedType: AndroidKeyboardType
  ) {
    Text(wrappedType = AndroidKeyboardType.Text),
    Phone(wrappedType = AndroidKeyboardType.Phone)
  }
}
