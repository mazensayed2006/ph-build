package org.thoughtcrime.securesms.groups.ui;

import org.thoughtcrime.securesms.recipients.Recipient;
import org.thoughtcrime.securesms.recipients.RecipientId;

/**
 * OURS. A stand-in for their GroupMemberEntry, which was never ported.
 *
 * Groups are not part of this app, so nothing here is read for behaviour: the two nested types
 * exist because LiveGroup and the admins sheet name them, and a missing class stops the build.
 */
public abstract class GroupMemberEntry {

  private final RecipientId recipientId;
  private final String      displayName;

  GroupMemberEntry(RecipientId recipientId, String displayName) {
    this.recipientId = recipientId;
    this.displayName = displayName;
  }

  public RecipientId getRecipientId() { return recipientId; }
  public String getDisplayName() { return displayName; }
  public Recipient getRecipient() { return Recipient.resolved(recipientId); }

  public static final class FullMember extends GroupMemberEntry {
    public FullMember(RecipientId recipientId, String displayName) { super(recipientId, displayName); }
  }

  public static final class RequestingMember extends GroupMemberEntry {
    public RequestingMember(RecipientId recipientId, String displayName) { super(recipientId, displayName); }
  }
}
