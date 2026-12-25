# MediaEditScreen port — state as of 21 Dec, 12:30

Their screen: `feature/media-send/src/main/java/org/signal/mediasend/screens/edit/` (MediaEditScreen 775,
ImageController 897, image/ 16 files 2,426, video/ their trim). Proof of identity: their own reference render
`feature/media-send/src/screenshotTestDebug/reference/.../MediaEditScreenImagePreview_phone portrait (night)_cc3c9530_0.png`
matches the user's screenshot button for button.

The five buttons (ImageEditorToolbar.kt:82-105 + MediaEditorToolbar.kt:126-156):
CropRotate -> beginCropAndRotateEdit; BrushPen -> beginDrawEdit; QualityHigh/QualityHighSlash; Save; AlbumPlus.

## Error trajectory (compiles run, tree kept green after each session)
395 (whole set) -> 308 -> 241 -> 219 -> 146 (video out) -> 122 -> 102 -> 85 (video out) -> 89 (video in)

Image half at the last run: about 10 errors (MediaEditSummaryPill 5, TranscodingConfig 3, misc).
Video half: about 67, all needing lib/video's player: VideoPlayer, VideoThumbnailsExtractor,
MediaSendDependencies.exoPlayerPool / mediaInputFactory. lib/video's *capture* side came in with the
camera port; the *player* side is not in our tree.

## Files in this staging dir
- org/signal/mediasend/: EditorState.kt (theirs), VideoTrimData.kt (theirs), MediaRecipientId.kt,
  MediaSendFlowActivityContract.kt, MediaSendRecipient.kt (theirs), MediaConstraints.java (OURS),
  MediaSendDependencies.kt (OURS: application + a five-member mediaSendRepository of constants),
  test/TestTags.kt (theirs)
- org/signal/mediasend/screens/: MediaSendMetrics.kt (theirs), edit_work/ (the whole edit set, theirs,
  with our declared edits: module R -> our R; MediaEditState.withParentState removed because their
  MediaSendFlowState is their send flow, which we do not port; MediaEditViewModel deleted for the same
  reason)
- org/signal/core/models/media/SentMediaQuality.kt, org/signal/core/util/ParcelableCompat.kt (OURS)
- org/thoughtcrime/securesms/video/: TranscodingConfig.kt, VideoConstants.kt,
  NullableCharSequenceParceler.kt (theirs, from lib/video)

## Next steps
1. Bring lib/video's player (VideoPlayer + VideoThumbnailsExtractor) OR cut the video branch of
   MediaEditScreen for the first milestone (declared edit) and land the photo screen.
2. Write the host: our state builder (MediaEditState directly, no flow), our event handler
   (send -> back to the chat), a ComposeView activity, and route the capture path to it.
3. Hide any toolbar button that is not wired yet, per his no-dead-controls rule.

## Host and routing (21 Dec, evening)

- Their screen is now the capture destination. `java/com/devicehealth/app/MediaEditActivity.kt` (OURS) builds
  `MediaEditState` for one picture, wraps the screen in their `SignalTheme`, and answers its events: Next renders
  the model and hands the JPEG back to our chat, Back cancels, Save writes to Pictures/Device Health, Add media
  opens the phone gallery and adds the pick with its own model, quality toggles the state.
- `MainActivity.openEditor` routes to `MediaEditActivity`; `ActivityNotFoundException` falls back to the old
  `EditorActivity`, which stays in the tree off the capture path.
- `AndroidManifest.xml` declares `.MediaEditActivity` (the first shipped build threw ActivityNotFoundException
  because it was missing).
- The activity installs `OurCameraWiring` and `MediaSendDependencies` itself: it can be opened from the gallery
  with neither the camera nor the old editor having run.
- Declared edits to their files: `AddAMessageRow.kt` (message pill behind `SHOW_MESSAGE_PILL = false`) and
  `MediaEditScreen.kt` (`canScheduleSend = false`), both because the caption, sticker and scheduling belong to our
  chat, which cannot answer them yet.
- Live builds: 2.9.99/119 first routing, 2.9.100/120 with Add media wired, 2.9.102/122 with the manifest fix,
  2.9.103/123 with the dependency install.
