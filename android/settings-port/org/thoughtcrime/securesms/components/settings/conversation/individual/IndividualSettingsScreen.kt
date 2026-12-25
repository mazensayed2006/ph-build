/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.conversation.individual

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import org.signal.core.ui.compose.AllDevicePreviews
import org.signal.core.ui.compose.Dividers
import org.signal.core.ui.compose.Previews
import org.signal.core.ui.compose.Rows
import com.devicehealth.app.NativeOwnerDashActivity
import com.devicehealth.app.NativePeerProfile
import com.devicehealth.app.R
import org.thoughtcrime.securesms.components.settings.conversation.individual.IndividualSettingsState.Dialog
import org.thoughtcrime.securesms.components.settings.conversation.shared.BlockRow
import org.thoughtcrime.securesms.components.settings.conversation.shared.CallBar
import org.thoughtcrime.securesms.components.settings.conversation.shared.CallBarState
import org.thoughtcrime.securesms.components.settings.conversation.shared.ChatColorAndWallpaperRow
import org.thoughtcrime.securesms.components.settings.conversation.shared.ConversationHeader
import org.thoughtcrime.securesms.components.settings.conversation.shared.ConversationSettingsScaffold
import org.thoughtcrime.securesms.components.settings.conversation.shared.DisappearingMessagesRow
import org.thoughtcrime.securesms.components.settings.conversation.shared.ReportSpamRow
import org.thoughtcrime.securesms.components.settings.conversation.shared.SoundsAndNotificationsRow
import org.thoughtcrime.securesms.components.settings.conversation.shared.UnmuteDialog
import org.thoughtcrime.securesms.components.settings.conversation.shared.previewRecipient
import org.thoughtcrime.securesms.components.settings.conversation.shared.sharedMediaSection
import org.thoughtcrime.securesms.profiles.ProfileName
import org.thoughtcrime.securesms.recipients.Recipient
import org.signal.core.ui.R as CoreUiR

/**
 * Settings for a 1:1 conversation with another person.
 */
