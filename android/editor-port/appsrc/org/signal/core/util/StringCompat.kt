package org.signal.core.util

/*
 * OURS, not theirs. `isNotNullOrBlank` and the enum `next()` that used to be lifted here now come
 * from their own core:util files (core-util-jvm-port: StringExtensions.kt, EnumUtils.kt), so the
 * copies were removed: two declarations of the same extension made every call site ambiguous.
 */

// isNotNullOrBlank() lives in core-util-jvm-port's StringExtensions.kt; this lifted copy was
// removed so the two same-package declarations stop making every call site ambiguous.
/** OURS: their core:util `next` - the following value in a list, wrapping. */
fun <T> List<T>.next(current: T): T {
  if (isEmpty()) throw NoSuchElementException("empty list")
  val i = indexOf(current)
  return if (i < 0) first() else this[(i + 1) % size]
}
