# Their album picker (feature/media-send) - staged, not compiled

Copied from /workspace/signal @ c05596c, `feature/media-send/src/main/java/org/signal/mediasend/`:

- `screens/select/`: MediaSelectScreen.kt (757), MediaSelectViewModel.kt (238), MediaSelectState.kt (55),
  MediaSelectScreenEvents.kt (51), MediaSelectPagingSource.kt (78), MediaPermissions.kt (37),
  MediaPermissionController.kt (105)
- `gallery/PagedMediaGrid.kt` (354)

## What it needs before it can compile (from its imports)

Their code, not yet in our tree:
- `org.signal.core.models.media.MediaFolder` (lib/storage or core models)
- `org.signal.core.ui.compose.list.*`: DragSelectEvent, DragToSelectState, dragToSelect,
  rememberDragToSelectState, rememberReorderBuffer, rememberReorderableListState, reorderableList,
  ReorderableItem
- `org.signal.core.ui.permissions.Permissions` (their permissions helper)
- `org.signal.glide.compose.GlideImage` (their Glide compose integration)
- `org.signal.mediasend.MediaSendRepository` (their interface; their app answers it with a
  MediaRepository paging over MediaStore - that implementation is the real work)
- `org.signal.mediasend.MediaSendFlowState` / `MediaSendFlowEvent` (we removed the flow; the picker's
  host will answer these from our own state, as the edit screen's host does)
- `org.signal.mediasend.screens.shared.*` (NextButton, SelectedMediaThumbnailImage, chatColorFor) and
  `screens.edit.rememberPreviewMedia` - already ported with the edit screen
- paging 3 (`androidx.paging`) and glide-compose in app/build.gradle

## Plan, in order

1. Their MediaSendRepository interface + our implementation of it over MediaStore (paging source),
   plus MediaFolder. Compile.
2. Their core:ui list helpers + glide-compose, then PagedMediaGrid drawing an empty grid.
3. MediaSelectScreen drawing with our host: state, events, and the confirm action handing the chosen
   list back to MediaEditActivity, which only adds what it is given.
4. Route entry points: AlbumPlus in the edit screen first, then the page's gallery paths, then the
   attachment sheet's Gallery tile when the sheet itself is ported.
