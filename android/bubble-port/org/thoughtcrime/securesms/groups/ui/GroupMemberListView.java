package org.thoughtcrime.securesms.groups.ui;

/**
 * OURS. A stand-in for GroupMemberListView, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. It has no
 * members yet: the next build names the ones the call sites use.
 */
public class GroupMemberListView extends android.widget.FrameLayout {

  public GroupMemberListView(android.content.Context context) { super(context); }

  public GroupMemberListView(android.content.Context context, android.util.AttributeSet attrs) { super(context, attrs); }

  /** Theirs: tells the list who handles its clicks. */
  public void initializeAdapter(Object listener) { }

  /** Theirs: the members to draw, resolved from their ids. */
  public void setDisplayOnlyMembers(java.util.List<org.thoughtcrime.securesms.recipients.Recipient> members) { }

  public Object initializeAdapter(Object a0) { return null; }

  public void setDisplayOnlyMembers() { }

  public void setMembers() { }

  public void setRecipientClickListener(Object a0) { }
}
