# Merge notes — what the deployer must do for each ported branch

Every branch below adds only its own directories and touches no shared file. The deployer adds the
source directories, the dependencies and the manifest entries, then builds.

## port/bubbles (their conversation item, 1,473 files)
- `../bubble-port` in `java.srcDirs` and `kotlin.srcDirs`, `../bubble-res` in `res.srcDirs`.
- Dependencies: kotlinx-coroutines, kotlinx-collections-immutable, kotlinx-serialization, parcelize,
  arrow-core, okio, dnsjava, xerial sqlite, materialishprogress, lottie, media3, glide, emoji2.
- Their theme governs the chat surfaces; ours stays on the health, lock and profile screens.
- Declared edits in their ConversationItem: the entry points to their stories, payments and
  verify-identity screens are removed (his decision, «شيل الزرار»). Each removal is marked in the
  file with its line and the reason.

## port/thumbnail (2,037 lines + 25 resources)
- `../thumbnail-port` in both source sets, `../thumbnail-res` in `res.srcDirs`.
- Their thumbnail is used in two places by his decision: the chat bubble and the profile media grid.

## port/profile (their edit-profile screen, 31 + 6 files)
- `../profile-port` in both source sets; `com.devicehealth.app.OurProfileHost` in the manifest, not
  exported; one bridge method `openProfile()` from the settings sheet's «الحساب المرتبط» row.
- Declared edits: the About row and the Badges row are removed from their screen, their badge and
  about routes are removed from their navigation, and one row of ours (account password) is added.
- `OurProfileHost.kt` is ours and is deleted the moment their own EditProfileActivity compiles.

## port/save-share (16 files, 2,582 lines)
- `../share-port` in both source sets, `../share-res` in `res.srcDirs`.
- Dependencies: navigation safeargs 2.9.8 and navigation-fragment-ktx 2.9.8.
- Manifest: their MediaViewerActivity and ShareActivity with their intent filters.
- Do not duplicate ProgressCard, ProgressCardDialogFragment and ShareActivity (already in
  port/bubbles). Delete the old AttachmentSaver and SaveAttachmentUtil copies in `staged/editor`.
- Declared edit: their save folder and their permission dialog name the app, not Signal.

## Our own page pieces that their screens will replace
- The peer profile is ours today. Its pencil opens a small sheet that edits the peer's display name
  and username through `/api/manage/peer`. **When their 1:1 conversation settings lands, the pencil
  becomes their edit entry and the sheet goes** — the pencil must not stay ours by accident.
- The account-password block on the peer profile is ours and stays ours; it moves inside their
  screen as a row when it arrives, the same shape as the password row on their edit-profile screen.
- The drawn media viewer (`vp-*` and `mv-*` in the page) comes off the path once their viewer is
  hosted; their viewer needs their model layer, which is the deployer's store port.

## The rule for every port from here (deployer)

A ported package lands in its own directory at `android/<layer>-port/`, which is **not** in
`java.srcDirs` or `kotlin.srcDirs`. It is wired the day its whole dependency set compiles, never
before. `android/store-port-next` is compiled, so anything dropped there must compile on its own;
that is why the packages below live outside it.

## Parked in main today, and what each still needs

- `attachments-port` (17 files, 1,746 lines) — needs MediaUtil (app util), AttachmentTable
  (database), the audio package, and the `asPointer` extension.
- `audio-port` (14 files, 1,887 lines) — needs MediaUtil, the wire protos (already generated) and
  SignalServiceMessageLimits from libsignal-service.
- `avatar-port` (90 files, 5,924 lines, resources in `avatar-res`) — needs the database and the
  media layer.
- `dependencies-port` (15 files, 2,141 lines) — needs network, libsignal-service and the singletons
  its graph wires; it compiles only when those exist.

## Wiring order

core/util and emoji, then network, then libsignal-service, then app util and the database package,
then the model files, then attachments, audio, avatar and dependencies together. `SlideDeck.java`
and `PartAuthority.java` (parked in `/tmp/parked/batch3`) go back last: they are the two files that
pull the whole store layer in.

## Duplicates to settle at wiring time

`store-port-next` already holds `org/signal/core/util/{ParcelUtil.java, Serializer.kt, UuidUtil.kt}`
and `org/signal/core/models/recipients/RecipientId.kt`. The core-util port produces the same three
files: keep the compiled copies unless the ported version differs, and if it differs take theirs
and say so.

## Wave 1 and wave 2 parked in main (20:2x, all additions only)

`core-util-port` + `providers-port` (97 files), `emoji-port` + `emoji-res` (+ sprites now in
`emoji-assets`, kept out of the packaged assets), `network-port` + `core-network-port` (74 files),
`signal-service-port` (368 files), `util-port` (175 files), `database-port` (313 files).
None is in a `srcDirs` path. `store-port-next` still holds only the nine leaf files.

## Decisions taken for the wiring commits

- Toolchain: JDK 21, `jvmTarget 21`, `-Xjvm-default=all`, and Signal's maven repository in
  `settings.gradle`. libsignal-client 0.109.2 exists only there and refuses a JVM under 21.
- Wire: `protoLibrary = true` with their `org.signal.wire.Factory` schema handler, plus
  `WebSocketResources.proto` from the network port added to `protowire` and the wire task.
- Pins: okhttp 5.3.2, okhttp-coroutines, jackson-module-kotlin 2.12.0, rxjava 3.1.12, rxkotlin
  3.0.1, libphonenumber 9.0.43, jsr305 3.0.2.
- Brand policy, applied across every port: internal resource keys stay theirs (no renames beyond
  the three the database port already declared), and every string a person can read is our own
  wording. No screen, dialog or notification names their app or advertises their product.
- `BuildConfig.CANONICAL_VERSION_CODE` gets added when the database layer is wired.
- Duplicates to delete at wiring: `store-port/.../database/{AttachmentTable, MessageTable,
  ReactionTable, ThreadTable}.kt` and `store-port-next/.../database/model/Mention.java` once the
  database and model layers are compiled.
- `store-port`'s Kotlin needs core/util's extensions, so `../store-port` joins `kotlin.srcDirs` in
  the same commit that wires core/util and the database, never before.

## Brand policy, settled (applies to every port from here)

Internal resource keys keep their names. Nothing else does. Every string a person can read - screen
text, dialog, notification title or body, permission prompt, channel name, contact name, file name -
is our own wording, and none of it names their app or advertises their product. The 17 key renames
the jobs-mms port already made stand as a declared edit; no port renames another key.
Known text to replace at the resource stage rather than rebrand: ApkUpdateJob's "Downloading Signal
update" / "Downloading Signal $versionName", and the release-channel contact named "Signal" in
CreateReleaseChannelJob.

## Where the last two files live now

`SlideDeck.java` is in `mms-port/org/thoughtcrime/securesms/mms/`, not in the old parked batch.
`PartAuthority.java` stays in `/tmp/parked/batch3` until the store layer compiles. At wiring, delete
the two staged copies of `PushMediaConstraints.java` under `android/staged/editor/`.

## The wiring branch (wire/stack), and what it has settled

Every port directory is in `java.srcDirs`/`kotlin.srcDirs` there, JDK 21, `-jvm-default=no-compatibility`,
Signal's maven, their runtime libraries at their pins (libsignal-client and libsignal-android 0.109.2,
okhttp 5.3.2, rxjava 3.1.12, kotlinx-coroutines, androidx sqlite/work/emoji2), and the two schemas the
network and core-util-jvm ports need. It is a test bed: it is never merged into main until the runner
builds it green.

Two glue files of ours live in `android/glue`, both declared OURS in their header and both mechanical:
- `org/thoughtcrime/securesms/BuildConfig.kt` - the constants their code reads, with this app's values.
  Their server hosts, enclave keys and Stripe keys are empty on purpose: their network stack is not
  what carries the chat, and filling them would change where the app talks.
- `org/signal/core/ui/R.kt` - the resource names their 49 files ask of their module R, forwarded to
  our own R. Generated from the call sites.

Error count on the branch, run by run, is the progress measure: 9,610 after the first wiring, 23,779
once the library-less layers joined (777 libsignal references with no artifact behind them), 17,790
after their runtime libraries went in, 13,934 after recipients, keyvalue and jobmanager. What is
left is mostly packages not ported yet: account, backup (in flight), settings, misc.

Wiring notes from the ports, to apply when each layer goes in: delete the editor-port SignalStore stub
when keyvalue is wired; keep jobmanager-port and drop bubble-port's copy of that package; add the two
services and two receivers plus their bools to the manifest; `../store-port` joins kotlin.srcDirs.