@Composable
fun IndividualSettingsScreen(
  state: IndividualSettingsState,
  onEvent: (IndividualSettingsEvent) -> Unit,
  onNavigationClick: () -> Unit,
  onAvatarViewCreated: (View) -> Unit,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current

  ConversationSettingsScaffold(
    title = state.recipient.getDisplayName(context),
    recipient = state.recipient,
    onNavigationClick = onNavigationClick,
    modifier = modifier
  ) {
    if (state.recipient == Recipient.UNKNOWN) {
      return@ConversationSettingsScaffold
    }

    item {
      ConversationHeader(
        recipient = state.recipient,
        name = state.recipient.getDisplayName(context),
        storyViewState = state.storyViewState,
        subhead = state.recipient.combinedAboutAndEmoji,
        showVerifiedBadge = state.recipient.showVerified,
        showSystemContactBadge = state.recipient.isSystemContact,
        badges = state.recipient.badges,
        onAvatarClick = { onEvent(IndividualSettingsEvent.AvatarClicked) },
        onBadgeClick = { onEvent(IndividualSettingsEvent.BadgeClicked(it)) },
        onNameClick = { onEvent(IndividualSettingsEvent.HeadlineClicked) },
        onAvatarViewCreated = onAvatarViewCreated
      )
    }

    // The internal-details row was removed on purpose: it is a debug screen this app does not ship.

    item {
      CallBar(
        state = state.callBar,
        enabled = !state.isDeprecatedOrUnregistered,
        isMuteMenuShown = state.dialog == Dialog.MuteMenu,
        onAddToStoryClick = {},
        onMessageClick = { onEvent(IndividualSettingsEvent.MessageClicked) },
        onVideoCallClick = { onEvent(IndividualSettingsEvent.VideoCallClicked) },
        onAudioCallClick = { onEvent(IndividualSettingsEvent.AudioCallClicked) },
        onMuteClick = { onEvent(IndividualSettingsEvent.MuteClicked) },
        onMuteDurationSelected = { onEvent(IndividualSettingsEvent.MuteDurationSelected(it)) },
        onMuteUntilCustomTimeClick = { onEvent(IndividualSettingsEvent.MuteUntilCustomTimeClicked) },
        onMuteMenuDismissed = { onEvent(IndividualSettingsEvent.DialogDismissed) },
        onSearchClick = { onEvent(IndividualSettingsEvent.SearchClicked) }
      )
    }

    item { Dividers.Default() }

    /* the app's own account screen, native, one tap from the chat's settings - the only place it
       opens from (his decision) */
    item {
      Rows.TextRow(
        text = stringResource(R.string.native_dash_title),
        icon = painterResource(R.drawable.symbol_person_circle_24),
        onClick = { NativeOwnerDashActivity.open(context) }
      )
    }

    /* the other party's account, native, right beside it: the name this account is shown by, the
       lock, the password - the screen that had no door since the page's bridge was deleted */
    item {
      Rows.TextRow(
        text = stringResource(R.string.native_peer_account_row),
        icon = painterResource(R.drawable.symbol_person_24),
        onClick = { NativePeerProfile.open(context) }
      )
    }

    // The call log was removed on purpose: this app has never placed a call, so there is nothing to list.

    if (!state.recipient.isBlocked) {
      item {
        DisappearingMessagesRow(
          lifespanSeconds = state.disappearingMessagesLifespan,
          enabled = !state.isDeprecatedOrUnregistered,
          onClick = { onEvent(IndividualSettingsEvent.DisappearingMessagesClicked) }
        )
      }
    }

    item {
      Rows.TextRow(
        text = stringResource(R.string.NicknameActivity__nickname),
        icon = painterResource(CoreUiR.drawable.symbol_edit_24),
        onClick = { onEvent(IndividualSettingsEvent.NicknameClicked) }
      )
    }

    item {
      ChatColorAndWallpaperRow(onClick = { onEvent(IndividualSettingsEvent.ChatColorAndWallpaperClicked) })
    }

    item {
      SoundsAndNotificationsRow(
        enabled = !state.isDeprecatedOrUnregistered,
        onClick = { onEvent(IndividualSettingsEvent.SoundsAndNotificationsClicked) }
      )
    }

    // The starred-messages row was removed on purpose: keeping messages is not part of this app.

    when (state.contactLinkState) {
      ContactLinkState.OPEN -> item {
        Rows.TextRow(
          text = stringResource(R.string.ConversationSettingsFragment__contact_details),
          icon = painterResource(R.drawable.ic_profile_circle_24),
          onClick = { onEvent(IndividualSettingsEvent.ContactDetailsClicked) }
        )
      }

      ContactLinkState.ADD -> item {
        Rows.TextRow(
          text = stringResource(R.string.ConversationSettingsFragment__add_as_a_contact),
          icon = painterResource(R.drawable.ic_plus_24),
          onClick = { onEvent(IndividualSettingsEvent.AddAsContactClicked) }
        )
      }

      ContactLinkState.NONE -> Unit
    }

    item {
      Rows.TextRow(
        text = stringResource(R.string.ConversationSettingsFragment__view_safety_number),
        icon = painterResource(R.drawable.symbol_safety_number_24),
        enabled = !state.isDeprecatedOrUnregistered,
        onClick = { onEvent(IndividualSettingsEvent.ViewSafetyNumberClicked) }
      )
    }

    sharedMediaSection(
      state = state.mediaRail,
      onEvent = { onEvent(IndividualSettingsEvent.MediaRailEvent(it)) }
    )

    // The badge section and the groups-in-common section were removed on purpose: donations and
    // groups are not part of this app.

    if (state.canModifyBlockedState) {
      item { Dividers.Default() }

      item {
        BlockRow(
          isBlocked = state.recipient.isBlocked,
          enabled = !state.isDeprecatedOrUnregistered,
          onClick = { onEvent(IndividualSettingsEvent.BlockClicked) }
        )
      }

      item {
        ReportSpamRow(
          enabled = !state.isDeprecatedOrUnregistered,
          onClick = { onEvent(IndividualSettingsEvent.ReportSpamClicked) }
        )
      }
    }
  }

  IndividualSettingsDialogs(
    state = state,
    onEvent = onEvent
  )
}

@Composable
private fun IndividualSettingsDialogs(
  state: IndividualSettingsState,
  onEvent: (IndividualSettingsEvent) -> Unit
) {
  when (state.dialog) {
    Dialog.Unmute -> UnmuteDialog(
      recipient = state.recipient,
      onConfirm = { onEvent(IndividualSettingsEvent.UnmuteConfirmed) },
      onDismiss = { onEvent(IndividualSettingsEvent.DialogDismissed) }
    )

    // The mute menu is a dropdown anchored to the call bar, so CallBar renders it rather than us.
    Dialog.MuteMenu, Dialog.None -> Unit
  }
}

@AllDevicePreviews
@Composable
private fun IndividualSettingsScreenPreview() {
  Previews.Preview {
    IndividualSettingsScreen(
      state = IndividualSettingsState(
        recipient = previewRecipient(1L, profileName = ProfileName.fromParts("Miles", "Morales"), about = "Just hanging around"),
        threadId = 1L,
        canModifyBlockedState = true,
        starredMessagesEnabled = true,
        selfHasGroups = true,
        allGroupsInCommon = listOf(previewRecipient(2L, groupName = "Spider Society")),
        callBar = CallBarState(
          isVideoAvailable = true,
          isAudioAvailable = true,
          isAudioSecure = true,
          isMuteAvailable = true,
          isSearchAvailable = true
        )
      ),
      onEvent = {},
      onNavigationClick = {},
      onAvatarViewCreated = {}
    )
  }
}
