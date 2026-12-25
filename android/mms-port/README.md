# Their `mms` package, ported

Copied from `signalapp/Signal-Android` at `c05596c` (8.40.2), their `org.thoughtcrime.securesms.mms` package: **28 of its 29 files, 3,136 of its 3,206 lines**. Nothing here is drawn, rewritten or approximated.

## Where it sits

`android/mms-port/org/thoughtcrime/securesms/mms/`, their own package path, following the rule in `android/MERGE-NOTES.md`: a ported package lands in its own `android/<layer>-port/` directory and is **not** in `java.srcDirs` or `kotlin.srcDirs` until its dependency set compiles. No file outside this directory is touched.

## What it is

Their message model and helpers: `Slide` and its subclasses (`AudioSlide`, `ImageSlide`, `VideoSlide`, `GifSlide`, `StickerSlide`, `TextSlide`, `LocationSlide`, `DocumentSlide`, `ViewOnceSlide`, `MmsSlide`), `SlideDeck`, `SlideFactory`, `AttachmentManager`, `OutgoingMessage`, `IncomingMessage`, `MessageGroupContext`, the quote model (`QuoteModel`, `QuoteId`, `QuoteMissingState`), `PartAuthority`, `PartUriParser`, `MediaStream`, `PushMediaConstraints`, `TranscodingConfigProvider`, `WebpPaddingRemover` and `MmsException`.

## The files

| file | lines |
| --- | --- |
| `AttachmentManager.java` | 384 |
| `AudioSlide.java` | 101 |
| `DocumentSlide.java` | 31 |
| `GifSlide.java` | 54 |
| `ImageSlide.java` | 84 |
| `IncomingMessage.kt` | 119 |
| `LocationSlide.java` | 40 |
| `MediaStream.java` | 70 |
| `MessageGroupContext.java` | 204 |
| `MmsException.java` | 60 |
| `MmsSlide.java` | 22 |
| `OutgoingMessage.kt` | 513 |
| `PartAuthority.java` | 253 |
| `PartUriParser.kt` | 16 |
| `PushMediaConstraints.java` | 167 |
| `QuoteId.java` | 75 |
| `QuoteMissingState.kt` | 24 |
| `Slide.java` | 264 |
| `SlideClickListener.java` | 7 |
| `SlideDeck.java` | 163 |
| `SlideFactory.java` | 201 |
| `SlidesClickedListener.java` | 9 |
| `StickerSlide.java` | 57 |
| `TextSlide.java` | 22 |
| `TranscodingConfigProvider.kt` | 55 |
| `VideoSlide.java` | 81 |
| `ViewOnceSlide.java` | 26 |
| `WebpPaddingRemover.kt` | 34 |

## Declared edits

9 lines in 5 files. Every other file in this directory is byte identical to their source, copyright headers included, as every earlier port here keeps them.

- 5 import lines: their `org.thoughtcrime.securesms.R` and `org.thoughtcrime.securesms.BuildConfig` are this app's `com.devicehealth.app.R` and `com.devicehealth.app.BuildConfig`, because this app has one of each.
- 4 resource references: keys that carried their brand in the name, renamed. `RESOURCES.md` lists them under the new names for the res stage.

| file | line | theirs | here |
| --- | --- | --- | --- |
| `AttachmentManager.java` | 53 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `AttachmentManager.java` | 122 | `documentView.getBackground().setColorFilter(ContextCompat.getColor(context, R.color.signal_background_secondary), PorterDuff.Mode.MULTIPLY);` | `documentView.getBackground().setColorFilter(ContextCompat.getColor(context, R.color.background_secondary), PorterDuff.Mode.MULTIPLY);` |
| `AttachmentManager.java` | 260 | `.withPermanentDenialDialog(fragment.getString(R.string.AttachmentManager_signal_requires_the_external_storage_permission_in_order_to_attach_photos_videos_or_audio))` | `.withPermanentDenialDialog(fragment.getString(R.string.AttachmentManager_requires_the_external_storage_permission_in_order_to_attach_photos_videos_or_audio))` |
| `AttachmentManager.java` | 269 | `.withPermanentDenialDialog(fragment.getString(R.string.AttachmentManager_signal_requires_contacts_permission_in_order_to_attach_contact_information))` | `.withPermanentDenialDialog(fragment.getString(R.string.AttachmentManager_requires_contacts_permission_in_order_to_attach_contact_information))` |
| `AttachmentManager.java` | 284 | `.withPermanentDenialDialog(fragment.getString(R.string.AttachmentManager_signal_requires_location_information_in_order_to_attach_a_location))` | `.withPermanentDenialDialog(fragment.getString(R.string.AttachmentManager_requires_location_information_in_order_to_attach_a_location))` |
| `AudioSlide.java` | 26 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `ImageSlide.java` | 30 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `StickerSlide.java` | 11 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |
| `VideoSlide.java` | 27 | `import org.thoughtcrime.securesms.R;` | `import com.devicehealth.app.R;` |

