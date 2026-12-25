| | |
| :--- | :--- |
| **Haptics Studio** | [Overview](../../README.md) · [Design & Integration](../../docs/design-and-integration/README.md) · [Source Code](../../docs/building.md) · [Architecture](../../docs/architecture.md) |
| **Haptics SDK** | [Overview](https://github.com/basslet/haptics-sdk) · [Getting Started](https://github.com/basslet/haptics-sdk/blob/main/docs/getting-started.md) · [Documentation](https://github.com/basslet/haptics-sdk/blob/main/docs/README.md) |
| **Haptics Studio Examples** | [Overview](https://github.com/basslet/haptics-studio-examples) · [Guidelines](https://github.com/basslet/haptics-studio-examples/blob/main/1%20Design%20Guidelines/README.md) · [Examples](https://github.com/basslet/haptics-studio-examples/blob/main/2%20Design%20Examples/README.md) · [Code](https://github.com/basslet/haptics-studio-examples/blob/main/3%20Integration%20%26%20Code%20Snippets/README.md) · [Knowledge](https://github.com/basslet/haptics-studio-examples/blob/main/4%20Knowledge%20Base/README.md) · [Skills](https://github.com/basslet/haptics-studio-examples/blob/main/5%20Skills/README.md) |
| **General** | [Code of Conduct](../../CODE_OF_CONDUCT.md) · [Contributing](../../CONTRIBUTING.md) · [License](../../LICENSE) · [Security](../../SECURITY.md) |

# Haptics Studio iOS Companion App

Sample iOS companion app that pairs with the Haptics Studio desktop application. It auditions haptic clips authored on the desktop on a real iOS device.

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
swift format lint --strict --recursive HapticsStudio HapticsStudioTests
```

The build treats warnings as errors. The app carries the clips of [`companion/shared`](../shared/README.md), the tests its expected results.

The connection is also tested against the desktop's [test desktop](../../main/README.md#test-desktop) in a simulator, which needs an installed checkout of the whole repository:

```bash
./test_desktop.sh "iPhone 17"
```

CI does not run these tests. A debug build takes the desktop's port as the launch argument `-desktopPort <n>`.

CI also fails when a file in `HapticsStudio/Units` has less than 90 % of its lines covered. To check that, add `-resultBundlePath build/test.xcresult` to the test command, then run `./check_coverage.py build/test.xcresult`.

## How It Works

| File | Purpose |
| --- | --- |
| `HapticsStudioApp.swift` | App entry point. Hosts the `DiscoveryView` and starts the UDP listener on port 9998. |
| `UDPListener.swift` | Listens for UDP broadcasts from the desktop app to discover available hosts on the local network. |
| `ProjectViewModel.swift` | Connects to the desktop app over Socket.IO (port 9999, path `/ws`), handles authentication, fetches the current project, and plays clips on demand. |
| `ClipPlayer.swift` | Wraps `CHHapticEngine` and `AVAudioPlayer` to play `.ahap` patterns alongside their `.wav` audio. |
| `CacheHelper.swift` | Caches clip audio downloaded from the desktop app in the app's Caches directory. |
| `Units/` | What decides when and what to play or draw: `Shape`, `Ring`, `Dial`, `PlayLogic`, `Simpler`. Pure Swift, described in [`companion/shared`](../shared/README.md). |
| `Playback/` | `Player` carries out the commands of `PlayLogic` with a `Motor` (`HapticMotor`, Core Haptics) and a `Sound` (`EngineSound`, `AVAudioEngine`). `ClipLibrary` reads the demos and lesson clips from the app bundle. |
| `Desktop/` | `Desktop` holds the connection to the desktop app as one state, its project, and every clip with its sound, which it hands to `Player`. No screen uses it yet: the sample screens above have their own network code. |
| `Core/` | The constants and colours of the design, and lengths and ages in words. |
| `Localizable.xcstrings` | The String Catalog. |
| `Views/DiscoveryView.swift` | Root navigation. Lists discovered desktop hosts and falls back to manual IP entry. |
| `Views/ClipsView.swift` | Displays the project clips received from the desktop and triggers playback. |

## Network Permissions

The first launch will prompt for **local network** access (`NSLocalNetworkUsageDescription`). This is required to discover the desktop app on the LAN. Receiving the desktop's broadcast on an iPhone also needs an entitlement that Apple grants on request, which the project does not have.

The desktop speaks plain HTTP. `Info.plist` allows that for local connections only (`NSAllowsLocalNetworking`): a name without dots, a `.local` name or an IP address.
