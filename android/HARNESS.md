# The JVM harness: catching the phone's crashes before the build

Every bug this file exists for reached the phone first. A compiler never saw it, a static check never
saw it, and the only signal was a tap that crashed or a button that did nothing:

| what happened on the phone | what the harness does now |
| --- | --- |
| `ControllableViewPager` named in a layout, missing from the tree | inflates every layout under `res/layout` and fails with the file, the line and the class |
| `PassphraseCreateActivity` started by code, never in the manifest | resolves every declared component and launches every declared activity |
| 43 more activities and receivers started by name and never declared | the same two checks, on the whole manifest |
| "Disappearing messages" navigated to a hand-made `NavDirections` with `actionId 0` | walks every navigation graph and refuses an action with no destination, and a literal action id in code |
| a duplicated `onResume` that only the build found | the merge gate compiles release Kotlin and release Java before it runs anything |

It is Robolectric on the JVM. No device, no emulator, no account, no APK. It runs in the codespace.

## Running it

```bash
bash android/harness.sh                  # all of it, on the debug variant
bash android/harness.sh --variant release  # only if this module ever grows a release unit-test task
bash android/harness.sh --test 'com.devicehealth.app.harness.NavigationGraphTest'
bash android/harness.sh --quiet          # what check-all.sh and the build use
```

The default is **debug** because this module has no `:app:testReleaseUnitTest` task: AGP only makes
the debug one here, and asking for the other dies inside Gradle with a task-selection error instead
of a test result. The tests are the same sources in every variant, and `ci/merge-gate.sh` still
compiles release Kotlin and release Java before it runs them, so the shipped variant is what gets
compiled. If a variant has no unit-test task, the script says so and runs the debug one rather than
failing on a task name.

The report is printed at the end and written to `android/app/build/harness/report.txt`, with full
stacks. The exit status is the tests' own.

It is wired in twice, so it cannot be skipped by accident:

- `android/check-all.sh` runs it on the tree as it is (`PH_SKIP_HARNESS=1` skips it on purpose);
- `ci/build-release.sh` runs it before Gradle assembles anything, and a failure stops the build.

## The merge gate

```bash
bash ci/merge-gate.sh                     # this working tree, uncommitted work included
bash ci/merge-gate.sh feat/chat-store     # any branch: fetched, checked out, thrown away afterwards
bash ci/merge-gate.sh origin/feat/x --checks   # also run android/check-all.sh
```

It compiles `:app:compileReleaseKotlin` and `:app:compileReleaseJavaWithJavac`, then runs the harness,
and prints `GATE PASSED` with the SHA or dies with the failing step and the log path. A branch that is
not the current one is checked out into `/tmp/merge-gate-<sha>`, so the gate never touches the tree
you are working in. Cold it is 6 to 12 minutes on the 4-core codespace, warm about 3.

**Run it before every push to `integration/chat`.** It is one build cycle, and it is the build cycle
that does not need a phone.

## What each test does

`EveryLayoutInflatesTest` reads the layout names from the app's own `R.layout`, so a layout added by
any track agent is covered the moment it compiles and the list cannot drift. Each layout is inflated
under both of this app's themes, attached and not attached to a parent (a `<merge>` root only inflates
attached, and the ported screens and ours do not share a theme). A failure names the layout, the line
and the class the parser named.

`EveryDeclaredComponentStartsTest` reads `AndroidManifest.xml` and checks two things: every declared
activity, service, receiver, provider and the `Application` resolves to a class of that kind, and
every declared activity survives `create -> start -> resume -> visible`. A layout naming a class that
does not exist, a font that is not in the APK, a screen that reads a dependency before it is
initialized: all of those throw here.

`NavigationGraphTest` walks every `res/*/navigation/*.xml`: destination ids are unique per graph, the
start destination is in its own graph, every action points at a destination some graph declares
(including the graphs another graph pulls in with `<include app:graph>`), and every destination class
exists, is a `Fragment`/`Activity`/`DialogFragment` as declared, is not abstract, and has a no-arg
constructor (the navigator builds destinations by name).

`DeadRowTargetsTest` reads the source: every `R.id.action_x` named in code must be an `<action>` some
graph declares, no `NavDirections` may carry a literal `actionId`, and `safeNavigate(<literal>)` is
refused. This is the dead-button class, the one that leaves no trace on the phone. The `glue/` R
bridges are skipped: they are a list of resource ids, not navigation.

`CoreFlowsTest` builds the three flows far enough to prove they are still wired, with fakes: the send
path writes the row before it touches the network and a retry reuses the client id, a recorded note
becomes a `voice` attachment, and a picked file keeps the kind the worker expects.

## The baseline: what is excused, and what is never excused

Many screens in this app cannot open without an account or a database. Under Robolectric they throw,
and that is not a bug. `android/harness/baseline.tsv` records those once, by case and by exception
class:

```
activity	org.thoughtcrime.securesms.starred.StarredMessagesActivity	java.lang.IllegalStateException	needs a registered account
```

Rules:

- **Never excused**: a failure whose cause says a class does not exist (`ClassNotFoundException`,
  `NoClassDefFoundError`, `VerifyError`, `ActivityNotFoundException`), and anything `DeadRowTargetsTest`
  reports. Those are the crashes this harness exists for; the harness refuses a baseline entry for them.
- **Excusable**: everything else, once somebody has read the exception and decided it is the app's
  state rather than its wiring.
- **It is a ratchet**: the same case failing with a different exception class fails the build again,
  and a case that stops failing is reported as `STALE` so the line gets deleted.

On a tree with no baseline entries the first run is red on purpose: it prints the exact lines it wants,
and none of them are added until somebody has looked at them. To record a reviewed run:

```bash
bash android/harness.sh
bash android/harness.sh --accept-baseline   # writes android/harness/baseline.tsv
git diff -- android/harness/baseline.tsv    # read it before you commit it
```

The first run also downloads Robolectric's `android-all` jar for SDK 34 (about 100 MB) into
`~/.gradle`. After that it is offline.

## What it deliberately does not do

- It is not a UI test. It does not type into the compose bar, scroll a sheet, or check that a bubble
  looks right. `android/visual/` is the screenshot harness for that, and it needs a real screen.
- It does not replace `android/check-all.sh`. Those checks read the source and are cheaper; this one
  runs it. Both run in the gate.
- It does not test the Worker or the bridge. Those are Node suites under `test/`, run by
  `check-all.sh`.
- It cannot see a bug that only shows on a device: a native library that is missing, a permission
  that was denied, a camera that answers nothing. Those still need a phone.

## Adding a test

Put it in `android/app/src/test/java/com/devicehealth/app/harness/`, build a
`Harness.Results("<kind>")`, record `pass`/`fail`/`failHard`, and end with `Harness.assertClean(results)`.
That gives you the baseline, the report, and the failure message for free. `failHard` is for a fact
about the tree that no baseline entry may excuse.

Use `Harness.resDirs()` and `Harness.sourceDirs()` rather than a list: they read the same
`res.srcDirs` / `java.srcDirs` lines the build reads, so a new layer cannot make the harness quietly
stop looking at it.
