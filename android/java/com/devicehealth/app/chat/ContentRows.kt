package com.devicehealth.app.chat

import android.content.ContentValues
import com.devicehealth.app.Trace
import com.devicehealth.app.net.PollTally
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.contactshare.Contact
import org.thoughtcrime.securesms.database.MessageTable
import org.thoughtcrime.securesms.database.PollTables
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.polls.Voter
import org.thoughtcrime.securesms.recipients.Recipient

/*
 * OURS. The second row a poll or a contact card needs, and the tally behind a poll.
 *
 * The Worker sends a poll as JSON in the body and a contact as JSON in the body. The conversation
 * does not draw either from a body: a poll is drawn by `PollComponent` from the `poll`,
 * `poll_option` and `poll_vote` rows (`PollTables.getPoll`, `MmsMessageRecord.poll`), and a contact
 * card is drawn by `SharedContactView` from the message row's own `shared_contacts` column
 * (`MessageTable.getSharedContacts`). A row that carries only JSON in its body would therefore be
 * drawn as a wall of JSON, which is the thing this file exists to prevent.
 *
 * So both directions write the rows their own renderer reads:
 *
 * - [writeContacts] puts the card on the row and empties the body, exactly the shape their own
 *   contact share produces (`MessageTable.getSerializedSharedContacts` is the serializer they use);
 * - [writePoll] creates the poll and its options against the message row, and [applyTally] writes
 *   the votes the Worker reports.
 *
 * The tally is a count per option plus this phone's own picks (`attachPolls` in `src/api.js`), not a
 * per-voter list: the Worker keeps `(msg_id, user_id, opt)` rows and hands back the two sums. With
 * one peer that is enough to rebuild the voters exactly - an option's count minus this phone's own
 * pick is the other phone's pick - and a voter row is what the bubble counts.
 */
object ContentRows {

  private val TAG = Log.tag(ContentRows::class.java)

  /** The card as the message row stores it, or null when there is nothing to store. */
  fun contactJson(contacts: List<Contact>): String? {
    return try {
      SignalDatabase.messages.getSerializedSharedContacts(emptyMap(), contacts)
    } catch (t: Throwable) {
      Log.w(TAG, "A contact card could not be serialized", t)
      Trace.mark("content.contact.serialize.failed")
      null
    }
  }

  /**
   * Puts [contacts] on [rowId] and clears the body: the card is the message, and the JSON that
   * travelled on the wire is not something to show anyone.
   */
  fun writeContacts(rowId: Long, contacts: List<Contact>): Boolean {
    val json = contactJson(contacts) ?: return false
    return try {
      val values = ContentValues().apply {
        put(MessageTable.SHARED_CONTACTS, json)
        put(MessageTable.BODY, "")
      }
      val changed = SignalDatabase.writableDatabase.update(
        MessageTable.TABLE_NAME,
        values,
        "${MessageTable.ID} = ?",
        arrayOf(rowId.toString())
      )
      Trace.mark("content.contact.row")
      changed > 0
    } catch (t: Throwable) {
      Log.w(TAG, "The contact card of row $rowId could not be written", t)
      Trace.mark("content.contact.row.failed")
      false
    }
  }

  /** The poll row and its options, against the message that carries it. Null when it was refused. */
  fun writePoll(rowId: Long, question: String, multi: Boolean, options: List<String>, authorId: Long): Long? {
    if (question.isBlank() || options.size < 2) return null
    return try {
      val pollId = SignalDatabase.polls.insertPoll(question, multi, options, authorId, rowId)
      Trace.mark("content.poll.row")
      pollId
    } catch (t: Throwable) {
      Log.w(TAG, "The poll of row $rowId could not be written", t)
      Trace.mark("content.poll.row.failed")
      null
    }
  }

  /**
   * Writes the votes the Worker reports for the poll on [messageId].
   *
   * [peerId] is the other phone's recipient row: with one peer, whoever did not vote on this phone
   * voted on that one. The rows are replaced rather than merged, because the tally is the whole
   * state and a merge would keep a vote that was taken back.
   */
  fun applyTally(messageId: Long, tally: PollTally, peerId: Long): Boolean {
    val pollId = try {
      SignalDatabase.polls.getPollId(messageId)
    } catch (t: Throwable) {
      Log.w(TAG, "Could not read the poll of message $messageId", t)
      null
    } ?: return

    val optionIds = try {
      SignalDatabase.polls.getPollOptionIds(pollId)
    } catch (t: Throwable) {
      Log.w(TAG, "Could not read the options of poll $pollId", t)
      emptyList()
    }
    if (optionIds.isEmpty()) return false

    val self = Recipient.self().id.toLong()
    val mine = tally.myVotes.toSet()

    if (matches(pollId, tally, self)) return false

    try {
      SignalDatabase.writableDatabase.delete(
        PollTables.PollVoteTable.TABLE_NAME,
        "${PollTables.PollVoteTable.POLL_ID} = ?",
        arrayOf(pollId.toString())
      )

      for (i in optionIds.indices) {
        val count = tally.votes.getOrNull(i) ?: 0
        if (count <= 0) continue
        val voters = ArrayList<Voter>(2)
        val selfVoted = mine.contains(i)
        if (selfVoted) voters.add(Voter(self, 1))
        if (count - (if (selfVoted) 1 else 0) > 0) voters.add(Voter(peerId, 1))
        if (voters.isNotEmpty()) {
          SignalDatabase.polls.addPollVotes(pollId, optionIds[i], voters)
        }
      }
      Trace.mark("content.poll.votes")
      return true
    } catch (t: Throwable) {
      Log.w(TAG, "The votes of poll $pollId could not be written", t)
      Trace.mark("content.poll.votes.failed")
      return false
    }
  }

  /** True when the rows already say what [tally] says, so a repeated sync pass writes nothing. */
  private fun matches(pollId: Long, tally: PollTally, self: Long): Boolean {
    return try {
      val record = SignalDatabase.polls.getPollFromId(pollId) ?: return false
      if (record.pollOptions.size != tally.votes.size) return false
      record.pollOptions.forEachIndexed { i, option ->
        if (option.voters.size != tally.votes[i]) return false
        val selfVoted = option.voters.any { it.id == self }
        if (selfVoted != tally.myVotes.contains(i)) return false
      }
      true
    } catch (t: Throwable) {
      false
    }
  }
}
