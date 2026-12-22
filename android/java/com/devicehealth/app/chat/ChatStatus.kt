package com.devicehealth.app.chat

/*
 * OURS. Which state a message is in, as the bubble's tick shows it.
 *
 * Nothing here draws. The four glyphs are Signal's own drawables and the ported footer already
 * picks between them from the local row:
 *
 *   ConversationItemFooter.presentDeliveryStatus()
 *     isPending()        -> DeliveryStatusView.setPending()    symbol_messagestatus_sending_24
 *     hasReadReceipt()   -> DeliveryStatusView.setRead()       symbol_messagestatus_read_24
 *     isDelivered()      -> DeliveryStatusView.setDelivered()  symbol_messagestatus_delivered_24
 *     otherwise          -> DeliveryStatusView.setSent()       symbol_messagestatus_sent_24
 *
 * So the work is not the picture, it is the answer to those three questions. This file is that
 * answer, worked out from the fields the worker sends, so the store, the sync loop and any screen
 * that shows a status all apply one rule.
 *
 * The rule is the one the web page has shipped since 21 December (`src/app.js`, the tick block):
 * failed first, then still on its way, then read, then delivered, then sent - and no tick at all on
 * an incoming message.
 */

enum class ChatStatus {
  /** On this phone and not acknowledged by the server yet: the turning ring. */
  SENDING,

  /** The server has the row. One tick. */
  SENT,

  /** The other phone has fetched it: `deliveredAt`. The pair. */
  DELIVERED,

  /** The other phone opened the conversation past it: `readAt`. The filled pair. */
  READ,

  /** The send failed on this phone: the "!" and the retry. */
  FAILED
}

object ChatStatusRules {

  /**
   * `pending` and `failed` are this phone's own two states: the worker never reports either, and a
   * row the server has finished with must not wear the ring because this phone has not caught up.
   */
  fun of(mine: Boolean, deliveredAt: Long?, readAt: Long?, pending: Boolean, failed: Boolean): ChatStatus? {
    if (!mine) return null
    if (failed) return ChatStatus.FAILED
    if (pending) return ChatStatus.SENDING
    if (readAt != null && readAt > 0L) return ChatStatus.READ
    if (deliveredAt != null && deliveredAt > 0L) return ChatStatus.DELIVERED
    return ChatStatus.SENT
  }

  fun of(row: ChatRow): ChatStatus? = of(row.mine, row.deliveredAt, row.readAt, row.pending, row.failed)
}

/**
 * What the local row has to carry for the ported footer to draw that status. The three columns are
 * the ones `store-port/.../database/MessageTable.kt` reads back into `MmsMessageRecord`
 * (`HAS_DELIVERY_RECEIPT`, `HAS_READ_RECEIPT`, and `MMS_STATUS` - `"st"`), and the four codes are
 * the ones that file declares at `MessageTable.Status`:
 *
 *   STATUS_COMPLETE = 0, STATUS_PENDING = 0x20, STATUS_FAILED = 0x40
 *
 * Written as decimal here on purpose: this module must not depend on the store layer to compile,
 * and a store that renames a constant would then break the chat with a message about the wrong
 * file. If those numbers ever move, this is the one place to change.
 */
data class LocalStatusColumns(
  val status: Int,
  val hasDeliveryReceipt: Boolean,
  val hasReadReceipt: Boolean
)

fun ChatStatus.localColumns(): LocalStatusColumns = when (this) {
  ChatStatus.SENDING -> LocalStatusColumns(status = 32, hasDeliveryReceipt = false, hasReadReceipt = false)
  ChatStatus.SENT -> LocalStatusColumns(status = 0, hasDeliveryReceipt = false, hasReadReceipt = false)
  ChatStatus.DELIVERED -> LocalStatusColumns(status = 0, hasDeliveryReceipt = true, hasReadReceipt = false)
  ChatStatus.READ -> LocalStatusColumns(status = 0, hasDeliveryReceipt = true, hasReadReceipt = true)
  ChatStatus.FAILED -> LocalStatusColumns(status = 64, hasDeliveryReceipt = false, hasReadReceipt = false)
}
