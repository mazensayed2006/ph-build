package com.devicehealth.app.chat

/*
 * OURS. The read receipt: "he opened the conversation", sent as the highest message of theirs this
 * phone has.
 *
 * The server's rule (`src/api.js`, `/api/read`) is one statement - every message of theirs up to the
 * id you send, that has no read_at yet, gets one - so the id to send is always the newest message of
 * theirs in the store, never a list and never per-bubble.
 *
 * Called from two places, and only these two:
 *  - the conversation opening (ConversationHostActivity.onResume, or the fragment's own resume)
 *  - the newest incoming bubble actually being on screen, not merely loaded
 *
 * Sending the same id twice is a no-op on the server, so this class only guards against sending it
 * again for nothing: it remembers the highest id the server accepted and stays quiet until the
 * store has something newer. A failed call does not move that mark, so the next call retries the
 * same id - which is the state after a plane or a dead connection, and the first one that lands
 * carries the whole conversation with it.
 */

class ReadReceipts(
  private val transport: ChatTransport,
  private val store: ChatStore
) {

  /** The highest id the server has acknowledged. 0 means nothing has been sent yet. */
  private var acknowledged = 0L

  /** Look at the store and tell the other phone, if there is anything new to tell it. */
  suspend fun seen() {
    val newest = store.newestIncomingId()
    if (newest <= acknowledged) return
    if (transport.markRead(newest)) {
      acknowledged = newest
    }
  }

  /**
   * A different conversation, or a fresh sign-in: the mark belongs to the old one. Nothing else in
   * the app needs this - there is one conversation - but a store that is wiped and refilled must
   * not think its old high-water mark is still true.
   */
  fun forget() {
    acknowledged = 0L
  }
}
