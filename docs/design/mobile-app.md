| | |
| :--- | :--- |
| **Haptics Studio** | [Overview](../../README.md) · [Design & Integration](../design-and-integration/README.md) · [Source Code](../building.md) · [Architecture](../architecture.md) |
| **Haptics SDK** | [Overview](https://github.com/basslet/haptics-sdk) · [Getting Started](https://github.com/basslet/haptics-sdk/blob/main/docs/getting-started.md) · [Documentation](https://github.com/basslet/haptics-sdk/blob/main/docs/README.md) |
| **Haptics Studio Examples** | [Overview](https://github.com/basslet/haptics-studio-examples) · [Guidelines](https://github.com/basslet/haptics-studio-examples/blob/main/1%20Design%20Guidelines/README.md) · [Examples](https://github.com/basslet/haptics-studio-examples/blob/main/2%20Design%20Examples/README.md) · [Code](https://github.com/basslet/haptics-studio-examples/blob/main/3%20Integration%20%26%20Code%20Snippets/README.md) · [Knowledge](https://github.com/basslet/haptics-studio-examples/blob/main/4%20Knowledge%20Base/README.md) · [Skills](https://github.com/basslet/haptics-studio-examples/blob/main/5%20Skills/README.md) |
| **General** | [Code of Conduct](../../CODE_OF_CONDUCT.md) · [Contributing](../../CONTRIBUTING.md) · [License](../../LICENSE) · [Security](../../SECURITY.md) |

# Mobile App Design

**Status:** direction A, Instrument, picked on 2026-12-25. The mockups wait for approval in [#99](https://github.com/basslet/haptics-studio/issues/99). Work is tracked in [#97](https://github.com/basslet/haptics-studio/issues/97).
**Mood board:** https://claude.ai/artifact/TScy6SHZaovHRCUccVqdji (private until a maintainer shares it)
**Mockups:** https://claude.ai/artifact/Md1XuxCQ6erD6V6THbW194 (private until a maintainer shares it)

## Purpose

The mobile app plays clips on a real phone while someone designs them in Haptics Studio on the desktop. It also works without the desktop, which Apple requires, by playing built-in demos, showing what the phone's haptics can do and teaching the basics.

It replaces the iOS and Android sample apps in [`companion/`](../../companion).

## What It Does

| Part | Without the desktop | Paired with the desktop |
| :--- | :--- | :--- |
| Play | Fewer than 10 built-in demo clips | The open project's clips, following the clip selected on the desktop |
| Learn | What haptics are, how to design for them, where to download the desktop app | The same |
| Settings | This phone: what it reports about its haptics; privacy policy, licences, version | The same, and the paired computer |
| First start | One screen that lets you feel a clip at once | Shown once |

### Play modes

| Mode | Press | Setting |
| :--- | :--- | :--- |
| One-shot | A short press fires the whole clip | None |
| Hold | The clip plays once while pressed and stops on release | None |
| Loop | The clip repeats while pressed | Pause between repeats, in milliseconds |
| Scroll | Turning the ring around the play button fires the clip at every step; a faster turn fires faster | None; the middle shows the time between hits |

In Scroll there is no play button. White marks what to touch, so the white moves from the middle to a grip on the ring, and the middle becomes a readout. Until the first turn it says "Drag the ring around", with arrows on both sides of the grip.

The ring has 12 steps a turn, so a comfortable turn covers about 2 to 20 hits a second, or 500 to 50 ms from one hit to the next. A range of 1 to 50 ms was the starting idea. It does not give separate hits: Google calls a gap of 5 to 10 ms undetectable, advises 50 ms or more, and shows a motor that still rings 50 ms after it is switched off ([effects](https://developer.android.com/develop/ui/views/haptics/custom-haptic-effects), [actuators](https://developer.android.com/develop/ui/views/haptics/actuators), read 2026-12-25). [#100](https://github.com/basslet/haptics-studio/issues/100) measures it on real phones and may move the limit.

### Sound

Every clip plays with its sound. The app has no sound switch: whoever wants silence turns the phone's volume to zero. If the volume is at zero on the first start, the first screen asks to turn it up, because the clip is meant to be heard as well as felt; it does not block the press. Later, Play only says "volume off" beside the clip's length. The demos are therefore picked from sample clips that have audio, which leaves out the Freeform Haptics project.

## UX Principles

1. **Thumb first, eyes elsewhere.** The designer looks at the desktop. The play button is the largest thing to press, sits in thumb reach and never moves between modes.
2. **Follow the desktop.** When paired, the phone loads the clip that is open on the desktop, and edits arrive as they are made.
3. **A press answers at once.** Clips are stored on the phone before they can be pressed. The network is never between the finger and the motor.
4. **Only the clip vibrates.** Tabs, switches and errors stay silent, so every vibration a designer feels is their own work.
5. **Modes change the ring, not the page.** One screen for playing, and at most one setting per mode.
6. **Every tab works alone.** Demos, tutorial and phone details need no desktop, network or permission.
7. **Say what the phone cannot do.** A phone without haptics, or a clip played in a simpler form, is named in plain words. No button does nothing.
8. **Ask late, explain first.** The network permission is asked for when someone taps Connect, never at first start. Typing the address is an equal way in.

## Guidelines

- **The ring is the clip.** Bar length is amplitude, colour runs from low frequency (indigo) to high (pink), and a dot is an emphasis point. In Loop, the gap in the ring is the pause, drawn to scale. In Scroll, each tick is one hit.
- **Colour has one job each.** The values are the desktop's, from `frontend/src/styles/theme.style.ts`: white is touch, `#6178FD` amplitude and the selected mode, `#FF66BF` high frequency and the bird, `#A8BEFF` emphasis, `#FFBE00` a limit of this phone. Grounds are `#18191A` and `#272727`.
- **Type.** Inter, as on the desktop, with tabular figures for values. Nothing is smaller than 14, and text follows the system's size setting; the ring gives way before text does.
- **Contrast** is at least 4.5:1, and 7:1 for small text. Targets are at least 48.
- **Shell.** The system's own tab bar, sheets and back gesture; only the ring is custom.
- **Motion.** Only the clip moves. Reduce Motion keeps the playhead and drops the rest.
- **Screen readers.** The ring is one adjustable control that speaks its value.
- **Words.** Name the thing: "Pause 120 ms", not "Loop speed".

## Directions

| Direction | Idea | Gains | Costs |
| :--- | :--- | :--- | :--- |
| A, Instrument | The ring is the whole screen | Usable without looking; one strong shape | One clip at a time; the list is one tap away |
| B, Pocket editor | The desktop's plot continues on the phone | Nothing new to learn; the list stays in view | A small play button; repeats what the desktop shows |
| C, Wingbeat | The bird's wings become the ring | The most recognisable; strong store pictures | Strength is harder to read; a pink screen is loud in long sessions |

A was picked, because the phone is used while the eyes are on the desktop.

## What the Platforms Require

Read on 2026-12-25 from Apple's and Google's documentation. Nothing here has been tried on a phone or in a store review.

| Requirement | What it means for the design |
| :--- | :--- |
| Apple: an app works "without requiring installation of another app" ([4.2.3](https://developer.apple.com/app-store/review/guidelines/)) | Demos, Learn and This phone are complete without the desktop |
| Apple: no "names, icons, or imagery of other mobile platforms" (2.3.10) | The iOS app and its store pictures never mention Android |
| Apple and Google: a privacy policy link inside the app | It sits in Settings |
| iOS asks before an app may use the local network, and offers no way to look up the answer ([TN3179](https://developer.apple.com/documentation/technotes/tn3179-understanding-local-network-privacy)) | Ask after a tap on Connect; explain first on a screen with one button, Continue; design "refused" and "nothing found" as their own states |
| iOS: receiving the desktop's UDP broadcast needs an entitlement that Apple grants on request (TN3179) | Typing the address is an equal way in. See the open question below |
| Android 17: the same kind of permission, once the app targets API 37 ([local network permission](https://developer.android.com/privacy-and-security/local-network-permission)) | The Android explanation can be declined with "Not now" |
| iOS reveals only whether haptics are supported and the limits of each parameter; Android reveals more, and much of it can be unknown | This phone shows what it gets, says what the system does not reveal, and has a test tap |
| iPads have no haptics, and Apple wants iPhone apps to run on them (2.4.1) | A clear message instead of silent buttons |

### Open Questions

- **The computer's address.** Typing it is the way in when the phone finds nothing, but the desktop app shows its address nowhere, so people have to look it up in their computer's network settings. Showing it in the desktop's Devices panel would fix that. To be decided with the next question.
- **How phones find the desktop on iOS.** Either Apple grants the broadcast entitlement (see [#65](https://github.com/basslet/haptics-studio/issues/65)), or the desktop also advertises itself over Bonjour, which needs no grant but changes the desktop app. To be decided before the connect screen is final, in [#99](https://github.com/basslet/haptics-studio/issues/99).
- **The store name.** An unrelated iPhone app called [Haptics Studio](https://apps.apple.com/us/app/haptics-studio/id1624792731) is already in the App Store, so this app may need another name there. To be decided before [#66](https://github.com/basslet/haptics-studio/issues/66).

## How It Is Built

Two native apps, Swift and Kotlin, growing out of the existing sample apps. A shared codebase was considered and not chosen: the hard parts, haptic playback and reading the hardware, are native on each platform anyway, and the network and playback code already exists twice.
