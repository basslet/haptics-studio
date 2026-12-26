| | |
| :--- | :--- |
| **Haptics Studio** | [Overview](../../README.md) · [Design & Integration](../../docs/design-and-integration/README.md) · [Source Code](../../docs/building.md) · [Architecture](../../docs/architecture.md) |
| **Haptics SDK** | [Overview](https://github.com/basslet/haptics-sdk) · [Getting Started](https://github.com/basslet/haptics-sdk/blob/main/docs/getting-started.md) · [Documentation](https://github.com/basslet/haptics-sdk/blob/main/docs/README.md) |
| **Haptics Studio Examples** | [Overview](https://github.com/basslet/haptics-studio-examples) · [Guidelines](https://github.com/basslet/haptics-studio-examples/blob/main/1%20Design%20Guidelines/README.md) · [Examples](https://github.com/basslet/haptics-studio-examples/blob/main/2%20Design%20Examples/README.md) · [Code](https://github.com/basslet/haptics-studio-examples/blob/main/3%20Integration%20%26%20Code%20Snippets/README.md) · [Knowledge](https://github.com/basslet/haptics-studio-examples/blob/main/4%20Knowledge%20Base/README.md) · [Skills](https://github.com/basslet/haptics-studio-examples/blob/main/5%20Skills/README.md) |
| **General** | [Code of Conduct](../../CODE_OF_CONDUCT.md) · [Contributing](../../CONTRIBUTING.md) · [License](../../LICENSE) · [Security](../../SECURITY.md) |

# Haptics Studio Android Companion App

Sample Android companion app that pairs with the Haptics Studio desktop application. It auditions
haptic clips authored on the desktop on a real Android device.

This project is intended as **sample code** demonstrating how to build a companion app for Haptics
Studio. It is written in native Kotlin with Jetpack Compose.

## Requirements

- Android Studio (Meerkat 2024.3.1 Patch 1 or later), or JDK 17 and the Android SDK command-line tools
  without Android Studio (see [Build from the Command Line](#build-from-the-command-line))
- A physical Android 12+ (API 31) device — vibration/haptic feedback does **not** play on emulators
- The desktop device and the Android device must be on the **same local network**

## Getting Started

1. Open the `companion/android` folder in Android Studio and let Gradle sync.
2. Select your Android device as the run target and press **Run**.
3. Start Haptics Studio on the desktop and open a project that contains clips.
4. The desktop appears in the app's discovery list. Tap it (or enter its IP manually), then type the
   pairing code shown on the desktop to connect.
5. Tap a clip to play its haptic on the device, synced with its audio.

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
results.

The tests in `app/src/androidTest` need an emulator or a phone. They play through the real motor and
sound and read the app's vibrations from `dumpsys vibrator_manager`, and they change the media volume
and put it back. The test about unplugged headphones needs root and is skipped where there is none.

```bash
./gradlew connectedDebugAndroidTest
```

The tests of the connection against the [test desktop](../../main/README.md#test-desktop) need an
emulator and the desktop's installed checkout. One script starts the test desktop, as it is and as
an older one, runs them and stops it:

```bash
./test_desktop.sh
```

A debug build takes the desktop's port from the intent extra `desktopPort`:
`adb shell am start -n io.github.basslet.hapticsstudio.companion/io.github.basslet.hapticsstudio.MainActivity --ei desktopPort 19130`.

## How It Works

| File | Purpose |
| --- | --- |
| `MainActivity.kt` | App entry point. Hosts the Compose `AppNavHost`. |
| `ui/AppNavHost.kt` | Navigation graph: discovery screen → clips screen. |
| `ui/DiscoveryScreen.kt` | Lists discovered desktop hosts and falls back to manual IP entry. |
| `ui/ClipsScreen.kt` | Connecting / pairing-code / clip-list states and playback triggers. |
| `ui/theme/*` | Compose Material 3 dark theme mirroring the desktop palette. |
| `discovery/UdpDiscovery.kt` | Listens for UDP broadcasts (port 9998) to discover desktop hosts on the LAN. |
| `discovery/DiscoveryViewModel.kt` | Owns the discovery lifecycle and exposes discovered hosts. |
| `net/SocketClient.kt` | Thin wrapper over the `io.socket` client (port 9999, path `/ws`). |
| `net/ProjectViewModel.kt` | Handles auth, fetches the current project, prefetches audio, and plays clips. |
| `playback/HapticPlayer.kt` | Plays the waveform with `VibrationEffect.createWaveform` synced to its `.wav` audio. |
| `playback/AudioCache.kt` | Caches clip audio downloaded from the desktop in the app's cache directory. |
| `playback/Player.kt` | Plays what `PlayLogic` commands, through a `Motor` and a `Sound`. No screen uses it yet. |
| `playback/SystemMotor.kt`, `Steps.kt` | The `Motor`: a waveform exactly as long as its clip, coarser where one call to the system could not carry it, at media usage; on Android 12 a short clip played once ends with silence past 5 s, so that it does not count as touch feedback. |
| `playback/SystemSound.kt`, `SoundVoices.kt`, `Pcm.kt` | The `Sound`: up to 30 s decoded into a static `AudioTrack`, longer ones streamed; audio focus, unplugged headphones and the media volume. |
| `playback/ClipLibrary.kt` | The demos and lesson clips in the APK. |
| `desktop/*` | The connection to the desktop, which no screen uses yet: finding the computer, a typed address, the pairing code, reconnecting, the project, and every clip with its sound, ready for `Player`. `DesktopModel` holds the `Desktop`, whose state is one `ConnectionState`. |
| `model/Models.kt` | Data models for the discovery endpoint, project, clips, and waveform. |
| `units/*` | Pure units that decide what to draw and when to play, and their constants. [`companion/shared`](../shared/README.md) describes them. |
| `ui/TimeWords.kt` | The words for a clip's length and the age of a change. |

## Network Permissions

The app requests `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE`, and `VIBRATE`.
Discovery relies on receiving UDP broadcasts on the local network, which requires holding a
`WifiManager.MulticastLock` while listening. If discovery does not find the desktop, use the
**Can't find your device?** option to enter the desktop's IP address directly.

Because the desktop connection is an unencrypted Socket.IO connection (`ws://<ip>:9999`) on the
local network, the sample enables cleartext traffic via
`res/xml/network_security_config.xml`.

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

The companion talks to the desktop over Socket.IO (v3-compatible) on `ws://<ip>:9999`, path `/ws`:

| Event | Direction | Payload |
| --- | --- | --- |
| discovery broadcast | desktop → app (UDP :9998) | `{hostname, port}` |
| connect query | app → desktop | `deviceId, name, model, version` |
| `auth_required` | desktop → app | (none) → show code entry |
| `auth_request` | app → desktop | `{authCode}` |
| `auth_request` | desktop → app | `{status: "ok" \| "error"}` |
| `auth_granted` | desktop → app | (none) |
| `current_project` | app → desktop | (none) |
| `current_project` | desktop → app | `Project` JSON |
| `get_audio` | app → desktop | `{clipId, binary: true}` |
| `get_audio_binary` | desktop → app | `{clipId, audio: byte[]}` |
| `get_android` | app → desktop | `{clipId}` |
| `get_android` | desktop → app | `{clipId, data: {amplitudes:int[], timings:int[]}}` |
