# Their attachments package, ported

Copied from Signal-Android `c05596c` (8.40.2), their `org.thoughtcrime.securesms.attachments`
package: sixteen files, 1,656 lines. Nothing here is drawn, rewritten or approximated.

It sits at their own package path, `android/store-port-next/org/thoughtcrime/securesms/attachments/`,
in the store tree the app's source sets already carry, so this branch needs no build change.

## The files

| file | lines |
| --- | --- |
| `ArchivedAttachment.kt` | 105 |
| `Attachment.kt` | 173 |
| `AttachmentCreator.kt` | 47 |
| `AttachmentExtensions.kt` | 98 |
| `AttachmentMetadata.kt` | 19 |
| `AttachmentSaver.kt` | 234 |
| `AttachmentUploadUtil.kt` | 132 |
| `Cdn.kt` | 57 |
| `DatabaseAttachment.kt` | 195 |
| `InvalidAttachmentException.kt` | 14 |
| `LocalBackupKey.kt` | 19 |
| `LocalStickerAttachment.kt` | 79 |
| `PointerAttachment.kt` | 202 |
| `TombstoneAttachment.kt` | 108 |
| `UriAttachment.kt` | 123 |
| `WallpaperAttachment.kt` | 51 |
| **total** | **1,656** |

## The only edit inside their files

One line, in `AttachmentSaver.kt` (line 26): their `import org.thoughtcrime.securesms.R` becomes
`import com.devicehealth.app.R`, because this app has one R. The other fifteen files are
byte-identical to their source, and no file differs in any other way.

Their copyright headers stay, as they do in every earlier port: they are the AGPL notice, not a
brand surface. The package carries no brand string and no resource of its own. One resource *key* it
reads still has their name in it (`AttachmentSaver__signal_needs_the_storage_permission_in_order_to_write_to_external_storage_but_it_has_been_permanently_denied`),
because the key is theirs and the file is verbatim; the string behind it, on `port/save-share`, names
the app.

## Why this path

`main` removed two of these files in `d048f027` ("park Attachment, DatabaseAttachment ... until their
table and protos land") and parked `SlideDeck` and `PartAuthority` behind them. They were removed
from exactly this directory, and `../store-port-next` is already in both `java.srcDirs` and
`kotlin.srcDirs` (`android/app/build.gradle`), so the package goes back where it came from and no
file outside this directory is touched.

## What it resolves against today

Present in the tree: their `BlurHash`, `AttachmentId`, `TransformProperties`, `Permissions`,
`StorageUtil`, `Base64`, `ParcelUtil`, `Util`, `UuidUtil`, `Log`, `StickerLocator`, our
`AttachmentTable`, our `SignalStore` host object, and the protobuf `DataMessage` and
`AttachmentPointer` their wire build generates.

## What is still missing, and whose it is

- Their libsignal-service, which is not a module of this app and has no Java dependency here:
  `SignalServiceAttachment` (+`ProgressListener`), `SignalServiceAttachmentStream`,
  `SignalServiceAttachmentRemoteId`, `AttachmentPointerUtil`, `AttachmentCipherStreamUtil`,
  `InvalidMessageStructureException`, `PaddingInputStream`.
- Their blurhash module: `BlurHashEncoder` (only `BlurHash` is here).
- Their core library: `StickerRecord`, `SignalDispatchers`, and the `orNull` and `toByteArray`
  extensions.
- Their store and model layer: `database/MediaTable`, `database/model/MmsMessageRecord` (the model
  stage brings it), `util/SaveAttachmentUtil` (`port/save-share`), `util/MediaUtil`,
  `mms/StickerSlide`, `audio/AudioHash` and `components/ProgressCardDialogFragment` with its
  generated `ProgressCardDialogFragmentArgs` (all four on `port/bubbles`), `mms/PartAuthority`
  (parked on `main`).
- `AttachmentSaver`'s resources: `layout/dialog_save_attachment`, `id/checkbox`,
  `string/AttachmentSaver__save_to_phone`, `string/save`,
  `plurals/AttachmentSaver__this_media_will_be_saved`,
  `plurals/ConversationFragment_saving_n_attachments_to_sd_card` and the permission string above.
  `port/save-share` carries them in `android/share-res`, and carries its own copy of
  `AttachmentSaver.kt` with the same R edit: at merge one of the two copies goes.

So the package does not compile on its own; it is the base the two parked files and the model stage
stand on.

## The two parked Java files

`SlideDeck.java` (163 lines) and `PartAuthority.java` (253) are byte-identical to their source in
`port/global-search`'s `store-port-next`, and neither is restored here, because both live in `mms/`,
outside this package. Restoring them still would not build:

- `SlideDeck` also imports `util/MediaUtil`, which is on `port/bubbles` and not on `main`.
- `PartAuthority` also needs `PartAuthorityUris`, `AvatarPickerStorage`, `SignalDatabase`,
  `AppDependencies`, `EmojiFiles` and `PartProvider`, none of which are on `main`.
