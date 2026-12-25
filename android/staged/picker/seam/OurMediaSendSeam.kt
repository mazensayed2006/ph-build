package org.signal.mediasend

/*
 * OURS, not theirs.
 *
 * Their picker screens talk to the rest of their media-send flow through three things that live in
 * their app module and in the rest of their feature module: a flow state, a flow event, and a
 * dependency object. None of that is being ported - we are porting the picker, not their send flow.
 * This file is the whole of what their picker actually touches, kept to exactly those members:
 *
 *  - MediaSendFlowState: the selection, the single recipient, and the "selection was refused" flag.
 *    Their view model reads these three and nothing else (MediaSelectViewModel.kt:71,77,98,108).
 *  - MediaSendFlowEvent: the six events their select screen raises.
 *  - MediaSendDependencies: only the repository accessor, because that is the one thing their view
 *    model asks it for (MediaSelectViewModel.kt:55) - and ours hands it a MediaStore repository.
 *
 * Their own files are untouched; this file is named as ours in its header and in the report.
 */

import org.signal.core.models.media.Media

/** The part of their flow state the picker reads. Ours. */
internal data class MediaSendFlowState(
  val selectedMedia: List<Media> = emptyList(),
  val recipientId: MediaRecipientId? = null,
  val isSelectionRejected: Boolean = false
)

/** The events their select screen raises. Ours, reduced to the ones it emits. */
internal sealed interface MediaSendFlowEvent {
  data class AddMedia(val media: Set<Media>) : MediaSendFlowEvent
  data class RemoveMedia(val media: Set<Media>) : MediaSendFlowEvent
  data class SetFocusedMedia(val media: Media) : MediaSendFlowEvent
  data class ReorderSelectedMedia(val fromIndex: Int, val toIndex: Int) : MediaSendFlowEvent
  data class ShowSnackbar(val snackbar: SnackbarEvent) : MediaSendFlowEvent
  data class NavigateToFiles(val mediaFolder: org.signal.core.models.media.MediaFolder?) : MediaSendFlowEvent
  data object NavigateToCamera : MediaSendFlowEvent
  data object NavigateToEdit : MediaSendFlowEvent
  data object NavigateBackFromSelect : MediaSendFlowEvent
  data object SelectionRejectionShown : MediaSendFlowEvent
}

/**
 * Ours. Their feature module reads its repository from this object; we set it once, from the host,
 * to our MediaStore implementation. Nothing else of theirs is exposed through it.
 */
internal object MediaSendDependencies {
  @Volatile
  private var repository: MediaSendRepository? = null

  fun install(repo: MediaSendRepository) {
    repository = repo
  }

  val mediaSendRepository: MediaSendRepository
    get() = repository ?: error("MediaSendDependencies not installed")
}
