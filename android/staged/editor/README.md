# staged/editor - their image editor, held out of the build

Nothing here compiles. Their files, copied verbatim, waiting for the dependency work below.

## What is here (theirs)
- scribbles/ their whole editor UI: ImageEditorFragment (1089 lines), ImageEditorHudV2, RotationDialView,
  HSVColorSlider, BrushWidthPreviewView, TextEntryDialogFragment, StickerSelectResult, RemoveEmojiTextFilter
- photo/    their PhotoEditorFragment + PhotoEditorActivity, the "Edit photo" entry from the account page

## Already compiled in, and this is the good news
Their editor ENGINE is already in the tree and green: lib/image-editor, 52 files at
android/editor-port/org/signal/imageeditor/ - ImageEditorView, the renderers, the touch handler,
stickers, the crop/rotate sessions. So the drawing, the tools and the gestures are theirs already;
what is missing is the screen around them.

## What the screen needs, from their app module (each one is small; the list is the work)
R, animation/ResizeAnimation, attachments/AttachmentSaver, components/KeyboardEntryDialogFragment,
components/TooltipPopup, dependencies/AppDependencies, fonts/FontTypefaceProvider,
keyvalue/SignalStore, mediasend/v2/MediaAnimations, mms/PushMediaConstraints,
stickers/search/StickerSearchContract, util/MediaUtil, util/SaveAttachmentUtil,
util/SystemWindowInsetsSetter, util/customizeOnDraw, util/fragments/requireListener,
util/views/SimpleProgressDialog, util/visible

Two of those are host objects of the same family we have already answered four times
(AppDependencies, SignalStore) - those become ours, in one wiring file, named as ours.

## Order I would take it
1. Port the small util/ extensions and views (no dependencies of their own).
2. Port their font and animation helpers.
3. Answer AppDependencies and SignalStore as ours (only the members the editor touches).
4. Bring ImageEditorFragment and its HUD in, swap R, and host it in an activity of ours.
5. Wire: camera shot and gallery pick open it; its result goes back on the existing send path;
   the web #editor is removed in the same change.

## Rule the camera taught, to apply here
Read every default their composables and fragment arguments carry and decide each one explicitly,
and name every host answer as ours. Two of today's three camera faults were a default of theirs left
in place (captureMode) and a host answer never supplied (VIBRATE + the dependency objects).
