# android-cli skill for phone-health

Google's `android` CLI skill, plus the device check we wired around it.

## What is here

| Path | What it is |
| --- | --- |
| `SKILL.md` | Google's skill, verbatim. `android/skills` at `c3391a1` (Dec 24 2026), path `devtools/android-cli/SKILL.md`. sha256 `dcfbfe2b95ac8151cd3e13ceb9bbd97d1893e13e92be4148fd5ca47a9408f7de` |
| `LICENSE.txt` | The repo's license, as shipped with the skill |
| `ci/journey-chat.sh` | Runs one journey on a real device: install the APK, open the chat, type, send, prove the text landed. Exits non-zero on any mismatch. |
| `ci/android-cli-device-check.yml` | GitHub Actions workflow that boots an emulator with KVM, runs the journey, and uploads every screenshot and layout dump as an artifact |

## Installing the CLI

```sh
curl -fsSL https://dl.google.com/android/cli/latest/linux_x86_64/install.sh | bash
```

It puts the binary at `~/.local/bin/android` and appends that to PATH in your shell profile.
Verified here: `android --version` → `1.1.17205650`; `android info` → sdk `/home/sandbox/Android/Sdk`.

`android skills add android-cli` also installs this skill into `~/.agents/skills/android-cli`
and `~/.gemini/config/skills/android-cli`, and `android init` drops the whole Google skill set
into `~/.android/cli/skills/`.

## Running the device check

```sh
export APK=/path/to/app-release.apk
export PKG=com.devicehealth.app
export OUT=journey-artifacts
bash ci/journey-chat.sh
```

It needs one online device or emulator. What it does, and what it writes to `$OUT`:

1. `android install --apks "$APK"`
2. launches the app, `01-launch.png`
3. optional first-run setup (`SETUP_SCRIPT=/path/setup.sh`)
4. opens the conversation and waits up to 90s for a text field, `02-chat-open.json` + `02-chat-open.png`
5. taps the compose box and types, `03-typed.json` + `03-typed.png`
6. taps the send button, or presses enter when no send button is found
7. re-dumps the layout and fails unless the sent text now appears in a node that is not the compose box, `04-sent.json` + `04-sent.png`

On failure it also writes `failure-layout.json`, `failure-screen.png` and `journey-summary.md`.
Selectors are discovered from the layout, so no resource ids are hard-coded. Override with
`INPUT_SELECTOR='id=*input*'` and `SEND_SELECTOR='desc=Send'` if discovery picks the wrong node.

## Pinned action versions

The workflow uses `actions/checkout@v7`, `actions/download-artifact@v8` and
`actions/upload-artifact@v7`, the current majors as of December 2026. The v4 artifact actions
run on the Node 20 runtime, which GitHub is retiring, so do not downgrade them.

## Standing rule: screenshots go to him, every time

Mazen's rule, given Dec 28 2026: every screenshot the CLI takes goes to him, every time.
A run that captures screens without delivering them is not done. In practice:

- the workflow uploads every PNG as the `journey-screenshots` artifact, and fails when the
  artifact would be empty;
- whoever runs the job sends the PNGs to him as images, not a path and not a summary.

## What this sandbox could not do

The CLI installs and runs here, but the emulator refuses to boot: the host has 1 CPU core and
the emulator requires at least 2, and there is no `/dev/kvm`. So no APK could be installed and
no screenshot could be taken from this machine. The journey script was exercised only up to
that point: it fails cleanly with `No online devices or emulators found`, exit 1, no false pass.

The workflow is where the loop actually runs: a GitHub-hosted runner has 4 cores and KVM.
