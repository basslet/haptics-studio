| | |
| :--- | :--- |
| **Haptics Studio** | [Overview](../../README.md) · [Design & Integration](../../docs/design-and-integration/README.md) · [Source Code](../../docs/building.md) · [Architecture](../../docs/architecture.md) |
| **Haptics SDK** | [Overview](https://github.com/basslet/haptics-sdk) · [Getting Started](https://github.com/basslet/haptics-sdk/blob/main/docs/getting-started.md) · [Documentation](https://github.com/basslet/haptics-sdk/blob/main/docs/README.md) |
| **Haptics Skills** | [Overview](https://github.com/basslet/haptics-skills) · [Guidelines](https://github.com/basslet/haptics-skills/blob/main/1%20Design%20Guidelines/README.md) · [Examples](https://github.com/basslet/haptics-skills/blob/main/2%20Design%20Examples/README.md) · [Code](https://github.com/basslet/haptics-skills/blob/main/3%20Integration%20%26%20Code%20Snippets/README.md) · [Knowledge](https://github.com/basslet/haptics-skills/blob/main/4%20Knowledge%20Base/README.md) · [Skills](https://github.com/basslet/haptics-skills/blob/main/5%20Skills/README.md) |
| **General** | [Code of Conduct](../../CODE_OF_CONDUCT.md) · [Contributing](../../CONTRIBUTING.md) · [License](../../LICENSE) · [Security](../../SECURITY.md) |

# Haptics Studio Android Companion App

The Android app of Haptics Studio, built as [the design](../../docs/design/mobile-app.md) says. Play
feels clips in four modes, as designed or like a simpler phone: the built-in demos, or the clips of
the project that is open in Haptics Studio on a paired computer. Learn has two lessons that are
played and the way to the desktop app; Settings has This phone (what Android reports about its
haptics, and a test tap), the paired computer, the licences and the version.

On the first start, one screen lets you feel a clip, then offers the computer or the demos. Connect
on Play explains what the phone may ask, looks for computers or takes a typed address, and asks once
for the four digits the computer shows. The computer's name on Play, and Settings, open the
connection: its state, the last change, and Disconnect. A paired phone connects by itself at the next
start, unless you disconnected it.

It is also sample code for a companion app of your own: `desktop/` holds the connection to Haptics
Studio. The app is written in Kotlin with Jetpack Compose.

## Requirements

- Android Studio (Meerkat 2024.3.1 Patch 1 or later), or JDK 17 and the Android SDK command-line tools
  without Android Studio (see [Build from the Command Line](#build-from-the-command-line))
- A physical Android 12+ (API 31) device with a 64-bit ARM processor — vibration/haptic feedback
  does **not** play on emulators
- The Haptics SDK, which renders the clips: `git submodule update --init` in the repository's root
- [Rust](https://rustup.rs) with the target of the phones, `rustup target add aarch64-linux-android`
- The Android NDK 30.0.16248370, from the SDK Manager of Android Studio or
  `sdkmanager "ndk;30.0.16248370"`
- macOS or Linux, because the build runs shell scripts, with libclang: macOS has it with Xcode, Linux in
  a package such as `libclang-dev`

## Getting Started

1. Open the `companion/android` folder in Android Studio and let Gradle sync.
2. Select your Android device as the run target and press **Run**.
3. Press the white button on a demo clip.

## Build from the Command Line

Android Studio is not needed. On a Mac with [Homebrew](https://brew.sh), install the JDK and the
command-line tools once, and accept the Android SDK licenses:

```bash
brew install openjdk@17
brew install --cask android-commandlinetools
export JAVA_HOME="$(brew --prefix openjdk@17)"
export ANDROID_HOME="$(brew --prefix)/share/android-commandlinetools"
yes | sdkmanager --licenses
sdkmanager "platform-tools"   # adb, to install on a phone
sdkmanager "ndk;30.0.16248370"
```

In a new terminal, set `JAVA_HOME` and `ANDROID_HOME` again. The first build downloads the SDK
platform and build tools it needs. Then, in `companion/android`:

```bash
./gradlew assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug      # installs it on a phone connected over USB, with USB debugging on
./gradlew assembleRelease   # app/build/outputs/apk/release/app-release-unsigned.apk
```

The debug APK is signed with the Android SDK's debug key. A release APK built this way is unsigned,
and Android installs only signed APKs, so put the debug APK on a phone. The release workflow signs
its APK with the project's key (see [Signing and Developer Verification](#signing-and-developer-verification)).

## Test

```bash
./gradlew testDebugUnitTest lintDebug          # warnings are errors
./gradlew createDebugUnitTestCoverageReport    # app/build/reports/coverage/test/debug/
python3 coverage.py app/build/reports/coverage/test/debug/report.xml   # 90 % of each pure unit
```

The APK carries the clips of [`companion/shared`](../shared/README.md), the unit tests its expected
results. They render with the real Haptics SDK, which Gradle builds for the computer too.

The tests in `app/src/androidTest` need an emulator or a phone. They play through the real motor and
sound and read the app's vibrations from `dumpsys vibrator_manager`, and they change the media volume
and put it back. The test about unplugged headphones needs root and is skipped where there is none.

```bash
./gradlew connectedDebugAndroidTest
```

The screen tests drive the app through its accessibility tree, as a screen reader does. They set the
emulator's screen to each size the design names and put it back, and `PictureTest` saves a picture of
each state in `/data/local/tmp/pictures`, named after it:

```bash
adb pull /data/local/tmp/pictures <folder>
```

A debug build, and no release build (`app/src/debug`), takes these intent extras, so that a picture of a state is the same every time:
`uiTest` (haptics and volume as on a phone, `noHaptics` and `volumeOff` for the lack of them),
`noFrequency` (a phone that plays no frequency; without it the screens are as designed),
`madeUpPhone` (what This phone says of a phone that reports most values),
`testClips` (clips of 0 ms, 50 ms and 30 s, and one without sound), `clip`, `mode`, `elapsedMs` (the
clock stands still), `halt`, `gripDeg`, `gapMs`, `phone` and `welcomed` (the first start is over).
With `uiTest` no network is touched: a made-up computer answers, and `desktop` says how (`new`,
`nothing`, `refused`, `unreachable`, `paired`, `lost`, `older`, `empty`, `noclips`). It takes the
code 4827.

The tests of the connection against the [test desktop](../../main/README.md#test-desktop) need an
emulator and the desktop's installed checkout. One script starts the test desktop, as it is and as
an older one, runs them and stops it:

```bash
./test_desktop.sh
```

A debug build takes the desktop's port from the intent extra `desktopPort`:
`adb shell am start -n io.github.basslet.hapticsstudio.companion/io.github.basslet.hapticsstudio.MainActivity --ei desktopPort 19130`.

What the motor and the sound of a phone do, and how to measure it, is in [What Phones Do with Fast Haptics and Sound](../../docs/design/phone-haptics-findings.md).

## How It Works

| File | Purpose |
| --- | --- |
| `MainActivity.kt` | App entry point. Shows the first start or the tabs, keeps every phone but an unfolded one upright, and says when the app is left. |
| `ui/*` | The screens. `AppShell` holds the tabs and panels, `PlayScreen` Play. `PlayModel` passes what was touched to `PlayLogic` and `Player` and says who leaves Play; `PlayViewModel` owns it with the motor and sound; `Ring` draws the ring, `Fingers` takes the touches, `SimplerPhones` keeps the settings of the three simpler phones, `TimeWords` words lengths and ages. |
| `ui/Stage.kt` | Which clips the first screen, a lesson step or the test tap play in place of Play's, from the tab and the screens on it. |
| `ui/LearnScreen.kt`, `LessonScreen.kt`, `Lessons.kt` | Learn: its cards, a step, and the lessons' words and clips. |
| `ui/SettingsScreen.kt`, `ThisPhoneScreen.kt`, `PhoneReport.kt`, `SystemReport.kt` | Settings and This phone: `SystemReport` asks the system, `PhoneReport` words the answers. |
| `ui/Licences.kt`, `LicencesScreen.kt` | The licence texts in the APK's assets. A unit test holds them against the libraries the app links. |
| `ui/Pairing.kt`, `ConnectModel.kt`, `Welcome.kt`, `Words.kt` | `Pairing` joins `Desktop` to Play, `ConnectModel` says which screen of the way to a computer shows, `Welcome` whether the first start is over, and `Words` has the words of every state. |
| `ui/theme/*` | The design's colours, and Inter; its licence is in the APK's assets. |
| `playback/Player.kt` | Plays what `PlayLogic` commands, through a `Motor` and a `Sound`. |
| `build_sdk.sh` | Builds the Haptics SDK from `third-party/haptics-sdk`: Gradle runs it for the phones, with the processors in `abis` of `app/build.gradle.kts`, and for the unit tests. The Rust sources' paths are taken out of the library. |
| `playback/SystemMotor.kt`, `Steps.kt` | The `Motor`: has the Haptics SDK render the clip, as an envelope where the phone takes it, else as a waveform; a clip the SDK does not render plays nothing. A waveform is exactly as long as its clip, coarser where one call to the system could not carry it, at media usage; the Haptics SDK writes the motor off in a silence of 80 ms or more; played once it ends with the last step that is felt; on Android 12 a short clip played once ends with silence past 5 s, so that it does not count as touch feedback. |
| `playback/SystemSound.kt`, `SoundVoices.kt`, `Pcm.kt` | The `Sound`: up to 30 s decoded into a static `AudioTrack`, longer ones streamed; audio focus, calls, unplugged headphones and the media volume. |
| `playback/Envelope.kt` | Fits a clip's envelope to the points the phone takes. |
| `playback/ClipLibrary.kt` | The demos and lesson clips in the APK. |
| `desktop/*` | The connection to the desktop: finding the computer, a typed address, the pairing code, reconnecting, the project, and every clip with its sound, ready for `Player`. `DesktopModel` holds the one `Desktop`, whose state is one `ConnectionState`; it remembers the paired computer by its name and address. |
| `model/Models.kt` | Data models for the project, and the SDK's waveform and envelope. |
| `units/*` | Pure units that decide what to draw and when to play, and their constants. [`companion/shared`](../shared/README.md) describes them. |

## Network Permissions

The app requests `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE`, and `VIBRATE`.
The network is touched only after Connect and its explanation, or by a phone that was paired before.
Discovery relies on receiving UDP broadcasts on the local network, which requires holding a
`WifiManager.MulticastLock` while listening.

Because the desktop connection is an unencrypted Socket.IO connection (`ws://<ip>:9999`) on the
local network, the app allows cleartext traffic in
`res/xml/network_security_config.xml`.

## Fast Hits of the Ring

After a waveform that ends by itself the motor stays busy for 80 to 95 ms, and after one that is cut
off for about 65 ms. A waveform sent in that time starts late, at the step that is due by then, and
loses the force of its first steps. So in Scroll a clip that plays as a waveform hits at most every
90 ms: a Pixel 9 needs about 80 ms for each, and at 80 the hits of a long fast turn fall behind their
sound. A hit T ms after the one before it in the same turn, T up to 500, plays only the first
max(30, T − 95) ms of its haptics, unless that would lose half of its strongest step: then nothing is
cut. 500 ms is the slow end of Scroll, and in a slower turn nothing is cut either. The sound is never
cut to the length of the haptics, so after a fast turn the haptics of the last hit end before its
sound; the next hit stops both. The first hit of a turn is not cut, because nobody knows yet how fast
the turn is, so in a turn that starts fast, or that speeds up at once, one hit can be late or weak. A
clip that plays as an envelope keeps the 50 ms of both apps and is never cut. `units/PlayLogic.kt`
decides how much of a hit is left, `playback/Steps.kt` whether it is enough, with the values in
`units/Constants.kt`.

## Rendering

The app renders its clips itself, with the [Haptics SDK](https://github.com/basslet/haptics-sdk):
those it carries and those from the computer, which sends the clip only. The app changes the clip's
points first, the trim and then the simpler phone (`units/Shape.kt`, `Simpler.kt`), writes them back as
a `.haptic` clip and gives it to the SDK. The ring draws the same points.
`companion/shared/expected/Vibration.json` holds the desktop's rendering of every shared clip, so a
difference between the two fails a test.

## Envelopes

On Android 16 (API 36) a phone whose vibrator takes envelope effects
(`Vibrator.areEnvelopeEffectsSupported()`) plays a clip as an envelope: strength and frequency along
straight lines, built with `VibrationEffect.WaveformEnvelopeBuilder` and repeated in Loop with
`VibrationEffect.createRepeatingEffect`. An envelope has no emphasis of its own, so the SDK writes
each emphasis point into it as a short hit.

The amplitude is the clip's. `BasicEnvelopeBuilder` would take it as a felt intensity on a decibel
scale and play middle strengths far weaker. The sharpness, 0 to 1, becomes a frequency in Hz, linear
over the range in which the phone's `VibratorFrequencyProfile` reaches 0.5 g, 96 to 164 Hz on a
Pixel 10. The builder takes the amplitude as a share of what the motor can do at that frequency, so a
wider range makes clips of low sharpness much weaker than their waveform. A phone without such a
profile or range plays waveforms.

`playback/Envelope.kt` fits the control points to the longest duration of a point that the phone
reports in `VibratorEnvelopeEffectInfo`. A Pixel 10 plays shorter ones than it reports, so a point
lasts 1 ms or more. A jump takes 1 ms, which the next points give back, longer points are split, and
the envelope ends at zero at the clip's length. No point is dropped or merged. A strength below 1/255
becomes 0. Played once, the envelope ends where it reaches zero for the last time. A clip plays as its
waveform when it has more points than milliseconds or than one call to the system takes
(`MAX_STEPS`), or when it never reaches 2 % strength. Neither the number of points nor the length the
phone reports limits an envelope: Android's documentation of the envelope builders says "If a pattern
exceeds the maximum number of allowed control points, the framework will automatically break down the
effect to ensure it plays correctly." A step about frequency says so where one of its clips plays
without.

A debug build with `uiTest` shows the screens of a phone with envelopes, and with `noFrequency` those of
one without.

## Signing and Developer Verification

The release workflow signs the APK it attaches to a release with the project's own key. A separate
job reads the key from repository secrets and signs the finished APK; the build never sees the key.
An APK signed with another key cannot install over it.

On certified Android devices, Google is phasing in developer verification: an app installed from
outside an app store needs its package name and signing key registered by a verified developer.
Otherwise the user has to turn on Android's advanced flow, or install with `adb install`,
which verification does not cover. As checked on 2026-11-16, Google enforces it only for installs
from seven app stores in Brazil, Indonesia, Singapore and Thailand, and has announced it for all
apps on certified devices in 2027 ([current status](https://developer.android.com/developer-verification)).
The package name `io.github.basslet.hapticsstudio.companion` and the project's signing key are not
registered yet.

## Protocol

The app talks to the desktop over Socket.IO on `ws://<ip>:9999`, path `/ws`, and connects with
`protocol=2`. [`companion/README.md`](../README.md#communication-protocol) describes every message;
`desktop/Messages.kt` reads those that arrive, `desktop/Fetcher.kt` asks for the clips.
