| | |
| :--- | :--- |
| **Haptics Studio** | [Overview](../../README.md) · [Design & Integration](../design-and-integration/README.md) · [Source Code](../building.md) · [Architecture](../architecture.md) |
| **Haptics SDK** | [Overview](https://github.com/basslet/haptics-sdk) · [Getting Started](https://github.com/basslet/haptics-sdk/blob/main/docs/getting-started.md) · [Documentation](https://github.com/basslet/haptics-sdk/blob/main/docs/README.md) |
| **Haptics Studio Examples** | [Overview](https://github.com/basslet/haptics-studio-examples) · [Guidelines](https://github.com/basslet/haptics-studio-examples/blob/main/1%20Design%20Guidelines/README.md) · [Examples](https://github.com/basslet/haptics-studio-examples/blob/main/2%20Design%20Examples/README.md) · [Code](https://github.com/basslet/haptics-studio-examples/blob/main/3%20Integration%20%26%20Code%20Snippets/README.md) · [Knowledge](https://github.com/basslet/haptics-studio-examples/blob/main/4%20Knowledge%20Base/README.md) · [Skills](https://github.com/basslet/haptics-studio-examples/blob/main/5%20Skills/README.md) |
| **General** | [Code of Conduct](../../CODE_OF_CONDUCT.md) · [Contributing](../../CONTRIBUTING.md) · [License](../../LICENSE) · [Security](../../SECURITY.md) |

# Mobile App: Build Plan

**Goal:** the iOS and Android sample apps in [`companion/`](../../companion) become the designed app: four play modes, pairing with the desktop, and demos, lessons and phone details without it.

**Architecture:** two native apps with the same units under the same names. What decides *when* and *what* to play or draw is pure code, tested on both platforms against one shared set of expected results. Only thin adapters touch the motor, the sound and the network.

**Tech stack:** Swift and SwiftUI, iOS 17 or later; Kotlin and Compose, Android 12 (API 31) or later. Beyond the platforms' own libraries, both apps use only the Socket.IO client they already have.

**Design:** [mobile-app.md](mobile-app.md), with every screen in [`mobile-mockups/`](mobile-mockups). Where the two differ, the design wins. Work is tracked in [#97](https://github.com/basslet/haptics-studio/issues/97).

**State:** all parts but the test round are built. Where building led to another decision than this plan had, the text says what was decided, with a link. All decisions are listed on [#108](https://github.com/basslet/haptics-studio/issues/108).

## Does the SDK Have What the App Needs?

Yes, and it stays as it is. Checked on 2026-12-25 with the SDK at `03b22a1` by rendering the 132 clips of the sample and tutorial projects; 9 hold no haptics, which leaves 123.

| Need | Answer |
| :--- | :--- |
| iPhone: play a clip | The split AHAP keeps emphasis and frequency, and cuts continuous events at Apple's 30 s limit |
| Android: play a clip as a waveform | Works on every phone. Emphasis is mixed in; this method has no frequency |
| Android 16: play a clip as an envelope | Has frequency but **no emphasis**, which 75 of the 123 clips use. Accepted for this build (decided 2026-12-25): the fix is a larger story, and Android's [builder that mixes both](https://developer.android.com/reference/android/os/VibrationEffect.Builder) arrives only with version 37.2 |
| Draw the ring | The desktop's `get_clip` reply carries the clip's envelopes |
| Simulate a simpler phone | Strength, frequency and range are changed on the phone in what is already rendered. Without emphasis, a clip is rendered again with its emphasis taken out |
| Demos and lessons without the desktop | Rendered once, by a script, and shipped inside the apps |

What follows for an Android phone with envelopes:

- "As designed" plays the envelope. Its ring still draws the clip as it was designed, dots and colours included, on every phone; what this phone leaves out is said in words beside the length, "without emphasis". Only the ring of a simulated phone is drawn as it plays.
- In the simulation, Envelope fixes the emphasis switch to off, like every setting a method cannot do.
- **Lessons, the test tap and the first screen play a clip with emphasis as its waveform,** so that what they show is felt ([decided](https://github.com/basslet/haptics-studio/issues/125#issuecomment-8109404089)).
- **A clip made only of emphasis plays as a waveform:** one whose envelope never reaches 2 % strength. That is 7 of the 123, the clip of the Emphasis lesson among them.
- **An envelope may have more points than the phone promises to take,** which is [16](https://developer.android.com/reference/android/os/vibrator/VibratorEnvelopeEffectInfo) at least and enough for 73 of the 123 clips: [Android splits it by itself](https://developer.android.com/reference/android/os/VibrationEffect.WaveformEnvelopeBuilder) ([decided](https://github.com/basslet/haptics-studio/issues/125#issuecomment-8103752721)). Above 5,000 points the clip plays as its waveform, because Android drops a larger call without an error; so does a clip with more points than milliseconds, because each point lasts 1 ms or more.
- **The strength of an envelope is the clip's amplitude** (`WaveformEnvelopeBuilder`), and its sharpness becomes a frequency over the range in which the phone's vibrator reaches 0.5 g. The builder takes the amplitude as a share of what the motor can do at that frequency, so a wider range makes clips of low sharpness much weaker than their waveform. A phone that reports no such range plays waveforms ([#148](https://github.com/basslet/haptics-studio/issues/148)).
- **The app plays points from 1 ms on, also where the phone reports a longer shortest one:** a Pixel 10 reports 20 ms and plays them whole ([#148](https://github.com/basslet/haptics-studio/issues/148)).

On a phone without envelopes, Mid-range changes nothing. It is shown, not selectable, with "This is what your phone does".

## Rules for Every Part

- iPhone only (`TARGETED_DEVICE_FAMILY = 1`). Android compiles against and targets API 36.
- No library is added without a decision on the card.
- The values below are named constants in one file per app, because phone tests may change them.

| Value | Set to |
| :--- | :--- |
| Bars in the ring | 72; at most one emphasis dot in three bars |
| A full turn | 1 s for clips under 1 s, else the clip; in Loop always the clip |
| Played bars stay lit | at least 300 ms |
| Tap or hold on a playing one-shot | 400 ms, for clips of 1 s or longer |
| Scroll | 12 steps a turn, hits at least 50 ms apart. On Android a clip that plays as a waveform keeps 90 ms, and a hit that follows closely is shorter (below) |
| Swipe on the clip name | 40 points |
| Silence in a waveform that turns an Android motor off | from 80 ms, written by the Haptics SDK ([#147](https://github.com/basslet/haptics-studio/issues/147)) |
| Simpler phone | range ends at least 10 % apart; "full or nothing" switches at 2 % strength |

On Android the motor stays busy for 80 to 95 ms after a waveform that ends by itself, and for about 65 ms after one that is cut off; a waveform sent in that time starts late and loses the force of its first steps ([#149](https://github.com/basslet/haptics-studio/issues/149)). So in Scroll, for a clip that plays as a waveform: hits stay 90 ms apart, a little more than the 80 ms a Pixel 9 needs for each ([#182](https://github.com/basslet/haptics-studio/issues/182)), and a hit T ms after the one before it in the same turn, T up to 500 (the slow end of Scroll), plays only its first max(30, T − 95) ms of haptics. Where that would lose half of the clip's strongest step, nothing is cut. The sound is never cut to the length of the haptics, so after a fast turn the haptics of the last hit end before its sound; the next hit stops both. The first hit of a turn is not cut, so in a turn that starts fast, or that speeds up at once, one hit can be late or weak. An envelope needs none of this, and nothing is cut in One-shot and Loop, however fast they are pressed. The expected results in `companion/shared` hold the 50 ms of both apps, not this.

- Screens are checked at these sizes, in points or dp: 375 by 667 (small phone), 390 by 844 (the mockups), 466 by 678 (iPhone Duo folded), 951 by 669 (iPhone Duo unfolded), 841 by 701 (Android unfolded), and once with the largest text size.

**How long a clip is.** A clip is as long as its haptics; that is the ring and the length shown. In One-shot and Hold its sound plays to its own end, and the clip has `ended` only when both are over; until then a release in Hold, a finger on a playing one-shot and leaving Play stop both. In Loop both repeat with the length of the haptics, so the sound is cut or filled with silence; otherwise the two drift apart, because in 42 of the 90 sample clips whose sound was measured they differ by more than 10 ms, and by up to 1.6 s. A trimmed clip ends at its trim, sound included. Only the open clip and its neighbours are decoded, and sounds over 30 s are streamed.

## Code, CI and Coverage

**Code**

- **Swift 6 language mode** with strict concurrency, so the compiler finds the calls Core Haptics makes off the main thread. SwiftUI with `@Observable`; UIKit only where SwiftUI has no answer.
- **Kotlin and Compose** with coroutines and `StateFlow`, at the versions the sample app uses, raised only when a part needs it. The code package becomes `io.github.basslet.hapticsstudio` in a1, before new files are added.
- **Warnings are errors** in both apps, Android Lint included. Swift is formatted with the `swift format` that comes with Xcode; Kotlin keeps the sample app's style, two spaces, with no extra tool.
- A source file stays under 400 lines and a function under 60.
- Every visible word sits in the String Catalog or `strings.xml`. The apps are in English; a translation needs no code change.
- The bundle and application identifier stays, so the app installs over the first pre-release. Settings are kept in `UserDefaults` and `SharedPreferences`; clips of a project only in the cache.
- No tracking, no analytics, no crash reporter. Logs name no address, code or project.
- Files taken from the sample apps keep their licence header.

**CI,** three jobs on every pull request into `main` or `integration/**`, all green before a merge:

| Job | Runs on | Does |
| :--- | :--- | :--- |
| Desktop | `macos-latest`, as today | Link check, audit, type check of the main process, both test suites |
| iOS | `xcode-27`, with Xcode 27.2 chosen by name | Format check, build, unit tests on a simulator, coverage |
| Android | `ubuntu-latest`, Java 17 | Lint, unit tests, coverage, and a debug APK to download |

Tests that need an emulator, the test desktop or the comparison with a picture run on the build Mac, and the pull request names what ran.

**Coverage**

- **The five pure units: at least 90 % of lines,** checked in CI from the reports Xcode and the Android build tools already write. Every rule of the design has its case in `expected/`, which counts for more than the number.
- **`Player` and `Desktop`:** no number. Every row of the play modes, of leaving Play and of the message table has a test.
- **Screens:** no number. Every picture has a UI test.
- **A test has to be able to fail:** the review of each part breaks one rule on purpose and sees a test turn red.

## Units

The same on both platforms. The first five are pure: they know no clock, screen or phone.

| Unit | In | Out |
| :--- | :--- | :--- |
| `Shape` | a clip's `haptic` JSON and its trim | amplitude, frequency and emphasis points, length in ms; empty when there are none |
| `Ring` | shape, mode, elapsed ms or none | 72 bars, each with height 0 to 1, hue 0 to 5, lit, or "after the end"; dots with their bar and strength |
| `Dial` | angle of the grip, whether it was ever turned | the 12 steps with their brightness, the grip, the arrows |
| `PlayLogic` | mode and length; then `on(event, atMs)` with press, release, cancel, turn(degrees), activate (screen reader), leave, ended | `start` and `stop` |
| `Simpler` | a shape, or a rendered clip, and the settings | the same type with less in it |
| `Player` | commands, a rendered clip, its sound | calls to `Motor` and `Sound`, two small interfaces a test can replace |
| `ClipLibrary` | the `clips` folder of part 1 | demos and lesson clips |
| `Desktop` | the desktop's messages | connection state, project, clips; every clip is on the phone before it can be pressed |

Two rules for `Simpler`, because rendered clips differ from the clip's own numbers:

- In AHAP, the values of both curves and the strength of a tap are square roots; the sharpness of a tap is not. A root is compared by its square, so 25 to 75 % means the same on both platforms.
- Where the line between two points crosses a limit, a point is added at the crossing. For "full or nothing" that is a step.

Part 1 adds the folder `shared` to `companion`, written by one script from the sample projects. In it, `clips/` holds shape, sound, AHAP and waveform of each clip, both with and without emphasis. `expected/` holds one file per pure unit, plus lengths ("785 ms") and ages (">2 min ago"), each a list of cases such as:

```json
{"unit": "PlayLogic", "case": "a hold stops a long one-shot", "mode": "oneshot", "lengthMs": 30000,
 "events": [["press", 0], ["release", 80], ["press", 5000], ["release", 5500]],
 "commands": [["start", 0], ["stop", 5000]]}
```

A changed rule changes `expected/` first; then both apps fail until they follow.

## Messages From the Desktop

An app that knows the new replies says `protocol=2` when it connects, and only such an app gets them. The older sample apps and the Quest app get the replies they know, because the Quest app would write a `null` into its clip file. The first and the last two rows are for everyone. `get_android_pwle`, the envelopes for Android, follows the rows of `get_android`.

| Message | Before | After |
| :--- | :--- | :--- |
| Every reply to a request | goes to all paired devices | goes to the device that asked |
| `get_clip`, `get_current_clip`, `clip_update`, `get_ahap`, `get_android` for a clip without haptics | an empty object without the clip's id, or no reply | the clip's id and `null` |
| The same for a trimmed clip | the whole clip, the trim not mentioned | haptics up to the trim, and `trimAt`, so the phone can cut the sound; a trim is announced like any other edit |
| `get_clip`, `get_current_clip`, `clip_update` for a clip with a sound | nothing says whether the sound changed | `audio.version`, so that an edit of the haptics does not fetch the sound again |
| `get_ahap`, `get_android` | emphasis always in | `emphasis: false` leaves it out; the reply repeats the flag |
| `set_current_clip` from a phone | reaches the other phones only through the desktop's window | the server tells the other phones itself |
| `current_project` | no version | `protocol: 2` from the desktop too, so the app can tell an older desktop and say so |

## Parts

Each part is one pull request into `integration/mobile-app`, small enough to be read whole, with its tests. It starts when the parts it needs are merged there.

| # | Part | Needs | Done when |
| :--- | :--- | :--- | :--- |
| 1 | **Shared clips, expected results, CI** ([#101](https://github.com/basslet/haptics-studio/issues/101)) | | The script writes the same files twice in a row; fewer than 10 demos, each with sound; the clips of the lessons; cases for 50 ms, 30 s, 45 s and empty clips, and for a sound longer than its haptics; both apps have a test target; the iOS and Android jobs run |
| 2 | **Desktop messages and a test desktop** ([#110](https://github.com/basslet/haptics-studio/issues/110)) | | A test for each row above; a script that runs the desktop's real server without a window, on a port of its own, with a fixed pairing code commands to edit, trim, select, stop and start, and a switch that makes it answer like an older desktop; it fails when the port is taken |
| 3 | **Desktop: address and second phone** ([#118](https://github.com/basslet/haptics-studio/issues/118)) | | The Devices panel shows the address; the announcement goes on while a phone is connected |
| i1, a1 | **Foundations:** the five pure units, constants, colours ([#119](https://github.com/basslet/haptics-studio/issues/119), [#122](https://github.com/basslet/haptics-studio/issues/122)) | 1 | Every expected result passes on the platform |
| i2, a2 | **Playback:** `Player`, `Motor`, `Sound`, `ClipLibrary` ([#102](https://github.com/basslet/haptics-studio/issues/102), [#105](https://github.com/basslet/haptics-studio/issues/105)) | i1, a1 | With a recorded motor: every row of "Play modes" and every way of leaving Play gives the right calls in the right order; a demo plays without network; no motor at all is no error |
| i3, a3 | **Connection:** `Desktop`, pairing code, typed address, reconnecting ([#120](https://github.com/basslet/haptics-studio/issues/120), [#123](https://github.com/basslet/haptics-studio/issues/123)) | i1, a1, 2 | The app takes a port as a launch argument. Against the test desktop: pair, receive, edit, trim, follow and pick a clip with two phones, server stopped and back, an older server |
| i4, a4 | **Play screen:** ring, modes, clip list, swipe, simpler phone, unfolded layout ([#103](https://github.com/basslet/haptics-studio/issues/103), [#106](https://github.com/basslet/haptics-studio/issues/106)) | i2, a2 | Pictures `Play-*`, `Short*`, `Long*`, `Simpler*` (on Android without Envelope until a7), `Fold`; leaving Play stops the clip, turning and folding do not; changed settings of the simpler phones survive a restart |
| i5, a5 | **First start and connecting** ([#121](https://github.com/basslet/haptics-studio/issues/121), [#124](https://github.com/basslet/haptics-studio/issues/124)) | i3, i4, a3, a4 | Pictures `Start*`, `Connect-*`, `Paired-*`; permission refused and nothing found |
| i6, a6 | **Learn, Settings, This phone** ([#104](https://github.com/basslet/haptics-studio/issues/104), [#107](https://github.com/basslet/haptics-studio/issues/107)) | i4, a4 | Pictures `Learn*`, `Settings*`, `Phone-*`, with the network off; an iPad says it has no haptics |
| a7 | **Android envelopes** ([#125](https://github.com/basslet/haptics-studio/issues/125)) | a6, and [#96](https://github.com/basslet/haptics-studio/pull/96) in `main` | Envelopes play where they fit, waveforms otherwise and for clips made only of emphasis; the demos gain their envelopes; `get_android_pwle` follows the table above; picture `Simpler-Android` |
| 4 | **Test round and documentation** ([#108](https://github.com/basslet/haptics-studio/issues/108)) | all | See below |

Every screen part also has: VoiceOver or TalkBack can do everything a finger can, the largest text cuts nothing off, and Reduce Motion is followed.

## How It Is Tested

| Layer | Proves | Runs |
| :--- | :--- | :--- |
| Expected results | Both apps draw, stop, repeat and simplify alike | CI |
| Recorded motor and sound | The right clip starts and stops at the right moment, with a clock the test moves | CI |
| Android's own list of vibrations, `dumpsys vibrator_manager` | The system took the vibration, when it started and ended. Expected to work on the emulator, which a2 confirms first | Before a merge that touches playback |
| The test desktop | Phone and desktop understand each other, with the app in a simulator | Before a merge that touches messages |
| UI tests on simulators and emulators | Every state can be reached and looks like its picture: the test saves a picture under the same name, and the reviewer compares the pair | Before a merge of a screen |
| Real phones | Everything that is felt or heard | The test round |

Simulators and emulators have no motor. **Nothing before the test round shows how a clip feels, how fast a press answers, whether sound and haptics stay together, or whether a phone finds the desktop by itself.**

### Test round on real phones

On builds from `integration/mobile-app`, with at least one iPhone and one Android phone, better also an older Android phone and a foldable. Without the enrolment of [#58](https://github.com/basslet/haptics-studio/issues/58), a build on an iPhone needs a free Apple account and [runs for 7 days](https://developer.apple.com/support/compare-memberships/).

1. The measurements of [#100](https://github.com/basslet/haptics-studio/issues/100): hits 50 and 100 ms apart, loops without a stumble, delay from touch to vibration, what the phone reports, silent mode and battery saver.
2. The list under "Done when" of [#97](https://github.com/basslet/haptics-studio/issues/97), with and without the desktop.
3. The three simpler phones beside real ones.
4. What fails becomes a pull request into the same branch, and its check is repeated.

### Final review

After the test round and before `main`, the whole branch is read as one change, by reviewers who built none of it: correctness against the design and this plan; security, meaning what a stranger on the network, a hostile desktop or a damaged project can do to the phone; accessibility; and a second opinion from different tools. Findings are fixed and the phone checks they touch are repeated. Then one pull request brings the branch into `main`, and a maintainer merges it.

## Most Likely to Go Wrong

Inputs the design does not mention. Each has a test in the part named.

1. **A 10-minute clip on Android** is about 60,000 waveform steps, and Android limits what one call may carry. Its sound takes 100 MB decoded, so it is streamed, not decoded ahead. Past 5,000 steps a waveform plays in a coarser form, because Android drops one that is too large without an error ([decided](https://github.com/basslet/haptics-studio/issues/105#issuecomment-8076802739); a2, and the sound in i2 too).
2. **An edit arrives while its clip plays.** The running play ends as it began; the next press plays the edit, in Loop too (i3, a3).
3. **A call, an alarm or unplugged headphones** interrupt a clip. It stops, and the next press works again; on iOS the haptic engine has to be started anew (i2, a2).
4. **Sound the phone cannot read,** or none. The haptics play, and the app says "no sound" (i2, a2).
5. **Two fingers:** the second never starts a second play or keeps the first one running (i1, a1).

## Decided for This Build

- The build does not wait for #100. What it could change are constants, or `Motor` and `Sound` behind their interface.
- A press answers at once, so the app does not start the sound and wait 170 ms, as the Android sample app did. Sounds are decoded when their clip is opened; a press that comes sooner plays both together once the sound is ready, and in Hold and Loop nothing when the finger lifts before that ([decided](https://github.com/basslet/haptics-studio/issues/106#issuecomment-8086115543)). Sounds over about 5 s are too long for Android's `SoundPool` ([1 MB](https://developer.android.com/reference/android/media/SoundPool)).
- In Loop, the system repeats the clip, not a timer in the app. The exception is a sound over 30 s on Android (`docs/journal/debt.md`). Whether an iPhone starts a clip's curves anew on each repeat was not found in Apple's documentation, so the test round checks it.
- On an iPhone the first connection may need a typed address: finding the desktop needs an entitlement from Apple.
- The iPhone talks to the desktop over HTTP long-polling, because the Socket.IO library's WebSocket drops the connection on a long sound ([decided](https://github.com/basslet/haptics-studio/issues/120#issuecomment-8078404734)).
- The privacy policy has no address yet. Until it has one, Settings leaves the link out, and [#66](https://github.com/basslet/haptics-studio/issues/66) needs it.
- Stronger pairing ([#25](https://github.com/basslet/haptics-studio/issues/25)) and the store releases (#65, #66) are not part of this plan.
