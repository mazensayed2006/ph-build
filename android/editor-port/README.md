# Their image editor library, ported

Sources from Signal's `lib/image-editor` (org.signal.imageeditor, 52 files: 40 Java and 12 Kotlin),
compiled into this app as they are. The Kotlin plugin is in the build precisely so their Kotlin
files do not have to be rewritten.

## What is theirs, unedited

- All 52 files under `org/signal/imageeditor/`.
- `org/signal/core/util/DimensionUnit.java`, `BitmapExtensions.kt`, `JavaTimeExtensions.kt` and
  `org/signal/core/util/logging/{Log,NoopLogger,CompoundLogger}.kt`: their own core:util sources,
  copied verbatim, because the editor calls into them and core:util is not a module of this app.
- Their resources: the clock faces and hands, the crop and oval guide dimensions and colours
  (`res/drawable/clock_*`, `res/values/crop_area_renderer.xml`), and `ic_trash_white_24`.

## What is ours, and why

- The R repoint: their library has its own `R`, and this app has one `R`, so seven files import
  `com.devicehealth.app.R` instead of `org.signal.imageeditor.R` / `org.signal.core.util.R`. That is
  the only edit inside their files, and it is an import line.
- Glide: theirs pins 5.0.9 through `lib:glide`, and 5.0.9 refuses to build below API 37; this
  sandbox has SDK 34, so the build uses 4.16.0. `UriGlideRenderer` is theirs unmodified except that
  `load(decryptable ? new DecryptableUri(uri) : uri)` became `load(uri)`, because DecryptableUri is
  part of their `lib:glide` and our URIs are plain content and file URIs.

## Build wiring

- `build.gradle`: `org.jetbrains.kotlin.android` 2.2.20 (the version their repo pins).
- `app/build.gradle`: Kotlin plugin, `kotlin.srcDirs` includes this directory, `jvmTarget 1.8` to
  match the Java tasks, and the Glide and appcompat dependencies the library needs.

## Still to do

The `EditorActivity` that hosts `ImageEditorView` with their toolbars' measurements, the camera and
picker entry points, the send path, and removing the web `#editor` from the page.
