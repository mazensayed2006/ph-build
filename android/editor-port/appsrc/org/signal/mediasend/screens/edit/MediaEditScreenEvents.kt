/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.mediasend.screens.edit

import android.net.Uri
import org.signal.core.models.media.Media
import org.signal.core.models.media.SentMediaQuality
import org.signal.mediasend.screens.edit.image.BrushTool
import org.signal.mediasend.screens.edit.video.trim.VideoTrimBarAction
import org.signal.mediasend.screens.edit.video.trim.VideoTrimBarEvents
import org.signal.mediasend.screens.edit.video.trim.VideoTrimBarPreview
import org.signal.mediasend.screens.edit.video.trim.VideoTrimBarState

sealed interface MediaEditScreenEvents {

  /* OURS, and it is a removal: their ParentStateChanged carries their MediaSendFlowState, the state
     of their send flow. That flow is not ported - our chat owns sending - so the host builds this
     screen's state directly and there is no parent state to merge. Everything else in this file is
     theirs. */

  data class RemoveMedia(val media: Media) : MediaEditScreenEvents
  data class FocusedMediaChanged(val media: Media) : MediaEditScreenEvents
  data class ReorderSelectedMedia(val fromIndex: Int, val toIndex: Int) : MediaEditScreenEvents
  data class AddMessageClick(val startWithEmojiKeyboard: Boolean = false) : MediaEditScreenEvents
  data object StickerClick : MediaEditScreenEvents
  data object NextClick : MediaEditScreenEvents
  data class ScheduleSendClick(val option: ScheduleSendOption) : MediaEditScreenEvents
  data object NavigateBack : MediaEditScreenEvents
  data object NavigateToGallery : MediaEditScreenEvents
  data class SetMediaQuality(val quality: SentMediaQuality) : MediaEditScreenEvents
  data object ToggleViewOnce : MediaEditScreenEvents
  data class BrushWidthChanged(val tool: BrushTool, val fraction: Float) : MediaEditScreenEvents
  data class ToggleBlurFaces(val enabled: Boolean) : MediaEditScreenEvents
  data object SaveMedia : MediaEditScreenEvents
  data object ToggleVideoMuted : MediaEditScreenEvents

  /** Something for the video trim bar, from the bar itself or from the player feeding it. */
  data class TrimBarEvent(val event: VideoTrimBarEvents) : MediaEditScreenEvents

  data class TrimBarStateChanged(val state: VideoTrimBarState) : MediaEditScreenEvents

  data class TrimBarPreviewsChanged(val previews: Map<Uri, VideoTrimBarPreview>) : MediaEditScreenEvents

  data class TrimBarAction(val action: VideoTrimBarAction) : MediaEditScreenEvents
}
