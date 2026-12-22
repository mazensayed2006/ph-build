# What a test build does not do yet

Every line here is a class the tree names and does not have, answered by a stand-in that compiles
and returns nothing. The screen opens; the thing on it does not work. This list exists so that
nobody has to discover them by tapping, and so the person testing hears it before they find it.

Reviewed against `0928130e` (wire/stack), by reading the tree rather than this file's own history.

Nothing here is a decision to leave it out. It is the order things were built in.

## Still a stand-in

| what | answered by | what a tester sees |
|---|---|---|
| recording a voice note | `MicrophoneRecorderView` | the hold-to-record button does nothing |
| video playback | `PartDataSource`, `BlobDataSource`, `ChunkedDataSource` | a video opens on a black frame |
| "typing…" | `TypingIndicatorView` | the indicator never appears |
| @mentions | `MentionRenderer` | the mention shows as plain text |
| media overview | `MediaOverviewViewModel` | the shared-media screen lists nothing |
| a very long message | `LongMessageViewModel` | the long-message view opens empty |
| the registration-lock PIN screens | `SvrSplashFragment`, `CreateSvrPinFragment`, `ConfirmSvrPinFragment` | the graph opens on an empty screen |

The PIN row is the odd one: the two activities, the graph and the layouts are real, and the three
destinations the graph names are not, so the graph needs them to exist before it will build. The PIN
this app asks for is its own lock screen; these screens are only reached if the registration flow
ever asks for a Signal PIN.

Recording is the one that looks worse than it is: `AudioRecorder` and the whole recording session
underneath are real, and the panel already drives them. What is missing is the view that starts a
recording when the button is held - `MicrophoneRecorderView` answers "not recording" to every
question, so nothing ever starts. Video is the reverse: the player, its source factory and the
player pool are real, and the three data sources they read from are the stand-ins.

## Working now, and was on this list before

- **Reactions.** The bottom sheet, the conversation view, the recipients list, the repository and
  the view model are all real files, and the conversation wires them: the long-press overlay, the
  sheet, the any-emoji sheet and the reaction sends.
- **Playing a voice note.** `VoiceNotePlayer`, the player view, the media controller and the
  playback session are real, and the playback service is declared in the manifest with the
  `mediaPlayback` type and the media button receiver, so a note plays and a headset press reaches
  it.

Text, pictures, replies, notifications, the theme, the settings page and the health page do not
depend on anything in the table above.

## Not in this app at all

Calls (`service.webrtc.*`, `CallIntent`, `ProximityLock`), groups (`ChooseNewAdminActivity`,
`RemoveFromGroupDialog`, `GroupMemberListView`, `GroupLinkBottomSheetDialogFragment`), Giphy,
blocked users, the backup preference screens, and the interstitial that appears when sharing. They
are stubs because the screens that use them are not part of this build, not because they are broken.

## Carried over whole, not stubbed

`AuthWebSocketGate` and `NotConnectingReason` are their own files. A gate that answers wrongly does
not fail loudly - it stops the socket, and a chat that cannot receive looks exactly like a chat
where nobody wrote.

## Waiting on a decision, not on work

- **Where the registration error sits.** It is its own red line now, not a grey footnote, but it
  still sits under the buttons at the bottom of the card. It belongs above them, next to what the
  person just pressed. Recorded here so it is not lost; not moved yet.

## Made here because the reference has nothing

Six names the ported layouts and themes use, and the reference app has no such resource at all. They
are defined in `ported-res/values/ported_gaps_names.xml` and `ported_gaps_colors.xml` in the theme's
own family, not as random values:

- `color/blue`, `color/conversation_list_selected_color`, `color/conversation_scroll_to_bottom_foreground_color`,
  `color/media_overview_toolbar_foreground`, `color/signal_colorOnWarning`, `color/signal_transparent_60`
- `style/Signal.Widget.Button.Small.Primary` (a Material3 button at 32dp with 14sp text)
- `drawable/ic_video_light` aliases `@drawable/ic_video`, the same camera mark this app already ships

If the reference grows real versions of these, take theirs and drop these lines.
