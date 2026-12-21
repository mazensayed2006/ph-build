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

## What the first compile attempt proved (2.9.83 tree, reverted to stay green)
Copying these into ui-port/org/signal/mediasend/ and building gave a short, concrete list:

1. Their Media/MediaFolder/TransformProperties need two things we do not have yet:
   - id 'org.jetbrains.kotlin.plugin.parcelize' in android/app/build.gradle (they are @Parcelize)
   - com.fasterxml.jackson.core:jackson-databind:2.12.0 (their pin, libs.versions.toml:185) for
     @JsonProperty on TransformProperties
   With those two added, their three model files compile clean. Also copy
   core/util/src/main/java/org/signal/core/models/UriSerializer.kt, which Media.kt imports.

2. MediaSelectViewModel already takes the repository as a constructor parameter:
   `repository: MediaSendRepository = MediaSendDependencies.mediaSendRepository`
   (MediaSelectViewModel.kt:55). So our host passes our MediaStore implementation and their screen
   never asks the global. That is the seam, and it is one argument.

3. MediaSendDependencies (their file) drags their whole app media pipeline: PreUploadRepository,
   ExoPlayerPool, BlobProvider, MediaSendQrRepository, MediaInputFactory. We do not have and do not
   want those for a picker. Options, in order of preference:
   (a) trim their MediaSendDependencies to the one accessor the picker uses (mediaSendRepository),
       declared as ours in the header, or
   (b) drop that file and give the view model its repository from our host only.
   Nothing else in the select screen touches the global.

4. MediaSendFlowEvent references SentMediaQuality (core/util-jvm, port it) and screens/edit
   (their editor state), so the flow-state types need the same treatment: either port
   SentMediaQuality + the small editor-state type, or trim the event to what the select screen emits
   (AddMedia, RemoveMedia, NavigateToFiles, SetFocusedMedia, SelectionRejectionShown).

5. Their media-send resources are already in our res (4 layouts, 2 drawables, values/strings as
   mediasend_strings.xml, 103 strings) and they link fine: the failed attempt got past resource
   linking and died in Kotlin compile, which proves the resources are complete for these files.
