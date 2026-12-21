# staged/picker - their media picker, held out of the build

Nothing in this directory compiles. It is their files, copied verbatim, waiting for the seam so the
tree stays green while the picker is wired.

## What is here (theirs, unchanged)
- select/    their MediaSelectScreen (757), MediaSelectState, MediaSelectViewModel, MediaSelectPagingSource, MediaSelectScreenEvents, MediaPermissions, MediaPermissionController
- gallery/   their PagedMediaGrid
- shared/    their NextButton, SelectedMediaThumbnailImage, RecipientChatColor
- module/    their MediaSendRepository (an interface), MediaSendDependencies (host object), MediaSendFlowState, MediaSendFlowEvent, SnackbarEvent, MediaRecipientId, MediaSendMetrics
- models/    their core.models.media Media, MediaFolder, TransformProperties

## The seam (ours, to write)
Their MediaSendRepository is an interface with exactly the shape our MediaStore query already has:
getFolders(), getMediaCount(bucketId), getMediaPage(bucketId, offset, limit), plus an observe call.
So their screen, their view model and their paging source stay theirs, and ours is one
MediaStore-backed implementation of that interface plus MediaSendDependencies.Provider - the same
shape as OurCameraWiring: their screen, our source.

## Still needed before it compiles
- core.models.UriSerializer (core/util, for their Parcelable/Serializable Media)
- their core:ui compose pieces the screen imports (Scaffolds, DropdownMenus, Snackbars, SignalIcons,
  list/ReorderableItem, list/rememberReorderableListState, EventDrivenViewModel, AllDevicePreviews,
  permissions/PermissionDeniedSheet)
- their media-send resources (module R)
