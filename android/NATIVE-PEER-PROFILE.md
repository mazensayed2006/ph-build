# Native: the other account's profile

The screen the owner opens from the other person's picture in the chat.

**Not wired in.** No manifest entry, nothing points at it, and it is reached only through
`NativePeerProfileActivity.startIfEnabled` once someone decides to.

## Rows

| # | row | icon | what it does |
| --- | --- | --- | --- |
| 1 | avatar 96dp, name, chevron | `ic_avatar_abstract_01`, `symbol_chevron_right_24` | static |
| 2 | **Mute** / **Unmute** · **Search** | `symbol_bell_slash_24` · `symbol_search_24` | Mute toggles the page's `ph_mute`; Search points at the chat |
| 3 | **Disappearing messages** + state "Off" | `symbol_timer_24` | needs the worker's message TTL |
| 4 | **Nickname** | `symbol_edit_24` | `POST /api/manage/peer {displayName}` |
| 5 | **Chat color & wallpaper** | `symbol_color_24` | opens the picker (not built yet) |
| 6 | **Sounds & notifications** | `symbol_bell_24` | shows the chat's current state (On) |
| 7 | **View safety number** | `symbol_safety_number_24` | shows a 60-digit number, 12 groups of 5, derived from the account id and username and stable for it |
| 8 | **Username** | `symbol_at_24` | `POST /api/manage/peer {newUsername}` |
| 9 | **Change password** | `symbol_person_24` | `POST /api/manage/peer {newPassword}` |
| 10 | **Current password** + show/hide | `symbol_visible_24` | `GET /api/manage/peer`, stars until shown |
| 11 | **Shared media** | — | section header, empty state |

Removed: Video and Audio (calls), groups, stories, polls and payments.

## Behaviour

- The password is shown as one dot per character and only after tapping Show; it hides again every
  time the screen is rebuilt, so reopening the page never shows it.
- A password change signs the other side out on the worker (`relogin: true`, all their sessions are
  deleted), so the next sign-in uses the new one.
- The nickname is the peer's display name on the worker, not a local label.
- Mute is the same switch the page uses: `localStorage.ph_mute` is `1` when the chat is muted, so the
  screen and the chat agree.
- The safety number is a display number for this app. It is not a Signal safety number and is not
  cryptography; it is stable so it looks and behaves like one.

## Numbers

Same sources as the account screen: row padding 16dp/16dp, icon 24dp with a 24dp gap, divider
16.25dp padding and a 1.5dp line, `gutter` 16dp, Material3 type scale. The avatar here is 96dp
because the contact profile draws it larger than the edit-profile screen; that one number comes from
the screenshot Mazen sent, not from a file in this repo.

Colours are the `signal_color*` resources. Icons are their drawables. The font is the device default.

## Icons

The ported drawables live in `android/ported-res/drawable/`, not `android/res/drawable/`, and Gradle
reads both. `symbol_timer_24`, `symbol_timer_slash_24` and `symbol_safety_number_24` are there and
match upstream; `symbol_visible_24` and the rest are in `android/res/drawable/`. Every icon on this
screen is one of theirs.
