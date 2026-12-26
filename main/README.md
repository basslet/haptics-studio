| | |
| :--- | :--- |
| **Haptics Studio** | [Overview](../README.md) · [Design & Integration](../docs/design-and-integration/README.md) · [Source Code](../docs/building.md) · [Architecture](../docs/architecture.md) |
| **Haptics SDK** | [Overview](https://github.com/basslet/haptics-sdk) · [Getting Started](https://github.com/basslet/haptics-sdk/blob/main/docs/getting-started.md) · [Documentation](https://github.com/basslet/haptics-sdk/blob/main/docs/README.md) |
| **Haptics Studio Examples** | [Overview](https://github.com/basslet/haptics-studio-examples) · [Guidelines](https://github.com/basslet/haptics-studio-examples/blob/main/1%20Design%20Guidelines/README.md) · [Examples](https://github.com/basslet/haptics-studio-examples/blob/main/2%20Design%20Examples/README.md) · [Code](https://github.com/basslet/haptics-studio-examples/blob/main/3%20Integration%20%26%20Code%20Snippets/README.md) · [Knowledge](https://github.com/basslet/haptics-studio-examples/blob/main/4%20Knowledge%20Base/README.md) · [Skills](https://github.com/basslet/haptics-studio-examples/blob/main/5%20Skills/README.md) |
| **General** | [Code of Conduct](../CODE_OF_CONDUCT.md) · [Contributing](../CONTRIBUTING.md) · [License](../LICENSE) · [Security](../SECURITY.md) |

# Main Process

## Project Structure

```
├── main/                    # Electron main process (backend)
│   ├── src/
│   │   ├── main.ts          # ← Entry point
│   │   ├── application.ts   # App lifecycle, window, menu, ADB polling
│   │   ├── hapticsSdk.ts    # Rust NAPI bridge — DSP, rendering, validation
│   │   ├── wsServer.ts      # Socket.IO server for device preview
│   │   ├── wsClipPayload.ts # What phones are sent, and what is read from them
│   │   ├── device.ts        # ADB device discovery & USB forwarding
│   │   ├── updater.ts       # Auto-updater (electron-updater)
│   │   ├── ffmpeg.ts        # Audio conversion (FFmpeg WASM)
│   │   ├── listeners/       # IPC handlers (clips, project, files, device…)
│   │   ├── actions/         # Business logic (analysis, files, project)
│   │   ├── common/          # Shared utils, project model, configs, logger
│   │   └── menu/            # Native application menu
│   ├── actuators/           # Actuator profiles (.acf) for rendering
│   ├── renderers/           # Render settings per device/format
│   ├── samples/             # Built-in haptic sample packs & tutorials
│   ├── configs/             # Environment configs (dev, prod, test)
│   └── test/                # Backend unit tests

```

## Test Desktop

[`scripts/test_desktop.js`](../scripts/test_desktop.js) runs the desktop's server and project code on a sample project, without a window. The phone apps are tested against it from a simulator or an emulator. It needs the Node version of `package.json` and an installed checkout, listens on this computer only (an Android emulator reaches it as `10.0.2.2`), announces nothing on the network, and keeps what it writes in a temporary folder that it removes when it stops.

```sh
node scripts/test_desktop.js --port 19110 --code 1234
```

| Argument | Meaning |
| :--- | :--- |
| `--port` | Where phones connect |
| `--code` | The pairing code, four digits |
| `--control-port` | Where commands go; without it, the port after `--port` |
| `--older` | Answer like a desktop without `protocol=2`: no `protocol` and no `hostname`, and replies to all paired devices (`clip_update` once to each) |

It prints a line starting with `ready:` once both ports listen. Commands are plain HTTP with a JSON body, for example `curl -d '{"trimAt":0.5}' http://127.0.0.1:19111/trim`. Without `clipId`, a command applies to the current clip.

| Command | Does |
| :--- | :--- |
| `POST /select {clipId}` | Picks a clip, as a click on the desktop does |
| `POST /edit {clipId, amplitude}` | Sets the amplitude of every point of the clip. Phones are told about the current clip only, as the editor edits no other: `/select` it first |
| `POST /trim {clipId, trimAt}` | Trims at `trimAt` seconds; `null` removes the trim |
| `POST /stop`, `POST /start` | Stops and starts the server; paired devices stay known |
| `GET /state` | Connected devices and the current clip |

## Application Data

The app stores configuration and logs in the following locations:

| Platform    | Path                                            |
| :---------: | :---------------------------------------------: |
| macOS       | `~/Library/Application Support/Haptics Studio/` |
| Windows     | `%APPDATA%/Haptics Studio/`                     |
| Development | The `logs` and `configs` folders inside `main/`, in the working directory; crash dumps and Electron's own data go to the path above with a `-development` suffix |

## Experimental Features

Experimental features are hidden by default. To enable them, place a `flags.json` file in the application data folder (see above) with the following format:

```json
{
  "featureName": true
}
```

The file is parsed at application launch only. When testing in development, put the file in `main/`.

| Key    | Description                             |
| :----: | :-------------------------------------: |
| `pwle` | Enable the "Android PWLE" export format |
