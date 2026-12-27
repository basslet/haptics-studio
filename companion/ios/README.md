| | |
| :--- | :--- |
| **Haptics Studio** | [Overview](../../README.md) · [Design & Integration](../../docs/design-and-integration/README.md) · [Source Code](../../docs/building.md) · [Architecture](../../docs/architecture.md) |
| **Haptics SDK** | [Overview](https://github.com/basslet/haptics-sdk) · [Getting Started](https://github.com/basslet/haptics-sdk/blob/main/docs/getting-started.md) · [Documentation](https://github.com/basslet/haptics-sdk/blob/main/docs/README.md) |
| **Haptics Studio Examples** | [Overview](https://github.com/basslet/haptics-studio-examples) · [Guidelines](https://github.com/basslet/haptics-studio-examples/blob/main/1%20Design%20Guidelines/README.md) · [Examples](https://github.com/basslet/haptics-studio-examples/blob/main/2%20Design%20Examples/README.md) · [Code](https://github.com/basslet/haptics-studio-examples/blob/main/3%20Integration%20%26%20Code%20Snippets/README.md) · [Knowledge](https://github.com/basslet/haptics-studio-examples/blob/main/4%20Knowledge%20Base/README.md) · [Skills](https://github.com/basslet/haptics-studio-examples/blob/main/5%20Skills/README.md) |
| **General** | [Code of Conduct](../../CODE_OF_CONDUCT.md) · [Contributing](../../CONTRIBUTING.md) · [License](../../LICENSE) · [Security](../../SECURITY.md) |

# Haptics Studio iOS Companion App

The iOS app of Haptics Studio, built as [the design](../../docs/design/mobile-app.md) says. Play feels clips in four modes, as designed or like a simpler phone: the built-in demos, or the clips of the project that is open in Haptics Studio on a paired computer. Learn has two lessons whose steps are played, and says where to get the desktop app. Settings holds This phone, which shows what the system reports about the haptics and has a test tap, the paired computer, the first screen again, the licences and the version. All of it works with no network.

On the first start, one screen lets you feel a clip, then offers the computer or the demos. Connect on Play explains what the phone is about to ask, looks for computers or takes a typed address (the computer is then called by its name, if the desktop says it, else by the address), and asks once for the four digits the computer shows. The computer's name on Play, and Settings, open the connection: its state, the last change, and Disconnect. A paired phone connects by itself at the next start, unless you disconnected it. A paired computer that does not answer is tried again.

It is also sample code for a companion app of your own: `Desktop/` holds the connection to Haptics Studio.

## Requirements

- Xcode 27.2, the version CI builds with
- iOS 17 or later, iPhone only
- A physical iOS device — haptic feedback does not play in the Simulator

## Getting Started

1. Open `HapticsStudio.xcodeproj` in Xcode.
2. Update the **Signing & Capabilities** section with your own development team and a unique bundle identifier.
3. Select your iOS device as the run destination and press ⌘R.

## Test

```bash
xcodebuild test -project HapticsStudio.xcodeproj -scheme HapticsStudio \
  -destination 'platform=iOS Simulator,name=iPhone 17'
swift format lint --strict --recursive HapticsStudio HapticsStudioTests HapticsStudioUITests
```

The build treats warnings as errors. The app carries the clips of [`companion/shared`](../shared/README.md), the tests its expected results.

The connection is also tested against the desktop's [test desktop](../../main/README.md#test-desktop) in a simulator, which needs an installed checkout of the whole repository:

```bash
./test_desktop.sh "iPhone 17"
```

CI does not run these tests. It also does not run the UI tests, which walk the screens and check, for every state of Play, Learn and Settings, who stops the clip and where things are, and save a picture of each state under the name of its [mockup](../../docs/design/mobile-mockups). `SHOTS_DIR` names a folder for the pictures; the unit tests of the unfolded layout write there too:

```bash
mkdir -p /tmp/shots
TEST_RUNNER_SHOTS_DIR=/tmp/shots xcodebuild test -project HapticsStudio.xcodeproj -scheme HapticsStudioUI \
  -destination 'platform=iOS Simulator,name=iPhone 17e'
```

A debug build takes these launch arguments, so that a picture of a state is the same every time: `-uiTest YES` (haptics and volume as on a phone, `-noHaptics YES` and `-volumeOff YES` for the lack of them), `-testClips YES` (clips of 0 ms, 50 ms and 30 s), `-clip <id>`, `-mode <mode>`, `-elapsedMs <n>` (the clock stands still), `-halt YES`, `-gripDeg <n>`, `-gapMs <n>`, `-simplerPhone <mid-range|budget|old|off>`, `-welcomed YES` (the first start is over) and `-reset YES` (nothing is kept from before). With `-uiTest YES` no network is touched: a made-up computer answers, and `-desktop <new|nothing|refused|paired|lost|older|empty|noclips>` says how. It takes the code 4827.

A debug build takes the desktop's port as the launch argument `-desktopPort <n>`.

With the launch argument `-hapticTest YES`, a debug build shows one screen in place of the app, for finding out on a phone why something is not felt: 20 hits of a clip, 200 to 50 ms apart by a timer, either as a turn of the ring plays them, with sound, or on the motor alone, with or without the stop before each start and on one to three players in turn; and 20 hits far enough apart for a recording. It writes every start, the audio session's `outputLatency` and its `ioBufferDuration` to the log. On a phone that is paired with the Mac, also over Wi-Fi:

```bash
xcrun devicectl device process launch --console --terminate-existing --device '<name>' \
  --environment-variables '{"OS_ACTIVITY_DT_MODE": "enable"}' \
  io.github.basslet.hapticsstudio.companion -- -hapticTest YES
```

A library added to the project needs its licence text as `HapticsStudio/Licences/<package identity>.txt` and a row in `Screens/Licences.swift`; a test compares them with the resolved packages.

CI also fails when a file in `HapticsStudio/Units` has less than 90 % of its lines covered. To check that, add `-resultBundlePath build/test.xcresult` to the test command, then run `./check_coverage.py build/test.xcresult`.

## How It Works

| File | Purpose |
| --- | --- |
| `HapticsStudioApp.swift` | App entry point. Makes the one `PlayModel` with the demos and the one `Desktop`, and keeps every phone but an unfolded one upright. |
| `Screens/` | `AppShell` holds the tabs, `PlayScreen` Play, `LearnScreen` Learn and `SettingsScreen` Settings. `Lessons` has the words and clips of the lessons; `PlayModel+Stage` hands a lesson's or the test tap's clip to the player in place of Play's. `Pairing` joins `Desktop` to Play, `ConnectModel` says which screen of the way to a computer shows, `Welcome` whether the first start is over, and `Words` has the words of every state. `PlayModel` passes what was touched to `PlayLogic` and `Player` and says who leaves Play; `RingView` draws the ring, `PressSurface` takes the fingers, `SimplerPhones` keeps the settings of the three simpler phones. |
| `Units/` | What decides when and what to play or draw: `Shape`, `Ring`, `Dial`, `PlayLogic`, `Simpler`. Pure Swift, described in [`companion/shared`](../shared/README.md). |
| `Playback/` | `Player` carries out the commands of `PlayLogic` with a `Motor` (`HapticMotor`, Core Haptics) and a `Sound` (`EngineSound`, `AVAudioEngine`). `ClipLibrary` reads the demos and lesson clips from the app bundle. |
| `Licences/` | The licence texts of the linked libraries, as their packages have them. |
| `Desktop/` | `Desktop` holds the connection to the desktop app as one state, its project, and every clip with its sound, which it hands to `Player`. It remembers the paired computer by its name and address. |
| `Core/` | The constants and colours of the design, and lengths and ages in words. |
| `Localizable.xcstrings` | The String Catalog. |
| `Fonts/` | Inter, and its licence. |

## Network Permissions

Finding and reaching the desktop app needs **local network** access (`NSLocalNetworkUsageDescription`), which the system asks for after Connect and its explanation. It tells an app nothing certain about a refusal ([TN3179](https://developer.apple.com/documentation/technotes/tn3179-understanding-local-network-privacy)): the app takes one to have happened when a connection fails and a second TCP connection to the same computer waits with the reason "local network denied". Receiving the desktop's broadcast on an iPhone also needs an entitlement that Apple grants on request, which the project does not have.

The desktop speaks plain HTTP. `Info.plist` allows that for local connections only (`NSAllowsLocalNetworking`): a name without dots, a `.local` name or an IP address.
