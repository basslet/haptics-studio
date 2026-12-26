| | |
| :--- | :--- |
| **Haptics Studio** | [Overview](../../README.md) · [Design & Integration](../../docs/design-and-integration/README.md) · [Source Code](../../docs/building.md) · [Architecture](../../docs/architecture.md) |
| **Haptics SDK** | [Overview](https://github.com/basslet/haptics-sdk) · [Getting Started](https://github.com/basslet/haptics-sdk/blob/main/docs/getting-started.md) · [Documentation](https://github.com/basslet/haptics-sdk/blob/main/docs/README.md) |
| **Haptics Studio Examples** | [Overview](https://github.com/basslet/haptics-studio-examples) · [Guidelines](https://github.com/basslet/haptics-studio-examples/blob/main/1%20Design%20Guidelines/README.md) · [Examples](https://github.com/basslet/haptics-studio-examples/blob/main/2%20Design%20Examples/README.md) · [Code](https://github.com/basslet/haptics-studio-examples/blob/main/3%20Integration%20%26%20Code%20Snippets/README.md) · [Knowledge](https://github.com/basslet/haptics-studio-examples/blob/main/4%20Knowledge%20Base/README.md) · [Skills](https://github.com/basslet/haptics-studio-examples/blob/main/5%20Skills/README.md) |
| **General** | [Code of Conduct](../../CODE_OF_CONDUCT.md) · [Contributing](../../CONTRIBUTING.md) · [License](../../LICENSE) · [Security](../../SECURITY.md) |

# Haptics Studio iOS Companion App

The iOS app of Haptics Studio, built as [the design](../../docs/design/mobile-app.md) says. Play feels the demo clips in four modes, as designed or like a simpler phone; the screens that connect it to the desktop, and Learn and Settings, are not built yet.

This project is intended as **sample code** demonstrating how to build a companion app for Haptics Studio.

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

CI does not run these tests. It also does not run the UI tests, which check every state of Play for who stops the clip and for where things are, and save a picture of each state under the name of its [mockup](../../docs/design/mobile-mockups). `SHOTS_DIR` names a folder for the pictures; the unit tests of the unfolded layout write there too:

```bash
mkdir -p /tmp/shots
TEST_RUNNER_SHOTS_DIR=/tmp/shots xcodebuild test -project HapticsStudio.xcodeproj -scheme HapticsStudioUI \
  -destination 'platform=iOS Simulator,name=iPhone 17e'
```

A debug build takes these launch arguments, so that a picture of a state is the same every time: `-uiTest YES` (haptics and volume as on a phone, `-noHaptics YES` and `-volumeOff YES` for the lack of them), `-testClips YES` (clips of 0 ms, 50 ms and 30 s), `-clip <id>`, `-mode <mode>`, `-elapsedMs <n>` (the clock stands still), `-halt YES`, `-gripDeg <n>`, `-gapMs <n>`, `-simplerPhone <mid-range|budget|old|off>`.

A debug build takes the desktop's port as the launch argument `-desktopPort <n>`.

CI also fails when a file in `HapticsStudio/Units` has less than 90 % of its lines covered. To check that, add `-resultBundlePath build/test.xcresult` to the test command, then run `./check_coverage.py build/test.xcresult`.

## How It Works

| File | Purpose |
| --- | --- |
| `HapticsStudioApp.swift` | App entry point. Makes the one `PlayModel` with the demos, and keeps every phone but an unfolded one upright. |
| `Screens/` | `AppShell` holds the tabs, `PlayScreen` Play. `PlayModel` passes what was touched to `PlayLogic` and `Player` and says who leaves Play; `RingView` draws the ring, `PressSurface` takes the fingers, `SimplerPhones` keeps the settings of the three simpler phones. |
| `Units/` | What decides when and what to play or draw: `Shape`, `Ring`, `Dial`, `PlayLogic`, `Simpler`. Pure Swift, described in [`companion/shared`](../shared/README.md). |
| `Playback/` | `Player` carries out the commands of `PlayLogic` with a `Motor` (`HapticMotor`, Core Haptics) and a `Sound` (`EngineSound`, `AVAudioEngine`). `ClipLibrary` reads the demos and lesson clips from the app bundle. |
| `Desktop/` | `Desktop` holds the connection to the desktop app as one state, its project, and every clip with its sound, which it hands to `Player`. No screen uses it yet. |
| `Core/` | The constants and colours of the design, and lengths and ages in words. |
| `Localizable.xcstrings` | The String Catalog. |
| `Fonts/` | Inter, and its licence. |

## Network Permissions

Finding and reaching the desktop app needs **local network** access (`NSLocalNetworkUsageDescription`), which no screen asks for yet. Receiving the desktop's broadcast on an iPhone also needs an entitlement that Apple grants on request, which the project does not have.

The desktop speaks plain HTTP. `Info.plist` allows that for local connections only (`NSAllowsLocalNetworking`): a name without dots, a `.local` name or an IP address.
