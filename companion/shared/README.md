| | |
| :--- | :--- |
| **Haptics Studio** | [Overview](../../README.md) · [Design & Integration](../../docs/design-and-integration/README.md) · [Source Code](../../docs/building.md) · [Architecture](../../docs/architecture.md) |
| **Haptics SDK** | [Overview](https://github.com/basslet/haptics-sdk) · [Getting Started](https://github.com/basslet/haptics-sdk/blob/main/docs/getting-started.md) · [Documentation](https://github.com/basslet/haptics-sdk/blob/main/docs/README.md) |
| **Haptics Studio Examples** | [Overview](https://github.com/basslet/haptics-studio-examples) · [Guidelines](https://github.com/basslet/haptics-studio-examples/blob/main/1%20Design%20Guidelines/README.md) · [Examples](https://github.com/basslet/haptics-studio-examples/blob/main/2%20Design%20Examples/README.md) · [Code](https://github.com/basslet/haptics-studio-examples/blob/main/3%20Integration%20%26%20Code%20Snippets/README.md) · [Knowledge](https://github.com/basslet/haptics-studio-examples/blob/main/4%20Knowledge%20Base/README.md) · [Skills](https://github.com/basslet/haptics-studio-examples/blob/main/5%20Skills/README.md) |
| **General** | [Code of Conduct](../../CODE_OF_CONDUCT.md) · [Contributing](../../CONTRIBUTING.md) · [License](../../LICENSE) · [Security](../../SECURITY.md) |

# Shared Clips and Expected Results

What the iOS and the Android app have in common, so that both draw, stop, repeat and simplify alike. [The design](../../docs/design/mobile-app.md) says what the app does, [the plan](../../docs/design/mobile-app-plan.md) names the units.

| Folder | Holds | Goes into |
| :--- | :--- | :--- |
| `clips/` | The demos and the clips of the lessons | Both apps |
| `expected/` | One list of cases per unit | The unit tests of both apps |

Both folders are written by `scripts/build_shared.js`. Do not edit them: change the script or its cases in `scripts/shared/`, run `yarn shared:build`, commit the result. A desktop test fails when the committed files are not what the script writes. A changed rule changes `expected/` first; then both apps fail until they follow.

No file in `clips/` names a phone platform.

## Clips

`index.json` lists the clips in order. `use` is `demo` or `lesson`; the lessons also play the Kick demo. `file` is the clip, `sound` its WAV file or `null`. Two clips may name the same sound.

The clips and their sounds come from the desktop's sample projects and are under their licence, [`clips/LICENSE.txt`](clips/LICENSE.txt), not under the MIT licence of this repository. `sweep` is the exception: `scripts/build_shared.js` defines it, with an amplitude point at every frequency time, because an `envelope` has points only there.

A clip file holds:

| Key | Holds |
| :--- | :--- |
| `name` | As shown |
| `lengthMs` | Length of the haptics |
| `sound` | As in the index |
| `haptic` | The clip's `haptic` JSON: times in seconds, values 0 to 1 |
| `ahap` | `continuous` and `transients`, each an AHAP pattern; `transients` may be `null` |
| `waveform` | `amplitudes` 0 to 255 and `timings` in ms |
| `envelope` | `control_points`, each `amplitude` and `frequency` 0 to 1 and `duration_ms` from the point before; it has no emphasis |
| `withoutEmphasis` | `haptic`, `ahap` and `waveform` rendered with the emphasis taken out |

## Reading a Case

Each file in `expected/` is a JSON array. Every case names its `unit` and, in `case`, what it shows. Numbers agree when they differ by at most **0.001**, everywhere. Text, booleans, `null`, the order and the number of entries agree exactly.

"Round" means halves go up.

## Shape

In: `haptic`, and `trimAt` in seconds when the clip is trimmed. Out: `shape`.

```json
{"lengthMs": 750, "amplitude": [[0, 0.5], [750, 0.75]], "frequency": [], "emphasis": [[500, 0.9, 0.4]]}
```

- Times are in ms, not rounded. `amplitude` and `frequency` are `[ms, value]`, `emphasis` is `[ms, amplitude, frequency]`.
- `lengthMs` is the time of the last amplitude point, rounded. When it is 0, the clip is empty and all lists are empty.
- A missing or empty frequency envelope gives `[]`.
- A clip is empty when a time of either envelope is not a finite number, is below 0, goes back, or lies above 3600 s. Equal times are a step.
- Every value of a clip, those of the emphasis included, is limited to 0 to 1, before anything else is done with it.
- `trimAt` absent or 0 is no trim. Otherwise each envelope keeps its points up to `trimAt`; where later points existed and no kept point is at `trimAt`, one is added there with the envelope's value at `trimAt`, also when no point is kept. The added point has no emphasis. The sound of a trimmed clip ends at `trimAt` too.

**The value of a list of points at a time:** on the line between the neighbouring points; before the first point its value, after the last point its value; at a step (two points at one time) the later value; 0 for an empty list.

## Ring

In: `shape`, `mode` (`oneshot`, `hold`, `loop`, `scroll`), `elapsedMs` since the start or `null`. Out: `bars`, `dots` and `strokes`.

- `bars` and `dots` depend on `shape` and `mode` alone: an app works them out once, `Ring(shape, mode)`, and asks `lit(elapsedMs)` for each frame.
- `bars` has 72 entries: `[height, hue, lit]`, or `null` for "after the end".
- A turn is `lengthMs` in Loop, else the larger of `lengthMs` and 1000.
- The clip takes `n = round(72 * lengthMs / turn)` bars, at least 1; none when it is empty.
- Bar `i < n` covers the time from `i * lengthMs / n` to `(i + 1) * lengthMs / n`.
- `height` is the strongest amplitude in that time, both ends included: the values at the two ends and every point between them.
- `hue` is `floor(6 * frequency)` at the middle of that time, at most 5.
- A bar is **passed** when the playhead reaches its start: at `start`, and in Loop again at `start + k * lengthMs`.
- `lit`: with `elapsedMs` at `null`, never. Else the bar has been passed, and either the turn it was last passed in is still running or less than 300 ms have gone by since. In One-shot, Hold and Scroll the one turn runs while `elapsedMs < lengthMs`. Keep passing `elapsedMs` until `lengthMs + 300`.
- A bar with a height below 1/255 is **silent**. It keeps its entry in `bars`.
- A stroke draws `group` bars, from the first on: each one in a large ring (`group` 1), two in a small one (`group` 2). It takes the height of the strongest of them and the hue of the first that is not silent, and it is `null`, the small grey dot, where all of them are silent or after the end. `strokes` holds `"1"`, 72 entries, and `"2"`, 36, each `[height, hue]` or `null`. A dot keeps its place above a silent bar.
- `dots` are `[bar, strength]`, in the order of the bars. An emphasis point sits on bar `floor(ms / lengthMs * n)`, at most `n - 1`. Of the points on bars `3k` to `3k + 2` only the strongest stays, the earliest of equals.

## Dial

In: `gripDeg`, `turned` (whether the ring was ever turned). Out: `grip`, `steps`, `arrows`.

- Degrees run clockwise from 3 o'clock; 90 is at the bottom. `grip` is `gripDeg` brought into 0 to under 360.
- `steps` has 12 entries, step `i` at `30 * i` degrees: 0 not drawn, 1 drawn, 2 bright.
- Before the first turn a step within 40 degrees of the grip is 0 (the arrows are there), the others are 1.
- After it a step closer than 62 degrees to the grip is 2, the others are 1.
- `arrows` is true before the first turn.

## PlayLogic

In: `mode`, `lengthMs`, `gripDeg` (where the grip stands when the logic is made; 0 when absent), `events`. Out: `commands`.

Events are `[name, atMs]`: `press`, `release`, `cancel`, `activate` (screen reader), `leave`, `ended`. A third number on `press`, `release` and `cancel` is the finger, 1 when absent. A turn is `["turn", atMs, degrees, finger]`: how far the grip moved since the last event, clockwise positive.

Commands are `["start", atMs]` and `["stop", atMs]`. A `start` plays from the beginning and cuts off a play that runs. A clip is **playing** from a `start` until a `stop` or `ended`. `ended` arrives when haptics and sound are both over. It belongs to the play of the last `start`: a player never sends it for a play that was cut off or stopped.

- **One finger.** A `press` while a finger is down is ignored, and so is every later event of that second finger. `release`, `cancel` and `turn` count only from the finger that is down. `cancel` is `release`.
- **An empty clip** (`lengthMs` 0) issues nothing.
- **One-shot.** `press` starts. When the clip is playing and `lengthMs >= 1000`, `press` stops instead; a `release` less than 400 ms after that press starts again, a later one does nothing. No other `release` does anything.
- **Hold and Loop.** `press` starts; `release` stops a playing clip.
- **Scroll.** `press` starts nothing; `release` stops a playing clip. The grip's position starts at `gripDeg`, adds up every turn that counts and stays across presses. A step is at every multiple of 30 degrees. A turn hits when it reaches or passes a step: forward in `(before, after]`, backward in `[after, before)`. A hit starts the clip, once however many steps the turn passed. A step reached under 50 ms after the last hit stays due: the first counted `turn` at least 50 ms after that hit plays it, once. `release` and `leave` drop a due step. The 50 ms are those of the cases: the Android app waits longer for a clip that plays as a waveform, and shortens the haptics of close hits, which [the plan](../../docs/design/mobile-app-plan.md) describes.
- **activate** stops a playing clip and starts a stopped one. It does nothing in Scroll and while a finger is down.
- **leave** stops a playing clip and lets go of the finger, so that its `release` does nothing.

## Simpler

`kind` says what a case holds.

| `kind` | In | Out |
| :--- | :--- | :--- |
| `preset` | `phone`, `column` | `settings`: the start values |
| `range` | `range`, `end` (`low` or `high`), `to` | `output`: the range with that end moved; the ends stay at least 10 apart and do not cross |
| `shape`, `ahap`, `waveform` | `settings`, `input` | `output`, the same type |

`settings` are `method` (`envelope`, `waveform`, `onoff`, or `null` where there is no choice), `fixedStrength`, `fixedFrequency`, `emphasis` and `range` as `[low, high]` in percent. The method locks settings: `envelope` turns emphasis off; `waveform` fixes the frequency; `onoff` fixes frequency and strength. `column` is `ahap` for the app that plays AHAP and `waveform` for the app with vibration methods.

- **Full or nothing** (fixed strength): a value of at least 0.02 is 1, a smaller one 0. Along a line, a step (two points at one time) is added where the line reaches 0.02.
- **Fixed frequency:** the middle of the range, `(low + high) / 200`, at every point.
- **Range:** a frequency outside moves to the nearer end. Where the line between two points crosses an end, a point is added at the crossing. A point on an end adds none.
- Full or nothing, on the amplitude, and the range, on a frequency that is not fixed, leave no two equal points in a row. A fixed frequency and an amplitude without fixed strength keep every point.

For a **shape**: the rules apply to `amplitude` and `frequency`. A shape without frequency envelope has frequency 0; when a setting changes that, `frequency` gets a point at 0 and at `lengthMs`. Emphasis off empties `emphasis`; on, its frequency follows the frequency rules, and with fixed strength a point of at least 0.02 gets strength 1 and a weaker one goes.

For **AHAP**: the values of the intensity curve, of the sharpness curve and the intensity of a transient are square roots. Compare their squares with the limits; a crossing lies on the line between the values as they are, at the root of the limit. The sharpness of a transient is not a root. A clip without sharpness curve gets one after the intensity curve, with a point at the first and last time of that curve, when a setting changes its frequency of 0. Emphasis off drops `transients`; a `transients` pattern with no event left is `null`. The continuous events stay. Simulate a phone without emphasis from the `withoutEmphasis` rendering, because the intensity curve of the other one is lowered at emphasis points.

For a **waveform**: only strength applies, as `amplitude / 255`, and full is 255. Emphasis is mixed in: take the `withoutEmphasis` rendering.

## Length

In: `lengthMs`, `elapsedMs` while playing or `null`. Out: `text` on Play and `listText` in the clip list.

- 0 is `no haptics yet`, in the list `Empty`.
- Under 1000 it is `785 ms`; from 1000 on `2.5 s`, one decimal, rounded.
- While playing a clip of 1 s or longer, `text` is `12.4 of 30.0 s`: the elapsed time, at most the length, with one decimal, rounded. Scroll passes `null`.
- A sound that is longer than its haptics does not change the length.

## Age

In: `seconds` since the change. Out: `text` and `spoken`, what a screen reader says.

- Under 2: `just now`. Under 60: `4 s ago`, spoken `4 seconds ago`.
- From 60 on only the largest full unit: `>2 min ago`, spoken `more than 2 minutes ago`. Units in seconds: month 2592000 (`month`), week 604800 (`week`), day 86400 (`day`), hour 3600 (`h`), minute 60 (`min`). `day`, `week` and `month` take an `s` above 1; `h` and `min` do not. Spoken, the words are `minute`, `hour`, `day`, `week`, `month`, with an `s` above 1.
