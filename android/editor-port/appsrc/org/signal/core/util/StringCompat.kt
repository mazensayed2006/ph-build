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

/** OURS: the enum successor their toolbar walks through its targets with. */
fun <T : Enum<T>> T.next(): T {
  val all = declaringJavaClass.enumConstants ?: return this
  val i = all.indexOf(this)
  return all[(i + 1) % all.size]
}
