package org.signal.core.util

/*
 * OURS, not theirs - two lines of their core:util that our slice did not carry when the editor
 * was ported.
 *
 * The null-or-blank check that used to live here is gone: `core-util-jvm-port` now carries their
 * own `CharSequence?.isNotNullOrBlank()` verbatim, and two declarations of one extension in one
 * package make every call site ambiguous. Their copy is the one that stays.
 */

/** OURS: their core:util `next` - the following value in a list, wrapping. */
fun <T> List<T>.next(current: T): T {
  if (isEmpty()) throw NoSuchElementException("empty list")
  val i = indexOf(current)
  return if (i < 0) first() else this[(i + 1) % size]
}

/* The enum successor that used to sit here is gone: `core-util-jvm-port` carries their own
   `EnumUtils.kt` with `T.next()`, and two of them in one package make every call site ambiguous. */
