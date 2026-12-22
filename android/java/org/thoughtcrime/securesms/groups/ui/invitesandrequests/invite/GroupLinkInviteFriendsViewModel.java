package org.thoughtcrime.securesms.groups.ui.invitesandrequests.invite;

/**
 * OURS. A stand-in for GroupLinkInviteFriendsViewModel, which this tree does not carry.
 *
 * Named by a file that was ported, so it has to exist for the build to get past it. Members are
 * added as the call sites name them; nothing here does any work.
 */
public class GroupLinkInviteFriendsViewModel {

  public GroupLinkInviteFriendsViewModel() { }

  public GroupLinkInviteFriendsViewModel(Object... args) { }

  public void enable() { }

  public Object getEnableErrors() { return null; }

  public Object getEnableSuccess() { return null; }

  public Object getGroupInviteLinkAndStatus() { return null; }

  public Object getMemberApproval() { return null; }

  public boolean isBusy() { return false; }

  public Object toggleMemberApproval() { return null; }

  /** OURS: the factory the call site builds this with. */
  public static class Factory {
    public Factory() { }
    public Factory(Object... args) { }
  }
}
