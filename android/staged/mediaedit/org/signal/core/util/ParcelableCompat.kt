package org.signal.core.util

/*
 * OURS, not theirs.
 *
 * Their core:util has a getParcelableCompat extension (one line, the API-33 overload behind a
 * version check). It is not in the module slice we port from, so the same call is written here with
 * the same signature: TextEntryDialogFragment.kt:46 reads the element their editor put in the
 * dialog's arguments.
 */

import android.os.Build
import android.os.Bundle
import android.os.Parcelable

fun <T : Parcelable> Bundle.getParcelableCompat(key: String, clazz: Class<T>): T? {
  return if (Build.VERSION.SDK_INT >= 33) getParcelable(key, clazz) else @Suppress("DEPRECATION") getParcelable(key)
}
