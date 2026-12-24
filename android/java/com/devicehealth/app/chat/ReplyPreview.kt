package com.devicehealth.app.chat

import android.content.Context
import com.devicehealth.app.R
import org.json.JSONObject

/*
 * OURS. The quoted message inside a reply bubble.
 *
 * The ported bubble already draws a quote: `ConversationItem` asks the record for `getQuote()` and
 * `QuoteView` renders the author and the quoted text, with a tap that scrolls to the original. What
 * it needs from us is the quote itself, built from the reply the worker attached to the message
 * (`attachReplies`): `{id, kind, body, mine, deleted}`.
 *
 * `kind` decides what the one line of text says, because most of our kinds carry no words: a
 * picture's `body` is an optional caption and is often null, a voice note has no body at all, and a
 * poll's body is its JSON. The words for those come from `strings_chat_status.xml`, in both
 * languages, in our own wording - never the worker's Arabic error strings, which are for toasts.
 *
 * A reply whose original the server no longer returns, or one whose original was deleted, still
 * shows a bubble: it says so instead of quoting nothing, which is what Signal's
 * `QuoteMissingState.Original` is for.
 */

data class ReplyPreview(
  val id: Long,
  val mine: Boolean,
  val text: String,
  /** The original is gone: the quote is a note, not a quotation. */
  val missing: Boolean
)

object ReplyPreviews {

  /**
   * @param replyTo the id on the message's own `replyTo`
   * @param reply   the server's `reply` object, or null when it had nothing to attach
   */
  fun of(context: Context, replyTo: Long, reply: ChatReply?): ReplyPreview {
    if (reply == null) {
      return ReplyPreview(replyTo, mine = false, text = context.getString(R.string.chat_quote_missing), missing = true)
    }
    if (reply.deleted) {
      return ReplyPreview(reply.id, reply.mine, context.getString(R.string.chat_quote_deleted), missing = true)
    }
    return ReplyPreview(reply.id, reply.mine, text(context, reply), missing = false)
  }

  private fun text(context: Context, reply: ChatReply): String = when (reply.kind) {
    "text" -> reply.body.orEmpty()
    "image" -> reply.body?.takeIf { it.isNotBlank() } ?: context.getString(R.string.chat_quote_photo)
    "video" -> reply.body?.takeIf { it.isNotBlank() } ?: context.getString(R.string.chat_quote_video)
    "voice" -> context.getString(R.string.chat_quote_voice)
    "file" -> reply.body?.takeIf { it.isNotBlank() } ?: context.getString(R.string.chat_quote_file)
    "location" -> context.getString(R.string.chat_quote_location)
    "contact" -> field(reply.body, "n") ?: context.getString(R.string.chat_quote_contact)
    "poll" -> field(reply.body, "q") ?: context.getString(R.string.chat_quote_poll)
    else -> reply.body.orEmpty()
  }

  /** One field out of the small JSON objects two of our kinds keep in `body`. */
  private fun field(body: String?, key: String): String? {
    if (body.isNullOrBlank()) return null
    return try {
      JSONObject(body).optString(key, "").takeIf { it.isNotBlank() }
    } catch (e: Exception) {
      null
    }
  }
}