## wire/stack, after the resource port and the forwarders

The branch now compiles their whole tree. What made that possible, in the order it happened:

- their five module R classes are forwarded to ours by generated files in `android/glue` (their code
  imports them under aliases such as `CoreUiR`, which the first generator pass missed). Never emit a
  forwarder for our own namespace: it collides with the R AGP generates.
- `ported-res` is a sixth res dir. Its names were checked against every res dir we have; a blunt
  dedupe across all res dirs was tried and reverted, because deleting a file from a lower-priority
  dir is not the same as deleting a duplicate name - only names aapt actually reports come out now.
- their runtime libraries at their pins, JDK 21, and the two schemas the network and core-util-jvm
  ports need.
- `BuildConfig` is our glue file with our values; their server constants stay empty on purpose.

What is left is a tail of individual classes, not layers: PassphraseRequiredActivity,
NetworkController, StickerRecord, VoteState, TypefaceHelper, StickerPack, StickerPackPreviewEvent,
Subscription, SignalLoginViewDetailsScreenEvents, LocalMetricsDatabase. Two are decisions rather than
copies: their `MainActivity` (our own activity should carry the helpers their screens call) and
`AppSettingsFragmentDirections` (generated by their navigation graph, so it needs the safe-args
equivalent, not a file).

## The stories layer stays; the story screens do not

Two different things, decided separately, and the next person will otherwise read them as a
contradiction.

The stories **screens** are dropped from the app the same way the payments and verify-identity
screens are: he removed them himself, so their entry points go too.

The stories **layer** (`android/stories-port`, 150 files, plus `android/stories-res`) stays and is
ported verbatim. It is not there because stories are wanted. It is there because their shared
conversation code uses story types in its own signatures - `Stories.MediaTransform.SendRequirements`
is a parameter type in `MultiselectForwardFragmentArgs` and a return type in
`ContactSearchRepository` and `MultiselectForwardBottomSheet`, `Stories.isFeatureEnabled` gates the
avatar ring, `StoryArchiveDuration` is a property type in their key-value store. Cutting the layer
would mean rewriting those signatures, which is a rewrite of files we keep, not a cut. With the
layer in place nothing needs rewriting, and the feature stays off behind its flag, so no story
entry point appears anywhere in the app.

## The media keyboard

`android/mediakeyboard-port` (49 files, from their `feature/media-keyboard`) plus its strings in
`android/mediakeyboard-res`. Their `EmojiKeyboardView` is the conversation's input view and is
written against `org.signal.mediakeyboard.screens.emojikeyboard`, so the module comes with it. Its
strings are generic tab and search labels (Emoji, Stickers, GIFs, Search emoji) and name nothing,
so they are ported as written.

## Duplicates across port directories

`bubble-port` was taken as a whole-tree snapshot, so it carried 450 copies of files other port
directories already own, and some ports were laid down at short paths (`storage-port/storage/...`)
instead of the package path, which hid a further 43 duplicate symbols - including a second `object R`
forwarder in five namespaces. The build now keeps exactly one copy of every symbol: the
brand-rewritten one when two copies differ, the non-`bubble-port` one when they agree. Each
namespace has a single R forwarder, merged from both files.

## Root intents

`clearTop` and `clearTopAndExitDetail` are ours now: static methods on
`com.devicehealth.app.MainActivity`, returning an intent for our own activity. Their screens call
them as they always did; the one `clearTopAndOpenTab` call site passes no route, because our app has
no tab to open. The `is MainActivity` check in `HostInsets` and the `getClass() == MainActivity.class`
check in `PassphraseRequiredActivity` point at our real class, so both still answer the question
they were written to ask.

## The stories trim

`stories-port` keeps the layer their shared code names and nothing else: `Stories`, `StoryViewerArgs`,
`StoryDialogs`, `GroupStoryEducationSheet`, the archive repository/state/view model/duration, and the
media-send story bottom sheets. The viewer, the story settings tree, the my-stories screen, the
landing pages, the archive activity and screen, the story text/slate/link-preview views and the story
context menu are gone: 134 of the 150 files.

Seven references inside files we keep pointed at the removed screens. Each was a branch that opened a
story surface, and each branch is emptied with a one-line comment: the story ring and a quoted story in
`ConversationFragment`, the story notification intents in `NotificationConversation` and
`NotificationFactory` (they open the conversation), the story-or-avatar dialog in
`ConversationSettingsFragment` (it opens the profile photo), the add-to-group-story action there, the
new-story action and the story-creation result listener in `MultiselectForwardFragment`, and the story
routes registration in `AppSettingsNavigationActivity`. The types their own signatures name -
`Stories.MediaTransform.SendRequirements`, `StoryViewerArgs`, `StoryArchiveDuration` - are kept,
because those are in signatures rather than in screens.

## Where wire/stack stands

The branch compiles their tree and is measured by one number: the Kotlin error count in CI. It has
gone 8,095 -> 6,689 -> 7,555 -> 7,380 -> 6,666 -> 6,352 -> 5,557 -> 5,504 -> 4,688 -> 4,572. The
one rise was porting the whole stories package; trimming it to the layer brought it back down.

Two build-level causes were worth more than any file: `viewBinding` was off, and once on, their
binding imports still pointed at `org.thoughtcrime.securesms.databinding` while ours are generated in
`com.devicehealth.app.databinding`. That pair was 674 errors in ConversationFragment alone.

Ported since: their whole `conversation` package, their `contacts` package, their own
`org.signal.paging` library (theirs, not androidx's), `lib/ui-components`, `lib/password-manager`, the
media keyboard module, and the stories layer. Dependencies added at their pins: ringrtc-android,
sqlcipher-android, credentials, play-services-base, coroutines-play-services, coroutines-rx3, paging.

Cut from the UI, each with a CUT-LOG entry: payments, donations, gift and badge screens; the
internal-debug screens; the registration screens; the change-number flow; device transfer. The
models, repositories and data layers underneath all of them stay.

Still open and known: the text-story editor in media send is a story screen that survived the trim
because removing it needs a parameter change in a kept Compose screen; `R.array`/`R.integer` were
ported but the next CI run will say whether that closed it.

## What the ported tree talks to

Worth writing down before anyone reads a green build as "the app is done".

Their client layer is `signal-service` plus `libsignal`: it authenticates with Signal account
credentials and speaks their protobuf protocol to their servers. Our backend is a Cloudflare Worker
with a JSON API over Turso, and the chat that works today is the JS layer on that page. Nothing in
the ported tree talks to our backend - there is no adapter, no transport shim, no shared identity.

So a packaged build of this branch opens on the Device Health screen, then the chat, and that chat is
still the web page. The native screens are compiled in and unreachable: nothing launches them, and our
MainActivity still hosts the WebView.

Making the native screens the app's UI is a bridge, and it is three pieces: a transport (their sender
replaced by calls to our API), an identity mapping (their registration and keys replaced by our
username and password session), and a mapping between their SQLite message tables and our Turso
schema in both directions, with the existing 1,791 messages readable through it without a migration.
The third piece is the largest remaining job in the project and nobody has started it.

The port earns its keep where it is not a messenger: the media pipeline, the editor, the camera, the
picker - what already works on his phone today.

## The bridge: his order, agreed

He read what the ported tree talks to and decided to build the bridge. The order is his:

1. Zero compile errors, then a packaged APK. Nothing about the bridge starts before the tree packages.
2. The first bridge test is one message: sent from a ported native screen and received by our server.
   Not the bridge - one message, proving the shape works. It does not touch the live app.
3. Only if that passes, the full bridge in three pieces: transport to the Worker API, identity mapping
   to our username and password session, and the store mapping both ways, with his 1,791 existing
   messages readable through it and nothing migrated.

Before any bridge code: write down the shape of the Worker API and the Turso schema. Everything after
depends on that mapping being right, so it is the first deliverable and it is worth doing properly.

## The bridge, settled (his answers)

Four decisions, in his terms, and they are decisions rather than plans:

1. **No new crypto, and none of theirs rewritten.** Our server speaks their client's API shape. Their client-side crypto is left exactly as it is; the server stores and serves key material and ciphertext and nothing more. The rule behind it is the old one: never write your own crypto, and never take apart a working one.
2. **History is expendable.** The 1,791 messages are not migrated and there is no dual read. The native app starts with an empty local store and pulls from our server. That removes the store-mapping job - the piece that was going to be the expensive one - and leaves the message-model mapping as a one-way job.
3. **The web app stays untouched, and it is the disguise.** The native build is an addition, not a replacement. Nothing in the web path changes because of the bridge.
4. **Size and upstream drift are not priorities.** It has to work, on this version, for as long as it lasts. Do not spend effort chasing their future releases.

