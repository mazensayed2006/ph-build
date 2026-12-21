package org.signal.core.util

/*
 * OURS, not theirs - one line of their core:util that our slice does not carry: a null-or-blank
 * check on CharSequence, used by their media summary pill.
 */

@OptIn(kotlin.contracts.ExperimentalContracts::class)
fun CharSequence?.isNotNullOrBlank(): Boolean {
  kotlin.contracts.contract { returns(true) implies (this@isNotNullOrBlank != null) }
  return this != null && isNotBlank()
}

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
