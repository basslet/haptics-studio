| | |
| :--- | :--- |
| **Haptics Studio** | [Overview](../../README.md) · [Design & Integration](../design-and-integration/README.md) · [Source Code](../building.md) · [Architecture](../architecture.md) |
| **Haptics SDK** | [Overview](https://github.com/basslet/haptics-sdk) · [Getting Started](https://github.com/basslet/haptics-sdk/blob/main/docs/getting-started.md) · [Documentation](https://github.com/basslet/haptics-sdk/blob/main/docs/README.md) |
| **Haptics Skills** | [Overview](https://github.com/basslet/haptics-skills) · [Guidelines](https://github.com/basslet/haptics-skills/blob/main/1%20Design%20Guidelines/README.md) · [Examples](https://github.com/basslet/haptics-skills/blob/main/2%20Design%20Examples/README.md) · [Code](https://github.com/basslet/haptics-skills/blob/main/3%20Integration%20%26%20Code%20Snippets/README.md) · [Knowledge](https://github.com/basslet/haptics-skills/blob/main/4%20Knowledge%20Base/README.md) · [Skills](https://github.com/basslet/haptics-skills/blob/main/5%20Skills/README.md) |
| **General** | [Code of Conduct](../../CODE_OF_CONDUCT.md) · [Contributing](../../CONTRIBUTING.md) · [License](../../LICENSE) · [Security](../../SECURITY.md) |

# Mobile App Design

**Status:** direction A, Instrument, picked on 2026-12-25; the mockups approved the same day for a first build ([#99](https://github.com/basslet/haptics-studio/issues/99)). Both apps are built; two test rounds on real phones are done, and what they left open is on [#108](https://github.com/basslet/haptics-studio/issues/108). Work is tracked in [#97](https://github.com/basslet/haptics-studio/issues/97).
**Mood board:** https://claude.ai/artifact/TScy6SHZaovHRCUccVqdji (private until a maintainer shares it)
**Mockups:** clickable at https://claude.ai/artifact/Md1XuxCQ6erD6V6THbW194 (private until a maintainer shares it)

## Purpose

The mobile app plays clips on a real phone while someone designs them in Haptics Studio on the desktop. It also works without the desktop, which Apple requires, by playing built-in demos, showing what the phone's haptics can do and teaching the basics.

It is two apps, one for iPhone and one for Android, in [`companion/`](../../companion).

## What It Does

| Part | Without the desktop | Paired with the desktop |
| :--- | :--- | :--- |
| Play | Fewer than 10 built-in demo clips, played as designed or like a simpler phone | The open project's clips, following the clip selected on the desktop |
| Learn | The basics, design tips from real clips, where to download the desktop app | The same |
| Settings | This phone: what it reports about its haptics; licences, version; a link to the privacy policy once it has an address | The same, and the paired computer |
| First start | One screen that lets you feel a clip at once | Shown once |

### Play modes

| Mode | Press | What stops it |
| :--- | :--- | :--- |
| One-shot | A press plays the whole clip | Its end, or press and hold |
| Hold | The clip plays once while pressed | Release |
| Loop | The clip repeats while pressed, without a pause | Release |
| Scroll | Dragging the grip around the ring fires the clip at every step; a faster turn fires faster; the middle shows the time between hits | The next hit, or letting go |

No mode has a setting: under the ring there are only the four modes and the button for [simulating a simpler phone](#simulating-a-simpler-phone) (decided 2026-12-25). One line appears above the modes while a one-shot of 1 s or longer plays, "Press and hold to stop, tap to restart", because nothing else shows how to stop it.

A one-shot of 1 s or longer goes quiet as soon as a finger lands on the playing button. Holding leaves it stopped; letting go within 0.4 s starts it again. The press that started the clip never stops it, however long it lasts. A shorter clip starts again at once on every press, so it can be tapped like a drum. In every mode a touch the system cancels counts as a release.

Leaving Play stops the clip, and coming back does not resume it (decided 2026-12-25). Leaving means picking another clip or mode, opening another tab, opening a panel over Play (the clip list, the connection, the simpler phone), or leaving the app. It matters most in One-shot, the only mode where a clip plays on with no finger on the screen. The app stops the clip itself when a panel opens, because the system may not report a covered screen as left. Turning or folding the phone is not leaving.

In Scroll there is no play button. White marks what to touch, so the white moves from the middle to a grip on the ring, and the middle becomes a readout. Until the first turn it says "Drag the ring around", with arrows on both sides of the grip.

The ring has 12 steps a turn, so about 10 turns a minute give 2 hits a second and 100 turns a minute give 20, or 500 to 50 ms from one hit to the next. Turning faster than that does not fire faster: hits stay at least 50 ms apart. On an Android phone a clip that plays as a waveform keeps at least 90 ms, a limit it reaches at about 55 turns a minute. Each hit cuts off the one before it. A thumb reaches the fast end: on a Pixel 10, the system's record has 20 hits in a row, asked for 49 to 128 ms apart, 9 of the 19 gaps at 49 to 51 ms. A range of 1 to 50 ms was the starting idea. It does not give separate hits: Google calls a gap of 5 to 10 ms undetectable, advises 50 ms or more, and shows one example motor that still rings 50 ms after it is switched off ([effects](https://developer.android.com/develop/ui/views/haptics/custom-haptic-effects), [actuators](https://developer.android.com/develop/ui/views/haptics/actuators), read 2026-12-25). Google counts the silence between two hits and the ring counts from start to start, so only very short clips keep a gap at the fast end. What was measured is in [the table below](#measured-on-real-phones).

### Very short and very long clips

One rule draws every clip, checked in the mockups with 50 ms and 30 s:

- **Under 1 s, a full turn of the ring is one second.** 50 ms is a small arc, so the ring shows how short the clip is.
- **From 1 s, a full turn is the whole clip.** The bars cover more time as the clip gets longer: about 0.4 s each at 30 s. Each bar shows the strongest moment inside it, and close emphasis points share one dot. While the clip plays, its length reads "12.4 of 30.0 s".
- **In Loop, a full turn is always the clip**, so the ring closes, also for a clip under 1 s.
- **Where a clip is silent, below 1/255 of full strength, its bars are the small grey dots of the time after its end**, lit or not.
- **Played bars are bolder and stay lit for at least 0.3 s,** because 50 ms is over in three frames.
- **There is no limit and no special case for clips over 30 s.** The desktop takes audio up to 10 minutes; such a clip plays in full and its ring gets coarser (decided 2026-12-25).

Lengths read "785 ms" under 1 s and "2.5 s" from there on.

### Changing the clip

Swiping the clip name left or right goes to the next or previous clip, and so do the arrows beside it; the list wraps around. A tap on the name opens the list. Changing the clip stops the one that plays.

### Sound

Every clip that has sound plays with it. A project can hold clips without audio; Play then says "no sound" beside the length. The app has no sound switch: whoever wants silence turns the phone's volume to zero. If the volume is at zero on the first start, the first screen asks to turn it up, because the clip is meant to be heard as well as felt; it does not block the press. Later, Play only says "volume off" beside the clip's length. The demos are therefore picked from sample clips that have audio, which leaves out the Freeform Haptics project.

### Simulating a simpler phone

A button below the four modes opens a panel that slides up over Play. It makes every clip play the way a simpler phone would, so a designer can feel what is left of it (decided 2026-12-25).

- **Three phones to pick from,** Mid-range, Budget and Old, and Off. Each can be changed, its settings are kept, and Reset brings back ours.
- **Four settings:** fixed strength (full or nothing), fixed frequency (the middle of the range), emphasis points on or off, and a frequency range in percent. The clip's frequencies are squeezed into the range: with 25 to 75 %, the values 0, 50 and 100 % become 25, 50 and 75 % (decided 2026-12-28).
- **On Android also the vibration method.** Envelope (Android 16, strength and frequency), Waveform (Android 8, strength only) or On/off (what older phones did). A method that cannot do something fixes that setting: a waveform has no frequency, on/off has neither frequency nor strength. The app renders both with the SDK, which writes emphasis into an envelope as short hits, so no method leaves it out (decided 2026-12-28); On/off is the waveform of the clip with full or no strength; in a silence under 80 ms the phone still gets 1 of 255, as in every waveform, so that the next hit is not weak. A phone without envelopes does not offer them, and shows Mid-range as what it does already. With Off, the panel names the method the open clip uses on this phone.
- **Side by side.** The panel has two play buttons, "As designed" and the simpler phone, for the clip that is open on Play.
- **Never forgotten.** While it is on, the button on Play reads "Like a budget phone" in the colour of limits, and the ring is drawn as it plays. The sound does not change.

| Starts as | iPhone | Android |
| :--- | :--- | :--- |
| Mid-range | Range 25 to 75 % | Envelope, range 25 to 75 % |
| Budget | Fixed frequency, no emphasis | Waveform, no emphasis |
| Old | Fixed strength and frequency, no emphasis | On/off, no emphasis |

These start values are guesses until they are compared with real phones ([#108](https://github.com/basslet/haptics-studio/issues/108)). The simulation can only take away: a good motor still starts and stops faster than a cheap one, so it shows which parts of a clip are lost, not how another phone feels.

### Learn

Three short lessons follow the desktop's tutorials, in their order, with their words and their clips, so both teach the same thing with the same feel (decided 2026-12-25). Frequency has a third example that no tutorial has, Sweep: steps between low and high, then a glide from one to the other and back.

| Lesson | Follows the desktop's tutorial | Steps |
| :--- | :--- | :--- |
| The basics | The Basics of Haptic Design | What haptics are, Amplitude, Modulation, Frequency, Emphasis |
| Design tips | Design Tips for Audio | Four of its clips, each with what it should feel like and one tip: a button, a step in snow, an old wooden box, an oar in the water |
| Make your own | The three tutorials about the editor | One screen: start from a sound or draw a clip by hand, on the desktop, and where to download it |

- **Every step is played, not only read.** One to three buttons, one idea, and at most four lines of text.
- **The lessons teach the ring as well:** a longer bar is stronger, blue is low, pink is high, a dot is an emphasis point.
- **How to use the editor stays on the desktop.** A tutorial opened there reaches a paired phone like any other project, so its clips can be felt while its text is read on the computer.
- **Where a phone cannot show the difference,** for example Low and High on a motor with one frequency, the step says so.

### Paired with the desktop

- The phone follows the clip that is open on the desktop. Picking a clip on the phone also opens it on the desktop, and on any other paired phone.
- The clip list shows the project's clips under their group headings.
- A clip without haptics, such as a new one or the title page of a tutorial, says "no haptics yet". Its ring stays grey and its play button is not white, because pressing it does nothing.
- Play says when the last change became playable on the phone, haptics and sound together, for example "updated 4 s ago", so a designer knows that a press plays the edit. It counts seconds up to 60 and then only the largest full unit: ">2 min ago", ">3 h ago", then days, weeks and months. A screen reader says "more than 2 minutes ago".
- Tapping the computer's name opens the connection panel: connected or not, the last change with its clip and time, the project, the address, and Disconnect. The panel opens downwards from the top, where the name is. Settings opens the same panel.
- Disconnecting does not unpair. The desktop keeps every phone it has paired with, so connecting again needs no code (decided 2026-12-25).
- When the connection drops, the phone says so and tries again, and the clips it holds still play. Disconnect removes them, and Play shows the demos again.

## UX Principles

1. **Thumb first, eyes elsewhere.** The designer looks at the desktop. The play button is the largest thing to press, sits in thumb reach and stays in place in One-shot, Hold and Loop. In Scroll the ring around that spot takes over.
2. **Follow the desktop.** When paired, the phone loads the clip that is open on the desktop, and edits arrive as they are made.
3. **A press answers at once.** Clips are stored on the phone before they can be pressed. The network is never between the finger and the motor.
4. **Only the clip vibrates.** Tabs, switches and errors stay silent, so every vibration a designer feels is their own work.
5. **Modes change the ring, not the page.** One screen for playing; the only option on it is the simpler phone.
6. **Every tab works alone.** Demos, tutorial and phone details need no desktop, network or permission.
7. **Say what the phone cannot do.** A phone without haptics, or a clip played in a simpler form, is named in plain words. No button does nothing.
8. **Ask late, explain first.** The network permission is asked for when someone taps Connect, never at first start. Typing the address is an equal way in, but needs the same permission.

## Guidelines

- **The ring is the clip.** Bar length is amplitude, colour runs from low frequency (indigo) to high (pink), and a dot is an emphasis point. In Scroll, each tick is one hit.
- **Colours mean the same everywhere.** White is what you touch. In a clip, the colour of a bar runs from `#6178FD` (low frequency) to `#FF66BF` (high), the desktop's amplitude and frequency colours, and `#A8BEFF` marks emphasis. Outside a clip, `#6178FD` marks the selected mode, `#FF66BF` is the bird, and `#FFBE00` a limit of this phone. These values and the ground `#272727` are in `frontend/src/styles/theme.style.ts`; the main ground `#18191A` is the sample apps' background.
- **Type.** Inter, as on the desktop, with tabular figures for values. Nothing is smaller than 14, and text follows the system's size setting; the ring gives way before text does.
- **Contrast.** Text has at least 4.5:1, and small text aims for 7:1. `#6178FD` and `#FF66BF` draw shapes and never text, because `#6178FD` reaches only 4.7:1 on `#18191A` and 4.0:1 on `#272727`; a label on `#6178FD` is near black. Targets are at least 48.
- **Devices.** Phones only, foldables included; there is no tablet design (decided 2026-12-25). On a screen whose shorter side is at least 600 dp, which is an unfolded phone, the clip list that otherwise slides up stands beside Play, one on each side of the fold, and the ring shrinks to fit the lower height. On every other phone the app stays upright. The other screens stay one column. The mockup uses 841 by 701 dp. Apple's iPhone Duo measures 951 by 669 points unfolded and 466 by 678 folded (its simulator in Xcode 27.2); folded it is shorter than any mockup, so there the ring shrinks until the modes, the button below them and the tabs fit.
- **Shell.** The system's own tab bar, sheets and back gesture; only the ring is custom.
- **Motion.** Only the clip moves. Reduce Motion keeps the playhead and drops the rest.
- **Screen readers.** The ring is one adjustable control that speaks its value. Activating the play button starts the clip and activating it again stops it in every mode that has one, so nobody has to hold a finger down.
- **Words.** Name the thing: "120 ms between hits", not "Speed".

## Directions

| Direction | Idea | Gains | Costs |
| :--- | :--- | :--- | :--- |
| A, Instrument | The ring is the whole screen | Usable without looking; one strong shape | One clip at a time; the list is one tap away |
| B, Pocket editor | The desktop's plot continues on the phone | Nothing new to learn; the list stays in view | A small play button; repeats what the desktop shows |
| C, Wingbeat | The bird's wings become the ring | The most recognisable; strong store pictures | Strength is harder to read; a pink screen is loud in long sessions |

A was picked, because the phone is used while the eyes are on the desktop.

## What the Platforms Require

Read on 2026-12-25 from Apple's and Google's documentation. What was tried on a phone is in [the table below](#measured-on-real-phones); nothing has been through a store review.

| Requirement | What it means for the design |
| :--- | :--- |
| Apple: an app works "without requiring installation of another app" ([4.2.3](https://developer.apple.com/app-store/review/guidelines/)) | Demos, Learn and This phone are complete without the desktop |
| Apple: no "names, icons, or imagery of other mobile platforms", unless "specific, approved interactive functionality" needs them (2.3.10) | The iOS app, its store pictures and its store text never mention Android |
| Apple and Google: a privacy policy link inside the app | Settings gets it before the store release ([#66](https://github.com/basslet/haptics-studio/issues/66)), when the policy has an address |
| iOS asks before an app may use the local network, and offers no general way to look up the answer ([TN3179](https://developer.apple.com/documentation/technotes/tn3179-understanding-local-network-privacy)) | Ask after a tap on Connect; explain first on a screen with one button, Continue; design "refused" and "nothing found" as their own states. A refusal also blocks a typed address, so that state leads to the phone's settings, not to typing |
| iOS: receiving the desktop's UDP broadcast needs an entitlement that Apple grants on request (TN3179) | Typing the address is an equal way in. See the open question below |
| Android 17: the same kind of permission, once the app targets API 37 ([local network permission](https://developer.android.com/privacy-and-security/local-network-permission)) | The Android explanation can be declined with "Not now" |
| iOS reveals only whether haptics are supported and the limits of each parameter; Android reveals more, and much of it can be unknown | This phone shows what it gets, says what the system does not reveal, and has a test tap |
| Apple's Core Haptics does not play on iPads. An app built only for iPhones can still be installed there ([compatible devices](https://developer.apple.com/help/app-review/before-submitting-for-review/test-compatible-devices), 2.4.1) | The iOS app is built only for iPhones. On an iPad the phone layout runs and says that the device has no haptics |
| Android: an app that targets API 36 cannot fix its orientation or shape on screens whose shorter side is at least 600 dp ([Android 16](https://developer.android.com/about/versions/16/behavior-changes-16)) | The unfolded layout also works turned and resized. A tablet shows it too, without a design of its own |

### Open Questions

- **How phones find the desktop on iOS.** Either Apple grants the broadcast entitlement (see [#65](https://github.com/basslet/haptics-studio/issues/65)), or the desktop also advertises itself over Bonjour, which needs no grant but changes the desktop app. Until one of them is decided, an iPhone connects by a typed address ([#110](https://github.com/basslet/haptics-studio/issues/110#issuecomment-8070334281)).
- **The store name.** An unrelated iPhone app called [Haptics Studio](https://apps.apple.com/us/app/haptics-studio/id1624792731) is already in the App Store, so this app may need another name there. To be decided before [#66](https://github.com/basslet/haptics-studio/issues/66).

### What the Desktop Does for the Phones

Following the desktop, live edits and picking a clip from the phone work with the messages the older apps use. For the mobile app the desktop also does this ([#110](https://github.com/basslet/haptics-studio/issues/110), [#118](https://github.com/basslet/haptics-studio/issues/118)):

- A trimmed clip reaches the phone with its haptics up to the trim and the time of the trim, and a trim is sent like any other edit.
- A clip reply goes to the phone that asked.
- The desktop announces itself for as long as it runs, so a second phone finds it too.
- The Devices panel shows the computer's network address, for people who type it on the phone.
- The project carries the computer's name, so a phone that was given the address can show it.

The phone tells people to update an older desktop, which does not say that it knows these messages.

## How It Is Built

Two native apps, Swift and Kotlin, grown out of the sample apps that were there ([decided](https://github.com/basslet/haptics-studio/issues/97#issuecomment-8065628056)). A shared codebase was considered: the hard parts, haptic playback and reading the hardware, are native on each platform anyway. What both apps have to do alike is held together by the clips and expected results in [`companion/shared`](../../companion/shared/README.md).

## Measured on Real Phones

From the two test rounds ([#108](https://github.com/basslet/haptics-studio/issues/108)); the questions are those of [#100](https://github.com/basslet/haptics-studio/issues/100). A question without a date was not answered yet; where only a part was, the result says so. How it was measured, and what it means for other apps, is in [What Phones Do with Fast Haptics and Sound](phone-haptics-findings.md).

| Date | Phone, system version | Question | Result | Changed |
| :--- | :--- | :--- | :--- | :--- |
| 2026-12-27 | iPhone 15 | Hits 50 and 100 ms apart: are they separate? The app goes no faster than 50 ms; 20 and 30 ms need a changed constant | Yes at both, once the sound comes in blocks of 5 ms; 20 and 30 ms were not tried | Blocks of 5 ms (#150) |
| 2026-12-27 | Pixel 10, Android 16 | the same | As envelopes yes, down to 50 ms. As waveforms soft or lost at 150 ms and less | Hits of a waveform are kept apart and shortened (#149); the limit is in the next row |
| 2026-12-27 | Pixel 9, Android 17 | the same | It takes one waveform every 80 ms, and falls behind its sound at that rate | At least 90 ms (#182) |
| 2026-12-27 | Pixel 10, Android 16 | How fast does a thumb turn the ring? | 20 hits in a row were asked for 49 to 128 ms apart in the system's record, 9 of the 19 gaps at 49 to 51 ms, so 50 ms is reached | |
| 2026-12-27 | all three | Scroll with a clip longer than the time between hits: cut short, or limit the rate? | Cut short works. An attack that comes later than the next hit is lost, as in Switch and Gear | |
| 2026-12-27 | Pixel 10, Android 16; Pixel 9, Android 17 | Loop, also with a clip of 50 ms: a stumble at the repeat? | None with Rowing, for 23 s on the Pixel 10; no hum in Rowing and Switch on the Pixel 9. A clip of 50 ms was not tried | |
| | | Delay from touch to vibration | | |
| | Pixel 10, Android 16 | Which values of This phone stay "Unknown"? | Not written down yet. Known from the system's record: the shortest point is reported as 20 ms | It counts as a recommendation (#148) |
| 2026-12-27 | all three | Do sound and haptics stay together, also over Bluetooth? | They start together on the speaker, but on both Pixels the first press after a clip was opened is slightly off. They stayed together for 23 s of Loop on the Pixel 10; Loop was not checked for this on the other two. Bluetooth was not tried | |
| | | Does the first screen notice the volume leaving zero? | | |
| 2026-12-27 | iPhone 15 | iPhone: does a typed address connect, and what does the app see when the local network is refused? | It connects; a refusal was not tried | |
| | | Silent mode, Low Power Mode or Battery Saver, system haptics off: what still plays? | | |

One question of #100 does not arise in the app: whether a hit is lost while a loop plays. Every start ends the play before it.