The shape, in one line: their client, our server, no history, web untouched.

### What that makes the first real step

The order above still holds - package first, then one message, then the three pieces - but the middle step is now small enough to be a single piece of work:

1. Write the Worker API shape and the Turso schema down before any bridge code: one `messages` table keyed by conversation, carrying sender, ciphertext, timestamp and whatever envelope fields their client already sends, plus the key-material rows their client expects to fetch.
2. Send exactly one message from a ported native screen to that endpoint, and read it back from the endpoint. No history, no dual read, no store mapping - the empty local store is correct by design, not a gap.
3. Only when that one message round-trips: the full bridge, in the three pieces already listed.

### The constraints the server document has to satisfy

His words for what the bridge must look like on the device, recorded so the design does not drift:

- Push arrives from us, with a fallback to fetching when the app is opened. No polling.
- A copy of the keys, encrypted with a passphrase, kept on the server for recovery.
- As little metadata as the system can be made to work with.
- Limited local storage: the phone keeps what it needs to show, not a full archive.

**What the ported tree actually has for push, as of tonight:** nothing live. `FcmUtil.java` was ported and it calls `FirebaseMessaging.getInstance()`, and `AdvancedPrivacySettingsRepository` names `FirebaseInstallations`, but their receiver (`FcmReceiveService`) is not in our tree at all - it is only mentioned in a comment in `FcmFetchManager`. There is no `google-services.json` in `app/` and no google-services plugin in `build.gradle`. So push is a piece we build, not a piece we inherit, and it needs our own Firebase project (theirs would point at their server) or a connection our Worker holds open. That is a decision, not a task.

## One conversation, and it is the whole app (his decision)

There is no chat list and no "pick a person" screen. The single conversation is the screen the app is for, and that is what the native build opens on. Recorded here because it decides which screens exist at all, not just how they look:

- Anything that exists to choose a conversation, list conversations, or start a new one is out: the chat list, new-conversation, forward-to, and the recipient picker that fed them.
- The recipient screens that a kept screen uses stay: the contact details sheet and the about sheet are reached from the chat's own settings, so they are part of the conversation, not part of a list.
- The entry point is ours (`MainActivity`, the health page). It stays the way in, and the conversation is what it opens once the cover is passed.

## Entry point: what actually opens today (checked from source, Dec 22)

- The manifest launches exactly one activity of ours: `MainActivity` (the health page, a WebView). `ConversationActivity` is **not declared** in the manifest at all.
- Declaring it would not be enough. Its `onCreate` starts `MainActivity` with `ConversationIntents.ACTION` and finishes itself unless the activity was launched from a bubble, because in this version of their app the conversation is a destination inside `MainActivity`'s navigation host.
- So the ported conversation has no path from the entry point, and the missing piece is the entry point itself: our `MainActivity` is the cover, theirs is the nav host.
- Smallest honest change: a small activity of ours (`NativeConversationActivity` in glue) that hosts their `ConversationFragment` in `R.layout.fragment_container` for the single recipient, started from `MainActivity` once the cover is passed, plus its one manifest line. That is the cover rule satisfied: health page first, then the place he was.
- It still will not show a real conversation until the store has an account and the single recipient exists, which is the bridge's session step. So the wiring is small; the dependency is the server.

## Glue edits that must survive any regeneration

- `glue/org/thoughtcrime/securesms/BuildConfig.kt`: `DEFAULT_CURRENCIES = "USD,EUR,GBP"` (added with the settings branch).
- `glue/org/signal/core/ui/R.kt` and `glue/org/thoughtcrime/securesms/appsettings/R.kt`: keys added with the settings branch.
- Regenerating the R forwarders or BuildConfig must keep these; a generator that rewrites them wholesale loses the settings screens' compile.

## Two traps that cost us hours tonight, and the rules that follow

1. **A path that looks right and resolves to nothing.** The reference checkout was on a sparse checkout: it materialised a handful of directories and nothing else, so `find` and `grep` answered "not there" about files that exist. And `stories-res` held its files one level too deep (`stories-res/res/layout` while the build declares `../stories-res`), so every story layout and colour was silently ignored. Both look exactly like a missing file and neither is one.
   - Rule: before reporting that something does not exist, check that the place you are looking is actually materialised (`git sparse-checkout list`, and `ls` the directory the build declares, not the one you expect).
   - Rule: a new res directory is not real until something from it appears in a build.
2. **A feature is not one directory.** `ConversationActivity` lives in `conversation-port` and `ConversationFragment` - six thousand lines of it - lives in `bubble-port`. Someone searching the first concluded the screen had never been ported. The mapping so far: conversation-port = activity, adapters, repository; bubble-port = fragment, view model, items, keyboard, components; settings-port = settings screens; recipients-ui-port = pickers and sheets; database-port and store-port = tables and stores.
   - Rule: before declaring a type missing, search by file name across the whole tree, not by path.

3. **A style whose parent does not exist here.** A ported `<style>` with `parent="TextAppearance.Material3.BodyMedium"` merges fine and then dies at `parseReleaseLocalResources` with "Failed to parse XML resource file .../values/values.xml" and no line number, which reads like broken XML. The cause is the missing parent.
   - Rule: before porting a style, check its `parent` exists in our values; if it does not, define the style without a parent and copy the attributes it needs.

## What landed after the settings merge (22 December, small hours)

- **fix/settings merged** (`ec10f31e`): the settings screens, the starred messages and chat wallpaper screens, the invite entry. Resolved by hand: the R bridge stays ours, strings are a union, and `AppSettingsActivity` keeps the donation row and the change-number route removed. The branch deleted four `InternalSettings*` files as duplicates; they have no second copy and were restored.
- **The locale module is ours** (`glue/org/signal/locale`): `AppLocale`, `LanguageSplitRepository`, `LanguageAvailability`, `LanguageInstallStatus`. Every language this app supports ships inside the APK, so nothing installs and nothing is missing. `tail-port/org/signal/locale` (the merge brought it back) is deleted; two copies of a module are a compile error, not a merge.
- **The R forwarders are generated, not hand-written.** `glue/org/thoughtcrime/securesms/R.kt`, `glue/org/signal/core/ui/R.kt` and `glue/org/signal/appsettings/R.kt` each forward every name our res dirs define, ids declared inside layouts included. Two rules learned the hard way: style names carry their dots as underscores (`Signal.Text.BodyLarge` becomes `Signal_Text_BodyLarge`), and a name that only exists in one res dir must not be forwarded twice.
- **A duplicate style is a resource-merge failure, not a duplicate-resource message.** Adding `Signal_Text_BodyLarge` to `ported-res` while `res/values/text_styles.xml` already defines `Signal.Text.BodyLarge` stopped the build at `parseReleaseLocalResources` with the same unhelpful "Failed to parse XML resource file" the missing-parent trap gives. Check for an existing definition under the underscored name before adding a style.
- **Cuts that followed the merge:** sign-in-with-their-account (verify screen, its megaphone, its reminder migration), the story composer and its bottom sheets, the featured sticker pack stays (ported verbatim), the contact-share formatting and activity, the call audio command.

## The three guards now in the tree (run them before every push)

A CI run costs four minutes; each of these is a second. `bash android/check-all.sh` runs all of them, and `bash android/install-hooks.sh` installs it as the git
pre-push hook so a push cannot skip them.

`check-all.sh` resolves every path against its own location, so it behaves the same from any working
directory, and it names a missing script instead of letting python fail: a guard that reports a false
STOP is worse than no guard, because people learn to ignore the STOP and then the real one walks past.

- `python3 android/check-skip-worktree.py` - **for anyone working on a sparse checkout.** Files outside
  the sparse cone carry the `skip-worktree` bit, and git then lies about them: `git status` hides edits
  to them, `git add -A` skips them without a word, and a commit can go up missing work the author
  believes is in it. This bit us once - a port was pushed short and the only reason it was caught is
  that someone grepped the file contents by hand. The guard prints every flagged path and exits 2,
  because a tree that hides its own contents cannot be checked. Clear it with
  `git sparse-checkout reapply`. If you are about to report "pushed", run this first.
- `python3 android/check-java-braces.py` - fails when a `.java` file's braces do not balance, after
  stripping strings, char literals and comments first. A broken Java file reports its errors in *other*
  files: a getter that is plainly in the source reads as "unresolved reference" in five Kotlin files.
  Read such an error as pointing at the class, not at the file it names.
