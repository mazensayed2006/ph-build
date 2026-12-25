# The model files that stand on the attachments package, ported

Stage 2 of `port/attachments`. Copied from Signal-Android `c05596c` (8.40.2), same snapshot as
stage 1. Six files, 1,760 lines, in their own package paths under `android/store-port-next/`, which
the app's source sets already carry.

| file | their path | lines |
| --- | --- | --- |
| `MessageRecord.java` | `database/model/MessageRecord.java` | 998 |
| `MmsMessageRecord.java` | `database/model/MmsMessageRecord.java` | 457 |
| `Mention.java` | `database/model/Mention.java` | 89 |
| `Quote.kt` | `database/model/Quote.kt` | 36 |
| `QuoteModel.kt` | `mms/QuoteModel.kt` | 70 |
| `AudioHash.kt` | `audio/AudioHash.kt` | 110 |
| **total** | | **1,760** |

## The only edits inside their files

The R repoint, in the two Java files: `import org.thoughtcrime.securesms.R;` becomes
`import com.devicehealth.app.R;`, and their fully-qualified `org.signal.core.ui.R.color.*` becomes
`com.devicehealth.app.R.color.*` (4 occurrences in each file, all in the call-summary colours). The
other four files are byte-identical to their source.

`Quote.kt` and `QuoteModel.kt` are the same files `main` parked in `d048f027`; `AudioHash.kt` is
byte-identical to the copy `port/bubbles` carries in `bubble-port`, so one of the two goes at merge.

## What is not here, and whose it is

- Their libsignal-service (no module or Java dependency here): `SignalServiceDataMessage`,
  `SignalServiceMessageLimits`, `DecryptedGroupUtil`, `ServiceIds`, `Money`, `FormatterOptions`, and
  their storage-service protos `DecryptedGroup` / `DecryptedGroupChange`.
- Their core library: `ServiceId` (+`ACI`), `SignalSymbols.Glyph`.
- Their emoji module: `EmojiProvider`, `EmojiSource`, `JumboEmoji`, `EmojiParser`.
- Their store layer, not yet on `main`: `MessageTypes`, `CollapsedState`, `CallTable`,
  `MessageTable.Status`, `documents/IdentityKeyMismatch`, `documents/NetworkFailure`,
  `payments/Payment`, `payments/CryptoValueUtil`, `recipients/Recipient`.
- On `port/bubbles` already: `MediaUtil`, `Slide`, `SlideDeck`, `TransferControls`,
  `GroupMigrationMembershipChange`, `ProfileName`, `DateUtils`, `GroupUtil`, `MessageRecordUtil`,
  `SignalE164Util`, `Contact`, `LinkPreview`, `PollRecord`, `QuoteMissingState`.

The `databaseprotos.*` and `org.signal.archive.proto.*` imports are generated from
`android/protowire` by the app's own wire build, as their build generates them.

So the stage does not compile on its own either; it needs stage 1 plus the store and libsignal-service
work above.