### The renamed resource keys

| their key | here | what their string or resource says |
| --- | --- | --- |
| `signal_background_secondary` | `background_secondary` | colour alias, `@color/signal_colorSurface1` |
| `AttachmentManager_signal_requires_the_external_storage_permission_in_order_to_attach_photos_videos_or_audio` | `AttachmentManager_requires_the_external_storage_permission_in_order_to_attach_photos_videos_or_audio` | "Signal requires the Storage permission in order to attach photos, videos, or audio, but it has been permanently denied..." |
| `AttachmentManager_signal_requires_contacts_permission_in_order_to_attach_contact_information` | `AttachmentManager_requires_contacts_permission_in_order_to_attach_contact_information` | "Signal requires Contacts permission in order to attach contact information, but it has been permanently denied..." |
| `AttachmentManager_signal_requires_location_information_in_order_to_attach_a_location` | `AttachmentManager_requires_location_information_in_order_to_attach_a_location` | "Signal requires Location permission in order to attach a location, but it has been permanently denied..." |

## Brand

Nothing user facing inside the code still names their brand. The three `AttachmentManager` permission strings and the one colour were renamed (table above); their bodies live in `res` and the res stage owns them.

## What it resolves against today

309 imports in all. 133 are platform (android, androidx, java, kotlin). 3 are third party libraries. 104 resolve to their code that is already somewhere in this tree.

## What is still missing

67 imports point at their code that is not in this tree yet (one of them is this app's own generated `R`, which the tree does not hold as a source file).

| area | classes | examples |
| --- | --- | --- |
| `org.thoughtcrime.securesms` | 32 | AudioView, BodyRangeList, CanNotSendPaymentDialog, Contact, CreatePaymentFragmentArgs |
| `org.signal.core` | 6 | ACI, ExpiringProfileCredentialUtil, Listener, ServiceId, limit |
| `org.signal.storageservice` | 3 | DecryptedGroup, DecryptedGroupChange, DecryptedMember |
| `org.whispersystems.signalservice` | 3 | DataMessage, GroupContext, GroupContextV2 |
| `org.signal.libsignal` | 2 | GroupMasterKey, InvalidInputException |
| `org.signal.remoteconfig` | 1 | RemoteConfig |

`SlideDeck` and `PartAuthority` are the two files `android/MERGE-NOTES.md` says go back last because they pull the whole store layer in (`Attachment`, `Quote`, `MediaUtil`). They are part of their package, so they are ported here byte for byte; the wiring order is the deployer's.

## Resources

Every resource reference that resolves through this app's `R` is listed in `RESOURCES.md` next to this file, under the names this port uses.

## Duplicates

- `QuoteModel.kt` is **not** copied here. It is already at `android/mms-port/org/thoughtcrime/securesms/mms/QuoteModel.kt`, byte identical to their file, from the earlier `mms-port` branch. It is this directory's copy; no second one was made.
- `PushMediaConstraints.java` also sits twice under `android/staged/editor/`: `fragment/org/thoughtcrime/securesms/mms/` is byte identical to theirs, `porting/...` is an edited copy. `staged/` is in no source set, so neither is compiled. The copy here is the one that counts; delete both at wiring time, the same call `database-port` made for the `store-port` copies.

## Deployer steps

1. Add `../mms-port` to `java.srcDirs` and `kotlin.srcDirs` in `android/app/build.gradle`, in the same step as this package's dependency set, per the wiring order in `MERGE-NOTES.md`.
2. Delete the two staged `PushMediaConstraints.java` copies under `android/staged/editor/`.

## It does not compile in this tree yet

It is this layer without the layers it stands on, so it cannot compile. That is why it sits outside the source sets, the rule this repo already follows for every ported package.