- `python3 android/check-databinding-namespace.py` - fails when a file imports a view binding from
  `org.thoughtcrime.securesms.databinding` or a module's own namespace. Bindings are generated under
  `com.devicehealth.app.databinding`, so such an import never resolves. It reports only; rewriting is a
  deliberate step, because a blanket rewrite can erase an import that was right and a guard that fixes
  things silently hides the pattern it exists to reveal.
- `python3 android/check-res-dups.py` — fails when one resource name is defined twice in the same values folder. The resource merger rejects that with "Duplicate resources" and the build never reaches Kotlin. It has already happened once: twenty strings added for the message request bar that `conversation_strings.xml` already carried.
- `python3 android/check-dup-classes.py` — fails when one package+class is declared in two source layers. Both layers are in `srcDirs`, so the class is a redeclaration. Fifteen pairs were live at once. When you remove one, remove the copy whose layer does not match its own package, and check afterwards that no class lost its last copy (the groups dedupe did exactly that to `GroupChangeResult`, `GroupMemberOrder` and `MemberLabelPillView`, and they had to be put back under `groups-port/org/thoughtcrime/securesms/`).
- `python3 android/add-r-forwarders.py` — adds the forwarders the compiled code asks for and the bridge is missing (`--apply` writes). A name that exists in res but not in the bridge is one compile error per use, which is how the media keyboard and the message request bar each cost ten. Then `python3 android/prune-r-forwarders.py <R files>` — lists forwarders whose resource does not exist in any res dir; `--apply` removes them. Run it after any res edit or any R conflict; a forwarder for a name the resource compiler never generates is a compile error.

## What landed after the settings merge, second pass

- **fix/settings, the follow-up** (`f201fdde`, `d9757395`): the invite entry reads the install link through core-utils, and the twenty-seven duplicate ports the sparse worktree had kept are dropped. Every one of them was byte-identical to a copy in another layer except `ContactSelectionListFragment` and `AdvancedPinSettingsEntry`, which carried our edits and were kept.
- **`GroupLimitDialog` is ported, not stubbed.** It was missing, so the contact picker's group-size warning had been commented out. It now lives in `groups-port/org/thoughtcrime/securesms/groups/ui/` with four strings in our own words ("Groups can have a maximum of %1$s members.", never their product name).
- **fix/conversation merged** (`7f9e73e7`): `StickerSelectResult`, the contact-share types and their strings, and the removal of five id forwarders that named layouts. R conflicts were resolved by union: every name either side declares is kept, then the forwarders are checked against res.
- **fix/mediasend merged**: their two gallery shape overlays verbatim (18dp on a folder tile, 10dp on a selected item), replacing the values we had guessed before the whole tree was readable.
- **port/global-search merged but parked**: `search-port` is in the tree and is **not** in `srcDirs`. It carries their whole global search stack (contact search, search repository, chat-list adapters, toolbar field) and needs `conversation-port`'s list adapters wired before it can compile. Wire it only when the layer above it is green.
- **`BackupStateObserver` is ours now, not theirs.** Backups here are free and are not sold, so the paid-tier, subscription and store-billing branches are gone: it reads the free tier from `BackupRepository.getFreeType()` and the store's own tier. The `BackupState` model still declares the paid variants because the backup screens switch on them; nothing constructs them.

## The parked search layer, and why its resources moved out of `res`

`port/global-search` brought 52 resource files into `android/res/` along with the code. That put 31
of them on top of names `ported-res`, `bubble-res` and `stories-res` already define, and the resource
merger stops at "Duplicate resources" long before Kotlin. They now live in `android/search-res/`,
which is **not** in `resDirs`, next to `search-port/`, which is **not** in `srcDirs`. When the search
layer is wired, add both to `app/build.gradle` in the same commit.

`check-res-dups.py` now scans every res dir we merge (not just `ported-res`), so a branch that brings
res files can be checked in a second instead of a four-minute run.

## A hypothesis that was checked and disproved: the two `MessageId`s

`MessageTable` reports `Cannot access field latestRevisionId: it is private in MmsMessageRecord`, which
reads like a type mismatch, and the first theory was that two `MessageId` types had drifted apart
(`org.thoughtcrime.securesms.database.model.MessageId` versus `org.signal.core.models.MessageId`).

That theory is wrong, and it was checked against the reference checkout rather than argued:
**`org.signal.core.models.MessageId` does not exist anywhere** - not in the tree, not in a dependency.
The only `MessageId` is `org.thoughtcrime.securesms.database.model.MessageId`, and our copy of it is
byte-identical to theirs. `MmsMessageRecord.java` has no import for it because it sits in the same
package. So the forty-nine files that use our copy are right, and there is nothing to migrate.

Whoever picks this up next: do not re-open the type question. The remaining difference between our
`MmsMessageRecord` and theirs is the payment block we removed (`Payment payment`, `getPayment()`, the
payment branch in `getDisplayBody`), and the getter `getLatestRevisionId()` is present in both.

## Where the count stands (22 December, ~04:20)

505 at the start of this stretch, **218** now. What moved it, in the order it happened: the payments
cut surfacing its consumers, the twenty duplicate classes and the duplicate resources, `fix/settings`
and `fix/conversation` and `fix/mediasend` merged, the search layer parked (code and resources both
out of the compiled tree), the paid-backup flow cut, and then a run of small ones: the backup state
observer, the media keyboard's words, the message request bar's words, the account screen's lines,
the notification radio lists, the badge sheet's lines, `AdvancedPinSettingsRepository`, the
`MediaSendDependencies.Provider` seam, and `getLatestRevisionId()` called as a method instead of read
as a property.

Known open threads for whoever continues:

- `DataMessageProcessor` still reports `Unresolved reference 'getLatestRevisionId'` at three sites even
  though the same call compiles in `MessageTable`. It also reports "This annotation is not repeatable"
  twice around line 622, which suggests the file itself is damaged rather than the type being wrong.
  Compare it against the reference file before editing it again.
- `javac` has still never run. It is the next real milestone after Kotlin reaches zero.
- The settings agent's two items are still queued: the safe-args setters for
  `app_settings_with_change_number.xml`, and `CreateProfileFragment.java` (the activity implements its
  `Controller`).

## Parked: the forward sheet (`parked/forward/`)

`MultiselectForwardFragment` and the ten files around it came over verbatim from
`conversation/mutiselect/forward`, and the port cost 26 compile errors: the sheet needs the
conversation list adapters and the search layer, both of which are parked too. So the files moved to
`android/parked/forward/` - inside the repository, outside `srcDirs` - and `MediaViewerActivity`'s
forward action says "Forwarding isn't available yet" instead of opening a sheet that cannot pick a
chat. Two of the package's files (`MultiselectForwardRepository`, `MultiselectForwardState`) already
existed in `conversation-port` and were kept there; the copies brought in were dropped.

Wiring order when the time comes: conversation list adapters -> `search-res/` + `search-port/` ->
`parked/forward/` -> the viewer's action back to the real sheet.

## Navigation graphs: no destination may name a class we do not have

safe-args generates its classes whether or not the fragment exists, so a graph pointing at a missing
screen compiles clean and crashes on the first navigate. `app_settings_with_change_number.xml` had
two of those and both are gone: `helpFragment` (`org.thoughtcrime.securesms.help.HelpFragment`, the help
package was cut) and `paymentsActivity` (the wallet), together with the actions that reached them.

The `PaymentsRecoveryStartFragmentArgs` redeclaration the settings agent saw does not exist on
`wire/stack`: nothing in the tree references that name, and the `payments_backup` graph it came from is
not in `ported-res/navigation` or `res/navigation`. It is on the agent's own branch, or it predates the
payments cut.

**Safe-args setters: resolved, nothing to change.** `setCurrentSelection` and `setProfileId` are
generated in the current runs, and no error mentions them.

## The dead navigation destinations, by name

`check-nav-destinations.py` found them; `strip-dead-nav-destinations.py` removed them and writes each
one to `CUT-LOG.md`. They are listed here by intent, because restoring a screen means restoring its
destination too, and that is the one thing a later reader cannot recover from the code alone.

**Gone for good - internal, or features this app will never carry**

- `components.settings.app.internal.*`: `InternalSettingsFragment`, `InternalTerminalDonationConfigurationFragment`,
  `InternalPendingOneTimeDonationConfigurationFragment`, `InternalDonorErrorConfigurationFragment`,
  `InternalStoryDialogLauncherFragment`, `InternalSearchFragment`, `InternalSvrPlaygroundFragment`,
  `InternalConversationSpringboardFragment`, `InternalConversationTestFragment`,
  `InternalStorageServicePlaygroundFragment`, `InternalSqlitePlaygroundFragment`, `DataSeedingPlaygroundFragment`,
  `InternalIssuesFragment`, `InternalRemoteConfigFragment`
