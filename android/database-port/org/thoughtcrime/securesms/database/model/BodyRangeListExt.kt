/*
 * OURS, not theirs. Their build gets this helper from a module this slice does not carry, and the
 * message processor calls it in that exact shape:
 *
 *   ranges.toList().toBodyRangeList()
 *
 * So the contract is the call site: a list of body ranges becomes the protobuf wrapper around them.
 */

package org.thoughtcrime.securesms.database.model

import org.thoughtcrime.securesms.database.model.databaseprotos.BodyRangeList
import org.thoughtcrime.securesms.database.model.databaseprotos.BodyRangeList.BodyRange

/** Wraps [this] list of body ranges in the protobuf container the database and the wire format use. */
fun List<BodyRange>.toBodyRangeList(): BodyRangeList {
  return BodyRangeList(ranges = this)
}
