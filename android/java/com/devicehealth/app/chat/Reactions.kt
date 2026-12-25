package com.devicehealth.app.chat

/*
 * OURS. Picking a reaction, and taking it back.
 *
 * The server keeps one reaction per person per message (`reactions`, primary key msg_id+user_id),
 * and `POST /api/msg/react` with an empty emoji removes mine. So "tap the same emoji twice" is one
 * call with null, and "tap a different emoji" is one call that replaces - never two calls, and never
 * a delete followed by an add that can land half-done.
 *
 * The bubble changes before the network is touched, because a reaction that waits for a round trip
 * reads as a tap that did not register. If the call fails the list goes back to exactly what it was,
 * so the screen never keeps a reaction the server does not have.
 *
 * The list this writes is the pill row's input: `ReactionsConversationView.buildSortedReactionsList`
 * counts by emoji, sorts strongest first and shows at most three, the third carrying the rest. It
 * wants every reaction on the message, not just mine, which is why `current` is the whole list.
 */

class Reactions(
  private val transport: ChatTransport,
  private val store: ChatStore
) {

  /**
   * Tap on [emoji] for [messageId]. [current] is the list the bubble is showing right now.
   * Returns the list that ended up stored, so the caller can leave its own copy alone.
   */
  suspend fun toggle(messageId: Long, emoji: String, current: List<ChatReaction>): List<ChatReaction> {
    val mineNow = current.firstOrNull { it.mine }?.emoji
    val next = if (mineNow == emoji) null else emoji

    val wanted = withMine(current, next)
    store.setReactions(messageId, wanted)

    val settled = transport.react(messageId, next) ?: current
    store.setReactions(messageId, settled)
    return settled
  }

  /**
   * The same list with my reaction set to [mineEmoji] (or removed when it is null). Pure, so the
   * optimistic step can be checked without a network or a database.
   */
  fun withMine(current: List<ChatReaction>, mineEmoji: String?): List<ChatReaction> {
    val others = current.filterNot { it.mine }

    if (mineEmoji == null) return others

    val at = others.indexOfFirst { it.emoji == mineEmoji }
    if (at < 0) return others + ChatReaction(mineEmoji, 1, true)

    val hit = others[at]
    return others.toMutableList().also { it[at] = hit.copy(count = hit.count + 1, mine = true) }
  }
}
