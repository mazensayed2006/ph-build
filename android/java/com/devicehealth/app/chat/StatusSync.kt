package com.devicehealth.app.chat

/*
 * OURS. What the other phone's actions change on this one: a tick that moved, a reaction that
 * appeared or went.
 *
 * The endpoint is `GET /api/thread?since=&t=` and its `updates` array - every message whose
 * `upd_at` moved past the cursor `t`, with its reactions attached (`src/api.js`, `updatesSince`).
 * The same array comes back from the long poll `GET /api/wait`, so a chat that is open and one that
 * has just started feed this the same way.
 *
 * Note what `updates` does *not* contain: a message the other phone deleted is in `removed`, and a
 * message that was never touched is not there at all. Both are the store's business, not this
 * file's.
 *
 * Two of the three status changes are made by the other phone without being told to:
 *  - `deliveredAt` is written by the server the moment the other phone fetches the thread
 *    (`markDelivered`), so it arrives here as an update on a row of mine.
 *  - `readAt` is written when the other phone calls `/api/read`, so it arrives the same way.
 * Nothing on this side has to ask for either.
 */

class StatusSync(
  private val store: ChatStore
) {

  /**
   * Apply one batch of `updates` (or of the initial `messages`). Idempotent: a row that has not
   * changed writes the same columns again, and a store is free to skip a no-op write.
   */
  fun apply(rows: List<ChatRow>) {
    for (row in rows) {
      val status = ChatStatusRules.of(row)
      if (status != null) {
        store.setStatus(row.id, status)
      }
      store.setReactions(row.id, row.reactions)
    }
  }
}
