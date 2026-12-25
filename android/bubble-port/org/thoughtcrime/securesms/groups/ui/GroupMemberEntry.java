package org.thoughtcrime.securesms.groups.ui;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.thoughtcrime.securesms.conversation.colors.NameColor;
import org.thoughtcrime.securesms.groups.memberlabel.MemberLabel;
import org.thoughtcrime.securesms.recipients.Recipient;

/**
 * OURS. A stand-in for their GroupMemberEntry, which was never ported.
 *
 * Groups are not part of this app, so nothing here is read for behaviour: the two nested types
 * exist because LiveGroup and the admins sheet name them, and a missing class stops the build.
 * The members are the ones those two call sites use.
 */
public abstract class GroupMemberEntry {

  private final Recipient   member;
  private final boolean     admin;
  private final MemberLabel label;
  private final NameColor   nameColor;

  GroupMemberEntry(@NonNull Recipient member, boolean admin, @Nullable MemberLabel label, @Nullable NameColor nameColor) {
    this.member    = member;
    this.admin     = admin;
    this.label     = label;
    this.nameColor = nameColor;
  }

  public @NonNull Recipient getMember() { return member; }
  public boolean isAdmin() { return admin; }
  public @Nullable MemberLabel getLabel() { return label; }
  public @Nullable NameColor getNameColor() { return nameColor; }

  public static final class FullMember extends GroupMemberEntry {
    public FullMember(@NonNull Recipient member, boolean admin, @Nullable MemberLabel label, @Nullable NameColor nameColor) {
      super(member, admin, label, nameColor);
    }

    /** Theirs: a member with no label and no name colour, which is what the group list reads. */
    public FullMember(@NonNull Recipient member, boolean admin) {
      this(member, admin, null, null);
    }
  }

  public static final class RequestingMember extends GroupMemberEntry {
    public RequestingMember(@NonNull Recipient member, boolean admin) {
      super(member, admin, null, null);
    }
  }
}