- donations: `ManageDonationsFragment`, `DonationReceiptListFragment`, `DonationReceiptDetailFragment`
- stories: `MyStorySettingsFragment`, `AllExceptFragment`, `OnlyShareWithFragment`, `CreateStoryViewerSelectionFragment`,
  `CreateStoryWithViewersFragment`, `PrivateStorySettingsFragment`, `EditStoryNameFragment`, `AddViewersFragment`,
  `GroupStorySettingsFragment`, `StoriesPrivacySettingsFragment`
- `profiles.manage.username.UsernameEditFragment` (usernames are not part of this app)
- `help.HelpFragment` (the help package was cut)
- `payments.preferences.PaymentsActivity` (the wallet)

**Real features that may come back if Mazen asks for them - the destination must return with the screen**

- `preferences.AdvancedPinSettingsFragment` - the app lock. This is the one most likely to be asked for.
- `linkdevice.LinkDeviceFragment`, `linkdevice.AddLinkDeviceFragment`, `linkdevice.EditDeviceNameFragment`
- `delete.DeleteAccountFragment`, `delete.DeleteAccountCountryCodeFragment`
- `pin.PinRestoreEntryFragment`, `pin.PinRestoreLockedFragment`
- `profiles.edit.CreateProfileFragment` - the settings agent is porting this file; its destination in
  `create_profile.xml` was removed and has to come back with it
- `profiles.edit.pnp.WhoCanFindMeByPhoneNumberFragment`
- `groups.ui.MemberSearchFragment`, `components.settings.conversation.grouppermissions.GroupPermissionsFragment`,
  `recipients.ui.sharablegrouplink.ShareableGroupLinkFragment`
- `badges.self.overview.BadgesOverviewFragment`, `badges.self.featured.SelectFeaturedBadgeFragment`
- `wallpaper.ChatWallpaperFragment`, `wallpaper.ChatWallpaperSelectionFragment`

## The video transcoder is in the build, not parked

`staged/video/` held the other half of `org.thoughtcrime.securesms.video`: the transcoder itself
(`StreamingTranscoder`, `MediaConverter`, the track converters, the mp4 muxer, `SourceVideoRepository`,
`MediaDataSourceMediaInput`, `Mp4FaststartPostProcessor`). The other half - `TranscodingConfig`,
`TranscodingQuality`, `MediaInput`, `MediaInputFactory`, the videoconverter utils - was already wired
through `editor-port`, because the editor needs the types.

It cannot stay parked. `AttachmentCompressionJob` (jobs-port, in the build) constructs a
`StreamingTranscoder` and an `Mp4FaststartPostProcessor`, and `DecryptableUriMediaInput` (bubble-port)
constructs a `MediaDataSourceMediaInput`. Those are the outgoing attachment path, so leaving the
implementation out means no attachment can be compressed at all - photos as well as video. The 30
missing files now live in `video-transcode-port/` and are in `java.srcDirs`/`kotlin.srcDirs`.

Note the split: 44 files in `staged/video`, 13 of them byte-identical to files already in the tree,
so only 30 were added. `staged/video` is gone. `staged/editor/` (the photo editor) is still parked and
is a separate decision.

Also: `VideoConstants.kt` declared `package org.thoughtcrime.securesms.video.videoconverter.utils` while
sitting at `video/VideoConstants.kt`. Identical file, wrong directory. Moved to the path its package
names. `check-dup-classes.py` is what caught it, once the guards started reading `srcDirs` from
`app/build.gradle` instead of a hardcoded list - a hardcoded list silently skips a newly wired layer,
which is a false pass.

### Do not clear `skip-worktree` in bulk on a partial clone

One agent cleared the `skip-worktree` bit from 4990 files at once, then the
`git sparse-checkout reapply` that should have restored them timed out. The result is a tree that
claims **3569 tracked files are deleted** while the files are on disk and the remote is untouched.
Nothing was lost - but `git add -A` from that state stages the deletions, and a push from there
erases half the repository. Two guards now cover it: `check-skip-worktree.py` (the bit is set) and
`check-phantom-deletions.py` (more than 50 tracked files showing as deleted). Recovery, once you have
confirmed your own commits are on the remote:

    git fetch origin && git reset --hard origin/<your-branch>

## A renamed resource id with nothing under it

The brand-strip pass renamed resource ids as well as values: `Recipient_signal_call` became
`Recipient_call`, `ContactsDatabase_signal_call_s` became `ContactsDatabase_call_s`, and so on
(`recipients-port/README.md` records the rename on purpose). The rename left the id in the code with
no definition behind it, so every screen that reads one is a compile error that looks like a missing
string but is really a missing definition. `ported-res/values/ported_gaps_strings.xml` and the two
styleables added to `ported-res/values/attrs.xml` are that gap closed, in our own wording.

Next guard to write: a check that every `R.<type>.<name>` used in the compiled sources has a
definition in a res dir, so a rename can never again leave a name with nothing behind it.

## A local build on this box does not fit

2 GB of RAM and one core cannot compile this app. Measured: `-Xmx1024m` dies in the Kotlin compiler
(`OutOfMemoryError` in `LargeDynamicMappedBuffer` while reading the classpath); `-Xmx1200m` with a
320m metaspace gets through the classpath and compiles for fifteen minutes, then the kernel kills the
daemon (`Could not receive a message from the daemon`, RSS 1612 MB of 1992). Swap is not an option:
the account is uid 1000, `/proc/swaps` is empty, and `fallocate /swapfile` is permission denied. The
build needs a runner with 7 GB (what CI used) or a bigger machine. Do not spend another night on it.

`android/check-r-forwarders-resolve.py` measures the other half of that: every forwarder in
`glue/*/R.kt` whose target has no definition in a res dir. It reports **802 of 20351** today, and it is
**report-only on purpose** - a gate that stops on 802 hits gets bypassed, and the parent's rule is that
a false STOP is worse than no guard. The next pass is to work the list down (the `Signal_DayNight_*`
styles are the largest single group, and they may be defined under a brand-stripped name), then wire it
with `--strict` once the number is zero.

`android/check-res-references.py` is the gate the parent asked for, and it is wired into
`check-all.sh` right after `add-r-forwarders.py`: it reads every `R.<type>.<name>` in the compiled
sources and compares it with the definitions in every res dir, refusing on a name used but never
defined. On the day it was written it found **319 such names at 502 use sites** - colors such as
`conversation_typing_indicator_foreground_tint_wallpaper`, which sit in Java files that javac has not
reached yet, so the Kotlin count never showed them. Those 319 are recorded in
`android/res-references-baseline.txt` so the gate does not stop every push on day one; **the baseline
is a debt list, not an allowance** - a name that is not on it refuses, and the work is to empty it.

### Why `prune-r-forwarders` pruned nothing while 802 forwarders pointed at nothing

Its `exists()` ended every branch with `or name in names`, where `names` was every `name="..."` in
every res file regardless of type. A forwarder to `R.color.foo` therefore passed as soon as any
string, style or styleable anywhere was called `foo`. Two smaller bugs sat on top: style names use
dots (`Signal.DayNight.NoActionBar` is `R.style.Signal_DayNight_NoActionBar`), and `<string-array>`
matched the `string` alternative of the scanner's regex first, so every array was filed as a string.

Both are fixed, and `exists()` is now per type. With the same index, `prune` drops 0 and
`check-r-forwarders-resolve.py` reports 0 of 19100 - the two agree, which is the point. Getting there
took four real gaps closed: the `CircularProgressMaterialButton` styleable, the
`MediaOverviewActivity_Sort_by` string, a `tooltip_arrow_up` vector, and `raw/third_party_licenses`
(which existed all along with no extension; the scanner was skipping it).

**The baseline is a debt list, not an allowance.** It must shrink every round; if it grows, something
regressed. `check-res-references.py` prints its size on every run so the number is visible.
## One number in the websocket health monitor is an inference

`SignalWebSocketHealthMonitor` used their `OkHttpWebSocketConnection.KEEPALIVE_FREQUENCY_SECONDS`
for the foreground keepalive cadence. This app's websocket is the libsignal one
(`LibSignalChatConnection` / `WorkerChatConnection`), which keeps that number to itself, and the
OkHttp connection class is not carried at all. The cadence is therefore spelled out locally as
`KEEP_ALIVE_SEND_CADENCE_SECONDS = 30L`, with the reason in a comment beside it.

Thirty seconds is an inference, not a copied value: the reference checkout has no
`libsignal-service` module, so the real constant could not be read. If it turns up in the reference
and differs, that single number is the only thing to change - nothing else in the monitor depends on
it. Realtime delivery does not depend on the absent class in any other way.

