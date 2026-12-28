/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.conversation.shared

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.res.stringResource
import org.signal.core.ui.compose.Dividers
import org.signal.core.ui.compose.Rows
import org.signal.core.ui.compose.Texts
import org.signal.uicomponents.recentmediarail.RecentMediaRail
import org.signal.uicomponents.recentmediarail.RecentMediaRailEvents
import org.signal.uicomponents.recentmediarail.RecentMediaRailState
import com.devicehealth.app.R

/**
 * The shared media rail, which every conversation type shows. Its "see all" row is gone: the
 * overview behind it is not in this build.
 *
 * Dropped entirely once we know the chat has no media at all -- until then the rail keeps its space, so media arriving
 * later doesn't shove the rest of the screen down.
 */
fun LazyListScope.sharedMediaSection(
  state: RecentMediaRailState,
  onEvent: (RecentMediaRailEvents) -> Unit
) {
  if (!state.visible) {
    return
  }

  item { Dividers.Default() }

  item { Texts.SectionHeader(text = stringResource(R.string.recipient_preference_activity__shared_media)) }

  item {
    RecentMediaRail(
      state = state,
      onEvent = onEvent
    )
  }

  /* OURS: THE SEE-ALL ROW IS BACK.

     It was removed when the screen behind it listed nothing - a row that opens an empty grid is
     worse than no row. That screen lists real media now: one tile per picture (deduplicated on read
     by the blob, not the filename), four small squares to a row, grouped under the day it was sent.
     So the rail stops being a dead end: the row under it opens everything.

     The event is their own: `RecentMediaRailEvents.SeeAllClicked` -> `RecentMediaRailAction
     .OpenAllMedia` -> `ConversationSettingsAction.ShowMediaOverview(threadId)` -> the activity. Only
     the row that emits it was missing. */
  item {
    Rows.TextRow(
      text = stringResource(R.string.conversation__menu_view_all_media),
      onClick = { onEvent(RecentMediaRailEvents.SeeAllClicked) }
    )
  }
}
