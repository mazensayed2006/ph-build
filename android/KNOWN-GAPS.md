# What a test build does not do yet

Every line here is a class the tree names and does not have, answered by a stand-in that compiles
and returns nothing. The screen opens; the thing on it does not work. This list exists so that
nobody has to discover them by tapping, and so the person testing hears it before they find it.

Nothing here is a decision to leave it out. It is the order things were built in.

## The chat

| what | answered by | what a tester sees |
|---|---|---|
| recording a voice note | `MicrophoneRecorderView` | the hold-to-record button does nothing |
| playing a voice note | `VoiceNotePlayer`, `VoiceNotePlayerCallback` | a voice note appears and will not play |
| video playback | `BlobDataSource`, `ChunkedDataSource`, `PartDataSource` | a video opens on a black frame |
| the reactions sheet | `ReactionsViewModel`, `ReactionViewPagerAdapter` | long-press shows the sheet and it stays empty |
| "typing…" | `TypingIndicatorView` | the indicator never appears |
| @mentions | `MentionRenderer` | the mention shows as plain text |
| media overview | `MediaOverviewViewModel` | the shared-media screen lists nothing |
| a very long message | `LongMessageViewModel` | the long-message view opens empty |

Text, pictures, replies, notifications, the theme, the settings page and the health page do not
depend on any of these.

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

- **The registration error shows as a footnote.** "The server's accounts are full" appears under the
  button at the bottom of the screen, styled like a note. It belongs beside or above the button and
  it should read as an error. Recorded here so it is not lost; not touched yet.
