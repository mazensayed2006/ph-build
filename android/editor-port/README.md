# Their image editor library, mid-port

Sources copied from Signal's `lib/image-editor` (org.signal.imageeditor, 40 Java files) plus three
shims of ours for things this app does not have:

- `org/signal/core/util/DimensionUnit.java` - their dp/sp conversion (core:util is not here).
- `org/signal/core/util/logging/Log.java` - their logger's shape over android.util.Log.
- `org/signal/core/util/BitmapExtensionsKt.java` - their `scaleWithAspectRatio`, the one extension
  the editor calls.

`UriGlideRenderer` is theirs with the Glide calls replaced by a BitmapFactory decode at the same
size limits (Glide is not in this sandbox's Gradle cache), and the renderer's async path kept.

## Still to do before this can compile

12 Kotlin files are not converted yet, so this directory is kept OUT of the Gradle source set
(`android/java` is the source dir; this is not). The build stays green while the port is finished.

To convert, from the same Signal commit:
ImageEditorTouchHandler.kt, RotationSnap.kt, RotationSnapListener.kt, SelectableRenderer.kt,
TappableRenderer.kt, SelectedElementGuideRenderer.kt, TrashRenderer.kt, FeatureSticker.kt,
AnalogClockStickerDrawable.kt, AnalogClockStickerRenderer.kt, DigitalClockStickerDrawable.kt,
DigitalClockStickerRenderer.kt.

Also needed: their fonts (Hatsuishi-Regular.otf, Inter-Medium.otf) in assets, the trash drawable
(ic_trash_white_24) that TrashRenderer.kt points at, and the EditorActivity that hosts
ImageEditorView with their toolbars' measurements.

When it compiles, move `org/` into `android/java/org/`.