## The resource baseline reaches one name

319 names at the start, **1** now. What closed it: eight declare-styleables and 24 colours ported from
the reference, 77 strings and plurals and dimens defined, twenty layouts and twenty drawables copied,
the brand-named ids given our own wording in `ported_gaps_brand_strings.xml`, three theme aliases
pointing at `@style/AppTheme` instead of carrying their theme, `raw/whisper` copied, and the two
`reminder_action_gv1_*` ids declared in `ids.xml` because the code compares them as menu action ids.

Three false-positive classes in the guard itself had to be fixed before any of that counted, and they
are the reason the first number looked so bad: **a guard that reports a big number the first time it
runs should be doubted before the number is believed.** They were `android.R.x` and
`material.R.x` read as our own `R.x`, names mentioned in KDoc comments counted as uses, and
`color/` selector files (file-backed, no `name=` attribute) not indexed at all.

The one left is `navigation/old_device_transfer`. The graph names four fragments that do not exist in
this tree, and the activity that would load it is not in the manifest, so the screen is already cut.
Removing it cleanly means removing the activity, its destination, and the places that offer
"transfer account" - a real cut, not a resource definition, and it is the next piece of work.

## Before any merge: `git log wire/stack..<branch>` must be empty

A branch with unmerged commits is a measurement on an incomplete tree. Nineteen commits of the
conversation branch were merged a round late; everything measured before that was measured on a tree
missing them.

## The rules for anyone fixing compile errors in a slice

Three agents work in parallel, each on its own set of directories. The merge owner keeps the tree and
is the only one who measures.

1. Branch from the current `wire/stack` head. Never from `main`, never from another slice.
2. **Touch only files inside your own directories.** Not `app/build.gradle`, not `check-all.sh`, not
   the shared `ported-res/values/` files, not the `glue/` bridges, not `MERGE-NOTES.md`. If you need a
   resource, an R forwarder or a build change, ask for it in your report and the merge owner adds it.
3. Run `./check-all.sh` in `android/` before you push. If it stops on something you did not cause,
   say so in the report instead of working around it.
4. Push your branch **before** writing your report, and put the branch name and the head commit in it.
5. **No fixing on faith.** Anything you cannot explain from the source, the reference checkout or the
   compiler message stays untouched and goes in the report. A guessed fix that compiles is worse than
   an error that is still there, because the next person cannot see it.
6. If a screen is not part of this app, cutting it is the fix - but say what you cut and where, so the
   nav destinations and the manifest can be checked against it.

## Who owns which slice, as of the split

- **A** (`agent-01MADZFMK0Q9M0KA3BXSA8H75M`): `bubble-port`, `avatar-port`, `editor-port`, `fills-port`.
- **B** (`agent-01MADZFNHZR1CV6A6VEGDD55R`): `jobs-port`, `settings-port`, `appsettings-port`, `util-port`.
- **C** (`agent-01MAD8SRQRCEF5KPDX4459XY08`): `conversation-port`, `notifications-port`,
  `signal-service-port`.
- **D** (`agent-01MADZH3RBJ6RQV2T0HAAM3GQ4`): `database-port`, `keyvalue-port`, `backup-port`,
  `registration-port`.
- **E** (`agent-01MADZH4M1J9W24BJDAYV7B2Y5`): `share-port`, `singles-port`, `recipients-port`,
  `badges-port`, `avatar-port`, `editor-port`, `fills-port`.
- **Merge owner**: `glue/`, `dependencies-port`, the merges, the measurement, and
  `navigation/old_device_transfer`.

Three files in C's slice were already fixed by the merge owner before the split and are pushed:
`database-port/.../SignalDatabase.kt` (a `@get:JvmName("payments")` left behind by the payments cut),
`keyvalue-port/.../SignalStore.kt` (a duplicated `@JvmStatic`), and
`database-port/.../model/BodyRangeListExt.kt` (the protobuf type is `BodyRangeList.BodyRange`, not a
top-level `BodyRange`). Do not redo them.

### `navigation/old_device_transfer` is a cut, and it lands in B's slice

