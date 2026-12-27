| | |
| :--- | :--- |
| **Haptics Studio** | [Overview](../README.md) · [Design & Integration](../docs/design-and-integration/README.md) · [Source Code](../docs/building.md) · [Architecture](../docs/architecture.md) |
| **Haptics SDK** | [Overview](https://github.com/basslet/haptics-sdk) · [Getting Started](https://github.com/basslet/haptics-sdk/blob/main/docs/getting-started.md) · [Documentation](https://github.com/basslet/haptics-sdk/blob/main/docs/README.md) |
| **Haptics Studio Examples** | [Overview](https://github.com/basslet/haptics-studio-examples) · [Guidelines](https://github.com/basslet/haptics-studio-examples/blob/main/1%20Design%20Guidelines/README.md) · [Examples](https://github.com/basslet/haptics-studio-examples/blob/main/2%20Design%20Examples/README.md) · [Code](https://github.com/basslet/haptics-studio-examples/blob/main/3%20Integration%20%26%20Code%20Snippets/README.md) · [Knowledge](https://github.com/basslet/haptics-studio-examples/blob/main/4%20Knowledge%20Base/README.md) · [Skills](https://github.com/basslet/haptics-studio-examples/blob/main/5%20Skills/README.md) |
| **General** | [Code of Conduct](../CODE_OF_CONDUCT.md) · [Contributing](../CONTRIBUTING.md) · [License](../LICENSE) · [Security](../SECURITY.md) |

# Companion Apps

## Project Structure

```
├── companion/               # Companion apps for device auditioning
│   ├── quest/               # Unity VR companion (Meta Quest)
│   ├── ios/                 # iPhone app
│   ├── android/             # Android app
│   └── shared/              # Clips and expected results of both mobile apps

```

## Companion Apps (Auditioning)

Haptics Studio includes companion apps that let you preview ("audition") haptic clips on real hardware in real time. The desktop app acts as a server; companion apps on VR headsets or phones connect as clients, receive haptic data, and play it on the device's native haptic engine. The two mobile apps also work without the desktop: they carry demo clips and lessons, and show what the phone's haptics can do.

This repository ships three companion apps:

| App                      | Platform   | Technology               | Purpose                                                  |
| :----------------------: | :--------: | :----------------------: | :------------------------------------------------------: |
| VR Companion App         | Meta Quest | Unity (C\#)              | Full-featured auditioning on Quest controllers           |
| [iPhone app](ios)        | iOS        | Swift, SwiftUI           | Auditioning on a phone; demos and lessons without a desktop |
| [Android app](android)   | Android    | Kotlin, Jetpack Compose  | Auditioning on a phone; demos and lessons without a desktop |

### How Desktop and Companion Apps Relate

```
┌──────────────────────┐           ┌──────────────────────┐
│   Haptics Studio     │           │   Companion App      │
│   (Desktop)          │           │   (Quest / Mobile)   │
│                      │           │                      │
│  ┌────────────────┐  │  Socket   │  ┌────────────────┐  │
│  │  WSServer      │◄═╪═══════════╪═►│  SocketClient  │  │
│  │  (Socket.IO)   │  │   .IO     │  │  (connects)    │  │
│  └───────┬────────┘  │           │  └───────┬────────┘  │
│          │           │           │          │           │
│  ┌───────┴────────┐  │           │  ┌───────┴────────┐  │
│  │  Project Model │  │           │  │  Haptics SDK   │  │
│  │  (clips, audio)│  │           │  │  (playback)    │  │
│  └────────────────┘  │           │  └────────────────┘  │
│                      │           │                      │
│  ┌────────────────┐  │           │  ┌────────────────┐  │
│  │ HapticsSdkNapi │  │           │  │ Native Haptic  │  │
│  │ (DSP, render)  │  │           │  │ Engine         │  │
│  └────────────────┘  │           │  └────────────────┘  │
└──────────────────────┘           └──────────────────────┘

```

The desktop app is the source of truth for a project — it holds the clips, runs audio analysis, and generates all haptic formats. A connected companion app requests data, receives it over the wire, and plays it using the platform's native haptic APIs.

### Communication Protocol

The desktop and companion apps communicate over a three-layer protocol:

#### 1\. Discovery (UDP Broadcast)

The desktop app broadcasts its presence on the local network every second while it runs, also while devices are connected:

```
Desktop ──── UDP broadcast ────► port 9998
             {"hostname": "MyMac.local", "port": 9999}

```

Companion apps listen on port 9998, parse the broadcast to learn the desktop's IP address and WebSocket port, and present it in a connection list. An iPhone receives broadcasts only with an entitlement from Apple, which the project does not have, so there the address is typed. The desktop's Devices panel shows it.

#### 2\. Connection (Socket.IO)

Once a host is selected, the companion app opens a Socket.IO connection:

```
Companion ──── Socket.IO connect ────► desktop:9999
               query: { deviceId, name, model, version, protocol }

```

The connection uses Socket.IO (Engine.IO v4) over HTTP, at the path `/ws`, with a 5-second ping interval.

USB alternative: For Android devices (e.g. Meta Quest) connected via USB, the ADB Device Manager on the desktop sets up port forwarding (`adb reverse`), allowing the companion app to connect to `localhost:9999` without network discovery.

#### 3\. Authentication (Pairing Code)

New devices must pair using a numeric code:

```
Desktop                              Companion
   │                                    │
   │──── "auth_required" ──────────────►│
   │     (display pairing code in UI)   │  User enters code
   │                                    │  shown on desktop
   │◄─── "auth_request" ────────────────│
   │     { authCode: "1234" }           │
   │                                    │
   │  [validate code]                   │
   │                                    │
   │──── "auth_request" ───────────────►│
   │     { status: "ok" }               │
   │                                    │
   │  Device saved to known list        │
   │  (auto-connects next time)         │

```

A code pairs one device. If another one is waiting, the desktop shows a new code at once.

A wrong code is answered with `{ status: "error" }`, and the device can try again.

Previously paired devices skip this step and receive an `"auth_granted"` event immediately on connection.

### Data Over the Wire

Once paired, a companion app asks for what it needs, the project first. From then on the desktop also sends changes by itself. All data is transmitted as JSON over Socket.IO events. A reply is an event with the name of the request, unless the table says otherwise:

| Event               | Direction        | Payload                                                                              | Purpose                           |
| :-----------------: | :--------------: | :----------------------------------------------------------------------------------: | :-------------------------------: |
| `current_project`   | device ↔ desktop | Request without a payload → `{ id, name, clips, groups, currentClipId, lastUpdate, protocol, hostname }`; each clip has its `clipId`, `name`, `lastUpdate` and the `mime` type of its sound. Also sent when the project changes | Sync project state                |
| `get_clip`          | device ↔ desktop | `{ clipId }` → `{ clipId, name, haptic, audio, settings, svg, markers, playhead, lastUpdate }`; `haptic` is HapticData as text, `audio.exists` says whether there is a sound | On-demand clip fetch              |
| `get_current_clip`  | device ↔ desktop | Request without a payload → the same for the clip that is open on the desktop        | Fetch the open clip               |
| `clip_update`       | desktop → device | The same for a clip that was edited                                                  | Push edits in real time           |
| `get_audio`         | device ↔ desktop | `{ clipId, binary? }` → `{ clipId, audio }`, a base64 data URI. With `binary: true` the reply is the event `get_audio_binary`, and `audio` holds the bytes of the file. `null` without a sound | Audio for synchronized playback   |
| `get_ahap`          | device ↔ desktop | `{ clipId, emphasis? }` → `{ clipId, ahap }`                                         | iOS haptic playback               |
| `get_android`       | device ↔ desktop | `{ clipId, gain?, sampleRate?, emphasis? }` → `{ clipId, data: { amplitudes, timings } }` | Android haptic playback           |
| `get_android_pwle`  | device ↔ desktop | `{ clipId, gain?, emphasis? }` → `{ clipId, data: { control_points, transients } }`  | Android envelope playback         |
| `current_clip`      | desktop → device | `{ currentClipId }`                                                                  | Notify clip selection change      |
| `set_current_clip`  | device → desktop | `{ clipId }`                                                                         | Change selection from device      |
| `project_close`     | desktop → device | (empty)                                                                              | Notify project was closed         |
| `metadata`          | device ↔ desktop | Request without a payload → `{ version }` of the desktop app                         | Tell versions apart               |
| `play_test_pattern` | desktop → device | (empty)                                                                              | Trigger a test buzz on the device; the apps know it, but the desktop does not send it |

A reply goes to the device that asked. A device that connects with `protocol=2` in its query gets what the older apps do not know:

  * For a clip without haptics, or an ID the project does not have: the clip's ID and `null`, on `get_clip`, `get_current_clip`, `clip_update`, `get_ahap`, `get_android` and `get_android_pwle`.
  * For a trimmed clip: its haptics up to the trim, and `trimAt` in seconds, so that the device can cut the sound. A trim is sent as a `clip_update`.
  * With a clip that has a sound: `audio.version`, a text made of the file's size and time. The device asks for the sound again only when it differs, so an edit of the haptics does not send the sound again.
  * For `get_ahap`, `get_android` and `get_android_pwle` with `emphasis: false`: a rendering without emphasis, so `transients` is empty; the reply repeats the flag.

`current_project` carries `protocol: 2`, so an app can tell an older desktop.

Key data formats on the wire:

  * HapticData — The canonical haptic format: JSON with amplitude and frequency envelope arrays (`{time, amplitude, emphasis?}` and `{time, frequency}` breakpoints). Passed through `sanitizedEnvelopes()` before transmission.
  * AHAP — Two patterns in Apple's Haptic and Audio Pattern format, `continuous` and `transients`, each as JSON text; without emphasis there is no `transients`. Generated server-side by `hapticDataToSplitAhap()`.
  * Android arrays — Parallel `amplitudes[]` (0-255) and `timings[]` (ms) arrays, generated by `getAmplitudeAndTimingArrays()`.
  * Android envelope — `control_points`, each with `amplitude` and `frequency` from 0 to 1 and `duration_ms` from the point before, generated by `getPwleControlPoints()`. An envelope has no emphasis; the emphasis points come beside it as `transients`, each with `amplitude` and `time_ms`.
  * Audio — Complete audio file as a base64 data URI (`data:mime;base64,...`) or raw binary buffer. Not streamed — transferred as a whole file on demand.

### VR Companion App (Unity)

The VR companion app is a Unity project:

```
companion/quest/
└── Assets/Scripts/
    ├── NetworkHandler.cs    # UDP discovery + Socket.IO connection management
    ├── SocketClient.cs      # Socket.IO client wrapper (SocketIOUnity library)
    ├── Connection.cs        # Connection UI (host list, manual IP, pairing code entry)
    ├── HapticStudio.cs      # Data models (Clip, AudioData, ClipGroup, Project)
    ├── ClipPlayer.cs        # Haptic playback via Haptics SDK
    └── ...

```

| Module           | Responsibility                                                                                                        |
| :--------------: | :-------------------------------------------------------------------------------------------------------------------: |
| `NetworkHandler` | Listens for UDP broadcasts on port 9998, manages Socket.IO connections, handles auth flow, dispatches incoming events |
| `SocketClient`   | Wraps the SocketIOUnity library with typed event handling and automatic reconnection                                  |
| `Connection`     | UI panel for selecting discovered hosts, entering manual IP/port, and submitting pairing codes                        |
| `HapticStudio`   | C\# data model classes that mirror the desktop's TypeScript models: Clip, AudioData, ClipGroup, Project               |
| `ClipPlayer`     | Receives clip data from NetworkHandler, passes it to the Haptics SDK for playback on Quest controllers                |

### Mobile Apps

The iPhone app (`companion/ios/`) and the Android app (`companion/android/`) follow one [design](../docs/design/mobile-app.md): the clip is drawn as a ring around the play button.

| Tab | What it does |
| :-: | :----------: |
| Play | Plays the demos, or the clips of the project that is open on the paired computer, in four modes: One-shot, Hold, Loop and Scroll. A clip can also be played as a simpler phone would play it. |
| Learn | Two lessons whose steps are played, and where to get the desktop app. |
| Settings | What the phone reports about its haptics, the paired computer, the licences and the version. |

They share no code. What both have to do alike, such as the ring, the play modes and the simpler phones, is written down as clips and expected results in [`companion/shared/`](shared/README.md), which the tests of both apps read.

Both are also sample code for your own auditioning tool. The connection to Haptics Studio is in a folder of its own, `Desktop/` in the iPhone app and `desktop/` in the Android app. The [test desktop](../main/README.md#test-desktop) plays the desktop's side without its window.