The graph names four fragments that are not in this tree and the activity that loads it is not in the
manifest, so the screen is already unreachable. Cutting it means, in this order: delete
`bubble-port/.../devicetransfer/olddevice/OldDeviceTransferActivity.java` (A's slice), drop the
`<activity>` destination from `ported-res/navigation/app_settings_with_change_number.xml`, remove the
import and the two uses in `tail-port/.../PassphraseRequiredActivity.java`, and in B's slice remove the
import and the branch in `settings-port/.../AppSettingsNavigationActivity.kt`, keeping the route enum
entry but returning null for it. That is why it is still the one name on the baseline.

### A guard that said zero while the resource merger said duplicate

`check-res-dups.py` only counted `<string>`, `<color>`, `<dimen>`, `<style>` and the file-backed types.
It never counted `<attr>`, `<declare-styleable>` or `<item type="id">`, so the same three gift
attributes declared in `ported-res/values/attrs.xml` and in `ported-res/values/gift_attrs.xml` read as
zero duplicates and stopped the build at `mergeReleaseResources` - before Kotlin, so no count could be
taken at all.

Two things were wrong and both are fixed. The duplicate block is gone (the styleable lives in
`gift_attrs.xml`, which the conversation branch added, and it is no longer repeated in `attrs.xml`).
The guard now counts attrs, styleables and ids as well, with the rule the resource merger uses: an
`<attr>` repeated inside several styleables of the **same** file is legal and Signal's own `attrs.xml`
relies on it, but the same attr in **two different files** is a duplicate. Verified by adding a second
copy on purpose and watching the guard refuse.

`add-r-forwarders.py` had the same loose `exists()` that `prune-r-forwarders.py` had: every type fell
back to "some resource somewhere has this name", which is how `R.attr.colorSurfaceVariant` - a Material
attribute this app never declares - got forwarded to nothing. It is per type now, and it also infers
the bridge from a file's package when the file has no `R` import, so a missing forwarder can no longer
hide behind a missing import. That inference found **466** forwarders the old version had silently
skipped.

## The only compiler is a codespace now

Every GitHub Actions run since the billing problem fails in about seven seconds with zero steps, so
Actions is not a measurement path any more. The codespace builds it instead, and that means one shared
session: stop it between builds to keep the hours, and never quote a number that did not come from a
build.

### A guard that cannot read the tree must say so, not report a number

One agent's box returned `[Errno 5] Input/output error` on 1885 files. Every guard counted those as
missing definitions and printed a number - 1945 forwarders pointing at nothing, and a resources check
that timed out. Nothing was wrong with the code; the work tree was damaged.

`check-res-references.py` and `check-r-forwarders-resolve.py` now collect unreadable files and exit
**2** with "CANNOT CHECK", which is a different verdict from 1 ("found problems"). A guard that cannot
read the tree has no opinion, and a number it prints in that state is an artifact. Run `check-all.sh`
in the codespace before every build; a slice box's numbers are not evidence.

## What the app says outside its own screens (2026-12-22)

The disguise is only as good as the system's notification settings, because that screen lists every
channel the app created, by name. This tree created seventeen, every one of them named like a
messenger: Messages, Calls, Failures, Voice Notes, Additional message notifications, Call alerts.

Three now: `device_alerts`, `device_service`, `device_backup`, in a group called Device. The old
constants survive as aliases - each one resolves to one of the three - so the thirty-one call sites
did not change and no `notify()` can land on a channel that was never created. On API 26+ that
notification is dropped with no trace, which is why `check-notification-channels.py` refuses it and
`check-all.sh` runs that guard before every push. Every legacy id, including the two `WatchService`
used to own, is deleted on start.

`setNumber` is gone from every builder: the launcher badge is a dot. The one notification the app
posts is the conversation's, on its stable id (`THREAD + threadId`), and it says the numbers the
health screen is showing - `HealthLine` reads what `renderHealth` wrote, and falls back to
`ACTION_BATTERY_CHANGED` before the page has painted. Its tap opens `MainActivity` on the health
screen, never the conversation.

A megaphone is a Signal feature by definition, and `MegaphoneRepository.getNextMegaphone` returns
nothing. The plumbing stays because the home navigation holds its StateFlow: deleting it without a
compiler to check the result is how a screen goes missing at runtime.

## A broken Java class is reported as an inaccessible supertype

`NotInCallConstraint` never implemented `applyToJobInfo`, which `Constraint` declares abstract. The
Java class did not compile, and Kotlin reported six errors in three other directories as
"Cannot access 'Constraint' which is a supertype of 'NotInCallConstraint'. Check your module
classpath for missing or conflicting dependencies." The class was in the tree, in `srcDirs`, tracked
and not hidden - the message reads like a classpath problem and is not one. When a Java class fails
to compile, read the Java class.

### A future tidier shape: the media viewer's message bodies

`MediaViewerEvent.MessageBodiesResolved` carries `Map<Long, CharSequence>` and `MediaViewerViewModel`
converts each body back to `StyledString` when it folds the event into the state. It works, and no
style is lost, but the conversion belongs on the event side: `staged/viewer` declares
`Map<Long, StyledString>` there and the state receives it ready. Moving it is a one-line change in
the event plus deleting the map in the view model. Not done on purpose - the mechanical change would
put a working screen at risk for tidiness, and this is not a screen anybody is looking at today.

## What this app is (scope, decided 2026-12-22)

Two people, one conversation, native. The web page stays for the health screen only; the chat is the
ported native UI.

**In the first version**: text, pictures, replies, reactions, notifications.

**Deferred, present in the tree and not wired**: search. Nothing calls it and nothing needs to.

**Cancelled, and therefore removed where it blocks a build**: calls (ringrtc, group calls, the SFU
URL and its staging variant), stories, groups, polls. When one of these is the reason an import does
not resolve, the use goes - not a port of the feature. `Environment.Calling`,
`BackupDeleteJob`'s subscription cancel and `NotInCallConstraint` are already on the removed side of
that line.

## Where the app actually is (2026-12-22)

The wiring build installs **beside** the live app: `applicationId 'com.devicehealth.wiring'`, the same
`namespace 'com.devicehealth.app'`. It shares no data with the live install, and nothing about it
touches what Mazen already has on his phone. A real upgrade later means the live applicationId, a
versionCode above 131, and the same `.secrets/phonehealth.jks`.

Today the app that people see is the WebView: the health screen and the chat are both pages, and
`WatchService` posts the one notification. The native side is in the tree and reaches further than it
did - `conversation-port` is in `srcDirs`, `ConversationHostActivity` is declared in the manifest, and
the page reaches it through the `openNativeChat()` bridge, which `ChatEntry` turns into the host with
the two ids the conversation screen needs, off the main thread because the first touch of the database
runs the migrations. `NATIVE_CHAT` in `src/app.js` is the switch that decides whether the page paints
its own chat or calls the host. `NativeHealthActivity` and `NativeLoginActivity` are in the same
position.

**None of that has been compiled.** The last build number anyone has is 46, from `83dae5d6`; the
fourteen branches merged on 2026-12-22 and everything after them are unmeasured. Until a build runs on
this head, "where the app actually is" means "what is wired", not "what works".

What the port does carry today is the foundation the live app stands on: the camera, the image editor,
the key-value store and the media-send chain. That is why the reachable set is 55 of 57 layers - the
trimmed "webview only" build does not exist.

## Two things the sign-in form said wrong (2026-12-22)

`api()` treated every 401 as a dead session: it asked `/api/me`, signed the phone out and threw
`auth`, so a mistyped password came back as "session expired". A 401 from `/api/login` or
`/api/register` is now the worker's own answer and reaches the form as written; every other 401 keeps
the retry and the sign-out.

The button read "Sync" on first open and only became "Link device" after a round trip through
register mode. It says "Sign in" in login mode and "Create account" in register mode, from the first
moment, in both languages.

## The fourteen branches that were waiting (2026-12-22)

All of them are in `wire/stack` now, in this order: `bridge/design`, `bridge/app-adapter`,
`bridge/store`, `plan/page`, `feat/native-pin`, `feat/native-profile`, `visual/harness`,
`port/bubble-a`, `fix/slice-registration-util`, `fix/settings`, `feat/native-health-page`,
`feat/native-login`, `feat/native-chat-host`, `fix/bridge-push`. `bridge/worker` is inside
`fix/bridge-push`, so it did not need its own merge.

Two things a plain merge got wrong, both fixed here:

- **`MERGE-NOTES.md` was deleted.** Every branch was cut before the scope section existed, so its
  side of the merge says the file ends there. `.gitattributes` now gives this file and
  `glue/**/R.kt` a `merge=ours` driver: the notes and the generated bridges keep this branch's
  copy, and `gen-r-bridges.py` is re-run after any merge.
- **`fix/slice-registration-util` put the support URL back.** It restores `LEARN_MORE_URL` on the
  transfer screen, which is a help-centre article belonging to another product. The screen now
  renders the body as plain text, the `%1$s` slot is gone from `TransferAccount_body`, and the
  constant is deleted. A sentence that offers a link with nowhere to go is a dead control, so the
  sentence goes with the link.

## Links that left the app (2026-12-22)

A help-centre link needs no screen of ours and survives every string sweep, so the URLs were swept
the same way the words were. What went, and what replaced it:

- `CdsPermanentErrorBottomSheet` / `CdsTemporaryErrorBottomSheet` - the "learn more" button is out
  of both layouts, not just unlinked. A button that opens nothing is worse than no button.
- `SaveToPasswordManagerDialog` - the link and the sentence that offered it.
- `VerifyIdentityActivity` - the safety-number dialog's neutral "learn more".
- `EditProxyFragment` - the proxy description is plain text; `setLearnMoreVisible(false)`.
- `RemoteBackupsSettingsFragment` - the free-tier dialog's second button is a plain cancel now.
- `BackupsSettingsViewModel`, `PasskeySetupViewModel` - the click is a no-op until there is a page of
  ours to show.
- `AccountSettingsScreen` - `SectionFooter` lost its `url` parameter, and both "max reached" dialogs
  cancel instead of linking.
- `DeprecatedNotificationJob` - the website-APK branch is gone; the store page is the only link.
- `QrCode.kt` - the preview that drew a QR of the product's front page is deleted, and `QrView`'s
  design-time placeholder is not that URL either.
- `proxy_bottom_sheet.xml`, `StyledText.kt`, the username-link previews - sample data, changed.

`check-brand-urls.py` is in `check-all.sh` and refuses a new brand URL anywhere in the tree. The ten
that remain are listed in that script with what each one does; they are link *formats* the ported
code parses (username, sticker, call), the image CDN, the store page and the payment return URL.

**Open, and only the owner can decide it:** `cdn.signal.org` in `V340_ProfileAvatarFullUrl`. It is a
working endpoint - avatars are fetched from it - so pointing it somewhere else is a functional
change, not a cosmetic one. It is on the allowed list until that decision is made.

## One name, one version (2026-12-22)

The app is **Device Health** and the version is **1.4.2** everywhere it can be read: the manifest, the
gradle `version.properties`, the hand-written `org.thoughtcrime.securesms.BuildConfig`, the About toast
in `src/app.js` and its dictionary entry, and the two notification titles in `src/api.js` and
`src/sw.js`. The versionCode does not move - it is what an upgrade is measured against.

**`feat/native-settings-screen` is a wrong second copy of the settings screen and must never be
merged.** `feat/native-settings` is the one that landed.

## Six screens that could not be opened (2026-12-22)

`NativeHealthActivity`, `NativeLoginActivity`, `NativeProfileActivity` and `NativeSettingsActivity`
were classes with no `<activity>` element. Their own bridge objects caught the failure and said
nothing, so a tap on any of those entries did nothing at all - and a compile cannot see this,
because an undeclared activity is a valid class.

All four are declared now, `exported="false"`, portrait, the app's theme, and the four catches log
with `Log.e` instead of swallowing. `check-declared-activities.py` refuses a new one.

`PinActivity` and `ScanActivity` were in the same state and are declared too, but **nothing starts
them** - the page paints the PIN gate and the scan screen itself. They are inert until something
does, and they are the first candidates to delete if the page keeps both.

## The app could not go dark (2026-12-22)

`values/material3_colors.xml` maps every `signal_color*` alias onto a `signal_light_*` value, and
upstream switches all of them in `values-night/material3_colors.xml`. This tree never had that
file, so the dark palette - 46 colours, already present and already identical to upstream - was
never reached: the app was light in both modes.

`android/res/values-night/material3_colors.xml` is upstream's file at
`c05596c69b6af86bd7383ff32c30090f6d80d0d2` (v8.40.2), copied with a header naming that commit.

Everything else the account screen needs was already here and already theirs: `core_colors.xml`
matches upstream byte for byte, the light palette matches value for value, and the @ icon, the
person icon, the person-in-a-circle and the abstract avatar 01 are byte-identical vectors.
`/downloads/signal-assets.md` has the table with every value and the upstream path.

## The import sweep that ate an operator (2026-12-22)

The seven `Unresolved reference 'getValue'` errors on `2eba2cea` were mine, not the branch's.
`7fb88b1a` pruned "unused" imports by looking for the identifier in the file, and `getValue` is
never written in a file that uses it: `val state by viewModel.state.collectAsState()` compiles to a
call to it. Two files in the backups settings lost the import and nothing in the diff looked wrong.

Restored in both, and `check-delegate-imports.py` refuses the next one: any file that delegates with
`by` from a Compose state holder has to import `getValue`, and any `var ... by` has to import
`setValue`. An unused-import sweep must not touch either, and this is the guard that says so.

## The linked-account row goes native (2026-12-22)

`feat/native-account` brought `NativeAccount` (the data layer, the same worker routes the page
already calls), `NativeAccountActivity`, and its strings in both languages. It is wired the way the
other native screens are wired, and it is the first one that is actually reachable:

- `NativeAccount.ENABLED` is **true**, and `startIfEnabled()` opens the activity, with the catch
  logging.
- `NativeAccountActivity` is declared in the manifest, `exported="false"`, portrait, the app theme.
- `MainActivity`'s `openNativeAccount()` is the bridge method, next to `openNativeChat()`.
- The page's sheet: `#acctRow` (the row that says "linked account") calls it. The avatar inside the
  row keeps its own job, so a tap that started there is left alone, and in a plain browser there is
  no bridge and the row does nothing.

The token stays in the page's own storage; nothing new is written to the device.

## The sheet is ten rows (2026-12-22)

Out: chat wallpaper, change display name, change username, change password. The first went to the
other person's profile page, the other three to the account screen - which is why the account screen
had to be reachable first. Their handlers went with their rows, so no row points at a function that
is not there.

Clear-all is no longer owner-only: the row is not hidden for the other side, and nothing in the
handler checked it either. Both of them can wipe the conversation, and the confirm sheet still says
what it does before it does it.

## Every screen takes their theme, and a guard says so (2026-12-22)

116 colours and typefaces are written in the code across 14 files. `check-hardcoded-colors.py`
refuses a *new* one anywhere under `java/com/devicehealth`, and `hardcoded-colors.baseline` is the
floor it measures against: converting a screen means deleting its lines from that file as the
colours move into `res/values/colors.xml`.

The five screens we built ourselves repeat the same six colours in each file - `0xFF070B12` for the
background, `0xFF111820` for a card, `0xFFF1F5F7`/`0xFF0F1519` for text, `0xFF8FA1AC`/`0xFF6B7A85`
for secondary text, `0xFF26323C`/`0xFFE2E8EB` for a border, `0xFFFF6B6B`/`0xFFE5484D` for an error.
That is one palette spelled out five times, and none of it follows a night qualifier.

The heavier ones are the screens that host their views: `VideoEditActivity` (30),
`MediaPickerActivity` (13) and `ScanActivity` (14).

## The web takes their palette too (2026-12-22)

The chat chrome was already theirs under a WhatsApp-shaped name: `--wa-*` is now `--sg-*`, one name
per colour, and the duplicates are gone. The two skins (`hyperos`, `funtouch`) keep their shape -
radius, hairline, tile size - and take every colour from the `--sg-*` values, so neither skin is a
palette of its own any more. `--grn`, `--amb` and `--pur` stay ours: a healthy reading, a warning
and a fourth status colour have no equivalent in their palette, and they are status, not chrome.

`--font` is `system-ui` with a fallback list. Nothing is downloaded, because their app does not ship
a font either.

**One trap worth remembering**: an Android colour is `#AARRGGBB` and CSS reads eight digits as
`#RRGGBBAA`, so their `#33ffffff` divider rendered as opaque cyan. Eight-digit hex from their files
has to be converted to `rgba()` before it goes into the stylesheet.

## Core library desugaring is required, not a preference (2026-12-22)

`checkReleaseAarMetadata` failed with "requires core library desugaring": a dependency in this tree
(`org.signal:ringrtc-android:2.78.2` among them) is built against newer `java.time` and
`java.util` APIs than the platform has. The fix is a pair and it lives in `android/app/build.gradle`:

- `coreLibraryDesugaringEnabled true` in `compileOptions`
- `coreLibraryDesugaring 'com.android.tools:desugar_jdk_libs:2.1.5'` in `dependencies`

**Neither line may be removed**, and neither works alone: with the flag and no dependency the build
fails naming neither. `check-desugaring.py` refuses a tree that has one without the other.

## The chat header picture opens the peer profile (2026-12-22)

`feat/native-peer-profile` brought `NativePeerProfile` (the owner's view of the other account,
through `/api/manage/peer`), `NativePeerProfileActivity` and its strings. Wired the same way as the
account screen: `ENABLED` is true, `startIfEnabled()` opens it, the activity is declared
`exported="false"` portrait with the app theme, and `MainActivity` has `openNativePeerProfile()`.

The header picture had **two** click handlers, both calling the page's own `openProfile()`. There is
one now, and it asks the app first, falling back to the page in a browser.

## Their palette is the chat's, not the health page's (2026-12-22)

The owner looked at it and drew the line: **the health page and the settings page keep the web
theme they already had**. Everything else - the chat, and any screen that comes after it - takes
their palette.

So the two skins (`hyperos`, `funtouch`) are back to the exact colours they had before, and the
`--sg-*` values only reach the chat. The chat's own names are `--sg-*` because they are their
colours; the pages' names are the skin variables because they are ours. That split is the design,
not an accident: a screen that should follow their theme reads `--sg-*`, and a screen that should
keep the web look reads the skin variables.

## One colour, every screen - except the two that keep the web look (2026-12-22)

The colour picked in "chat colour & wallpaper" is the app's accent now, not the chat's: `data-acc`
on `<html>` sets `--acc`, `--acc-soft`, `--bub-me` and `--sg-primary`, so every screen that reads
the accent follows it. The health page and the settings page are the exception, and they are the
exception **by scope, not by rule**: `#scrHome,#scrSettings{--acc:var(--skin-acc)}` pins the skin's
accent on the section, and because custom properties inherit, everything inside those two sections
resolves back to the skin while everything outside follows the choice. No other rule changed.

Sheets and dialogs follow the choice, because they are siblings of the sections rather than
children: they are the chat's tools, not part of the settings page.

The audit for literal colours: of the 382 hex literals in the stylesheet, **three** rules touch
those two pages and none of them is a brand colour - a white button label, a white switch knob and
a neutral grey tint. Nothing needed converting.

## Core library desugaring (2026-12-22)

`checkReleaseAarMetadata` failed on `org.signal:ringrtc-android:2.78.2` and friends: they are built
against newer `java.time` and `java.util` APIs than the platform has. Two lines in
`android/app/build.gradle` fix it and **both are required**:

- `coreLibraryDesugaringEnabled true` in `compileOptions`
- `coreLibraryDesugaring 'com.android.tools:desugar_jdk_libs:2.1.5'` in `dependencies`

`check-desugaring.py` refuses a tree that has one without the other, because the build error names
neither.
## Stand-in classes (2026-12-22)

Some types their tree has and ours does not are named by code we did port. Each one gets a small
class of our own in the real package, with the members the call sites use, so the tree compiles
without pulling a dependency we do not want - a maps SDK in a device-health app is the obvious
example.

Every one of them is listed in `android/stubs.txt`. `check-javac-stubs.py` reads that list and
refuses a build when a stand-in file is gone and no real class has replaced it, because the javac
failure that follows is a couple of hundred "cannot find symbol" lines and the one that matters is
buried in them. When a real class does arrive, drop its line from the list.

The rule for the list: a class we wrote only to satisfy a reference. Not a ported screen, not our
own code.

The same guard also reads the imports inside those files: a stand-in that imports a class we never
ported reads as ordinary code and fails only when the build reaches it. An import that some file
outside the list also makes is left alone, because then something other than our own source is
providing it.

## Before a production deploy (2026-12-22)

Two bindings exist for test deployments only, and a production `dist/meta.json` must not carry
either:

- `MAX_ACCOUNTS` raises the two-account cap.
- `ALLOW_EXPORT` is what makes `GET /api/admin/export` exist at all. Without it the route answers
  404, which is the point: a route that answers with every message behind one key should not be
  reachable on the server that holds the real conversation.

`make_meta.mjs` adds both when it is given a fourth argument (the cap) and neither when it is not.
So the production command is the three-id form:

    node make_meta.mjs <account-id> <d1-id> <kv-namespace-id>

and the preview command adds the cap:

    node make_meta.mjs <account-id> <d1-id> <kv-namespace-id> 8
