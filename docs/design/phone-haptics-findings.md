| | |
| :--- | :--- |
| **Haptics Studio** | [Overview](../../README.md) · [Design & Integration](../design-and-integration/README.md) · [Source Code](../building.md) · [Architecture](../architecture.md) |
| **Haptics SDK** | [Overview](https://github.com/basslet/haptics-sdk) · [Getting Started](https://github.com/basslet/haptics-sdk/blob/main/docs/getting-started.md) · [Documentation](https://github.com/basslet/haptics-sdk/blob/main/docs/README.md) |
| **Haptics Skills** | [Overview](https://github.com/basslet/haptics-skills) · [Guidelines](https://github.com/basslet/haptics-skills/blob/main/1%20Design%20Guidelines/README.md) · [Examples](https://github.com/basslet/haptics-skills/blob/main/2%20Design%20Examples/README.md) · [Code](https://github.com/basslet/haptics-skills/blob/main/3%20Integration%20%26%20Code%20Snippets/README.md) · [Knowledge](https://github.com/basslet/haptics-skills/blob/main/4%20Knowledge%20Base/README.md) · [Skills](https://github.com/basslet/haptics-skills/blob/main/5%20Skills/README.md) |
| **General** | [Code of Conduct](../../CODE_OF_CONDUCT.md) · [Contributing](../../CONTRIBUTING.md) · [License](../../LICENSE) · [Security](../../SECURITY.md) |

# What Phones Do with Fast Haptics and Sound

Measured on 2026-12-27 and 28 while building the [mobile app](mobile-app.md), written for anyone who plays designed haptics on phones. Each finding says how it was measured and how far it reaches: one iPhone 15, one Pixel 10 (Android 16, then Android 17 after an update) and one Pixel 9 (Android 17), one tester. Results on the Pixel 10 are from Android 16 unless they say otherwise.

"Felt" is what the tester said. "Measured" comes from a log, a recording or the system's own record. "Likely" is a conclusion that nothing has tested yet.

## In Short

| If you | then |
| :--- | :--- |
| play short sounds quickly after each other on iOS | ask for a short block of sound, `setPreferredIOBufferDuration(0.005)`. In the usual 21 ms, hits cancel each other. |
| play designed clips as envelopes on Android 16 | use `WaveformEnvelopeBuilder`, and know that a Pixel 10 with Android 16 stays silent for a whole envelope that has one point at the highest frequency it reports. `BasicEnvelopeBuilder` takes a felt intensity and plays middle strengths far weaker. Stay near the resonance: the same strength is far weaker at low frequencies. |
| want emphasis in an envelope | write each hit into it as points: 10 ms of silence, then 15 to 30 ms at 75 to 100 % strength, falling from just below the highest frequency to the resonance. The hits of a waveform still feel better, but it has no frequency. |
| repeat short waveforms on Android | make each one short: let it end about 95 ms before the next one, or after its strong part. The motor stays busy after a waveform, and the attack of what you send in that time is lost. |
| design a clip that will repeat fast | put its attack into the first 30 ms. Where each hit stops the one before, what comes later than the next hit is never felt. |
| write 1 of 255 for silence on Android | expect a hum on some phones. Use 0 in long silences, but keep 1 in those under about 80 ms, or the next hit is weak. |
| test any of this | read what the phone really played. The call returns on time also when nothing is felt. |

## iPhone: the Block of Sound Decides (#150)

**Seen:** turning the app's ring fast plays one hit about every 50 to 64 ms. Haptics and sound got "sloppy", like "a horse gallop"; below 64 ms only the last hit was left.

**Cause, measured.** The system takes sound from an app in blocks. On the iPhone 15 a block is 21.3 ms long (`ioBufferDuration`, 1024 frames at 48 kHz). The app stops its `AVAudioPlayerNode` and starts it again for each hit, and both take effect at a block's edge:

- The calls for a hit with sound take 12 to 15 ms in the middle and up to 23 ms in this test, up to 77 ms in the app. The motor alone takes 0 to 1 ms.
- Hits land on the grid of the blocks: meant 100 ms apart, they came 85 to 107 ms apart. That is the gallop.
- At 64 and 50 ms, each stop removed the hit before it was played.

**How it was measured:** a debug screen fires 20 hits by a timer and records the app's own mix (a tap on the engine's main mixer). The time between hits is counted in the recording. 20 hits in each run:

| Way to start the sound | Block | 100 ms apart | 64 ms apart | 50 ms apart |
| :--- | ---: | :--- | :--- | :--- |
| Stop the player, start it | 21 ms | 20 hits, 85 to 107 ms | **1 hit**, the last | **1 hit**, the last |
| Player never stops, "as soon as possible" | 21 ms | 20 hits, 85 to 127 ms | 20 hits, 64 ms | 20 hits, 42 to 64 ms |
| Player never stops, each hit at an exact time 26 ms ahead | 21 ms | 9 hits | none at full strength | 10 hits |
| Stop the player, start it | 5 ms | 20 hits, 100 ms | 20 hits, 60 to 65 ms | 20 hits, 50 ms |
| Player never stops, "as soon as possible" | 5 ms | 100 ms (17 hits; the recording was copied before its end) | 20 hits, 60 to 65 ms | 20 hits, 50 ms |
| Player never stops, each hit at an exact time 10 ms ahead | 5 ms | 20 hits, 99 to 101 ms | 20 hits, 63 to 65 ms | 20 hits, 49 to 51 ms |

In the two runs with "as soon as possible", the first gap was up to 27 ms longer than the rest.

**Felt:** with the 5 ms block every way played correctly, haptics and sound. With the 21 ms block there were hiccups and lost hits.

With that one line in the normal app and nothing else changed, turning the ring fast "works perfectly".

**What follows:**

- One line fixes it. A player that never stops is not needed. With 21 ms blocks it brings the lost hits back, but not evenly.
- 64 ms looks perfect with the player that never stops only because it is three blocks long.
- An exact time needs more lead than one block. With one block and 5 ms, hits came too late and lost their attack.
- `.interrupts` without a time fades the old sound out for about one block before the next one starts. With a time, the change is exact to the sample. Seen in `AVAudioEngine`'s offline rendering on macOS.
- The 5 ms are a wish. The system may give another length, so read `ioBufferDuration` back.

**Core Haptics is not the limit.** 20 hits on one player, each with a stop before it, were felt at 200, 150, 100, 80, 64 and 50 ms. The engine keeps running, and each hit is one more pattern in it.

**Open:** why hits were lost for the hand as well while sound played in 21 ms blocks, although the calls to the motor were on time. The price of the short block in battery is not measured, nor is a Bluetooth output.

## Android: the Motor Is Busy after a Waveform (#149)

**Seen:** on both Pixels the first of several fast hits is clear, and the next ones are soft or gone. The closer they are, the worse.

**Cause, measured** in the log of the vibrator service: after a waveform ends or is cut off, the motor stays busy.

| After this | the motor is busy for |
| :--- | ---: |
| a waveform that is cut off (Pixel 9 and Pixel 10) | about 65 ms: 63 to 70 in the middle of most runs, single values from 33 to 77 |
| a waveform that ended by itself (Pixel 9, 30 ms long) | about 80 to 95 ms after its last step |
| an envelope at exact strength that is cut off (Pixel 10) | about 20 ms: 14 to 31 |

A waveform sent in that time starts on time in the system's record. The motor itself starts late, but the steps are not moved back, so the first ones pass while it does not run. A click has its force in the first 40 ms, so the click is lost:

| Time between hits | Force that gets through (worked out) | Felt |
| ---: | ---: | :--- |
| 200 ms | 100 % | all |
| 150 ms | 45 % | starts to struggle |
| 100 ms and less | 4 % | swallowed |

**Tested by changing one thing:** the clip "ui_click" has 110 ms of steps, but its strong part is 30 ms. With only that part, a Pixel 9 plays every hit at 100 ms and at 80 ms.

**A hit that comes too early starts late and still lasts its full time.** Measured with hits of 30 ms, 80 ms apart: after the first hit the motor is free 25 to 34 ms into the next one, after the second 46 to 54 ms, and from the third on 62 to 69 ms (two runs). So the hits push each other back until each one lies wholly in the busy time, and yet all 20 were felt. Likely the motor then plays the strength that is due at that moment, or the last one, which is still strong in a hit of 30 ms and only the weak tail in a longer click.

**What follows for a click of any length:** let each hit end about 95 ms before the next one starts, but not before its strong part of about 30 ms is over. The app does this. The 95 ms are worked out from the numbers above; the hits on record were all cut to the 30 ms. In the app, on a Pixel 10 that plays waveforms, slow and fast turns with a kick of 0.53 s "all work well": in the fast part, 19 hits came 80 to 115 ms apart, each cut to 30 ms at its full peak (measured with a limit of 80 ms; the app keeps 90).

**A clip whose attack comes late cannot be scrolled fast, on any phone.** The next hit stops the one before, so only what comes before it is felt. The clip "Switch" has a first click half as strong at 10 ms and its strongest one at 90 ms: with hits every 80 ms the strong one never comes, and the tester felt it "cut". "Gear" is strongest at 490 ms. For a clip that is to be turned or repeated fast, put the attack into the first 30 ms. Of 123 sample clips of Haptics Studio with haptics, 39 reach half of their peak only after 80 ms or more (counted from the waveforms the SDK renders in steps of 10 ms, with emphasis and without trims).

**The Pixel 9's own limit is one hit every 80 ms.** Asked for 64 or 50 ms, it played 17 and 14 to 15 of 20, still 80 ms apart.

**At that limit it chokes after a while.** Turned by hand, with a footstep of 30 ms and hits every 83 to 85 ms, Scroll "works for a while then starts to choke": the motor starts on time at first and then up to 33 ms after the call. The phone needs about 80 ms for each hit, so one slow hit delays the next ones. With a limit of 90 ms it stays steady:

| Limit | Clip | Hits in each turn | A hit every | Latest start of the motor | First hit more than 12 ms late |
| ---: | :--- | :--- | ---: | ---: | :--- |
| 80 ms | Snow step | 34, 49, 50 | 83 to 85 ms | 33 ms | the 17th, 33rd and 39th |
| 80 ms | Kick | 21, 18, 14 | 83 to 87 ms | 11 ms | none |
| 80 ms | Gear | 15 | 88 ms | 23 ms | the 5th |
| 80 ms | Switch | 10 | 87 ms | 18 ms | the 5th |
| 90 ms | Snow step | 48, 19, 18, 17 | 100 to 102 ms | 4 ms | none |
| 90 ms | Kick | 27, 27, 15 | 100 to 101 ms | 8 ms | none |

90 ms becomes 100 because the app sees the finger once per frame of the screen, 16.7 ms. So leave a phone some slack above the shortest time it can play, and try it with long turns and with several clips: Gear was late from the 5th hit, the footstep only from the 17th. Gear and Switch were not turned at 90 ms.

**Envelopes do not have the problem.** On the Pixel 10, envelopes at exact strength were felt at every rate down to 50 ms. In the app, turned by hand, 20 hits in a row came 43 to 130 ms apart, each sent whole and stopped by the next, and turning "slow to fast" was felt to "work well". With Android 17 the tester confirmed every hit. The Pixel 9 has no envelopes.

**Not the cause, each tested alone:** the stop before each hit, and the 0 in silences.

## Android: Envelopes Have Two Scales (#148)

Android 16 has two builders, and they do not mean the same by "strength":

- `BasicEnvelopeBuilder` takes a *felt* intensity and a sharpness. The system turns the intensity into an amplitude on a decibel scale.
- `WaveformEnvelopeBuilder` takes the amplitude and the frequency in Hz, and converts nothing.

A designed clip holds amplitudes. Sent to the first builder, its middle strengths almost vanish (Pixel 10, from `dumpsys vibrator_manager`):

| Clip and way | Peak sent | Peak played |
| :--- | ---: | ---: |
| Rain, waveform with emphasis | 0.58 | 0.58 |
| Rain, `BasicEnvelopeBuilder` | 0.43 | 0.12 |
| Kick, `BasicEnvelopeBuilder` | 0.85 | 0.54 |
| Rain, `WaveformEnvelopeBuilder` | 0.43 | 0.43 |

**Felt:** with the first builder, the waveform was preferred for Rain because it was stronger. With the second, the envelope was preferred; the waveform was "slightly stronger, but also a bit more crude".

**Exact strength is a share of what the motor can do at that frequency.** Away from its resonance that is little. The Pixel 10 reports (`frequencyProfile`):

| Frequency | Strongest output |
| ---: | ---: |
| 51 Hz | 0.085 g |
| 79 Hz | 0.27 g |
| 96 Hz | 0.52 g |
| 110 Hz | 0.90 g |
| 130 Hz | 1.49 g |
| 164 Hz | 1.06 g |

With Android 17 the same phone reports 1.76 g at 130 Hz, 0.82 g at 110 Hz and 0.11 g at 51 Hz, and it reaches 0.5 g from 94 to 163.5 Hz.

A waveform always plays near the resonance. So a clip of low sharpness and full strength, sent at 51 Hz, comes out at about a seventeenth of its waveform (worked out, not felt). The clips the tester compared had their force at 115 to 140 Hz, where this does not show. The Haptics Studio app uses the range in which the motor reaches 0.5 g, about 95 to 164 Hz.

**Felt, with Android 16:** 95 Hz and 163.5 Hz, just below the highest frequency the phone reports, are both felt well at full strength, but the difference between them is "minor". In a slow sweep, full strength was preferred over a strength corrected to be equal at every frequency, also over a wider range of 78 to 163.5 Hz.

**With Android 16, the Pixel 10 refuses the highest frequency it reports; Android 17 fixed it.** With Android 16 (BD3A.251105.010.E1) that is 163.62167 Hz. An envelope with a point there stays silent as a whole, and the app is not told; the vibrator's log says "Invalid frequency 163.621674". 163.6216 Hz plays (four runs), and so does the lowest, 50 Hz (one run). `BasicEnvelopeBuilder` with a sharpness of 1 fails in the same way (one run). The cause is not known; a rounding error in the driver is likely. With Android 17 (CP3A.261005.005) the same phone reports 163.5 Hz, and that plays, with both builders (four runs and one). With Android 16, 18 of the 132 sample clips of Haptics Studio are silent (#179).

**The Pixel 10 plays shorter points than it reports.** It gives 20 ms as the shortest (`getMinControlPointDurationMillis`), which the documentation calls the minimum allowed. Envelopes with points of 1 to 3 ms were played whole, one of them with 201 points. Whether another phone does that is not known.

**Envelopes play no emphasis.** Of the 132 sample clips of Haptics Studio, 57 lose emphasis as envelopes, and 14 of them more than half of their energy. A sword hit that loses 51 % "feels good" both ways, as an envelope and as a waveform with its emphasis. The next section puts emphasis into the envelope.

## Android: Emphasis Inside an Envelope (#193)

**The hit that was chosen,** on the Pixel 10 with Android 17 (CP3A.261005.005), written into the envelope as points 1 ms apart at its edges:

| Part | Value |
| :--- | :--- |
| Before the hit | 10 ms of silence, also inside a steady vibration |
| Length | 15 ms for the sharpest hit, 20 ms for a middle one, 30 ms for the dullest, in straight lines between them |
| Strength | 0.75 + 0.25 × the designed strength; the softest hit played, designed at 25 %, comes out at 81 % |
| Frequency | falls during the hit from 163 to 129 Hz, from just below the highest one to about the resonance, the same for dull and sharp. On this phone that is 99 to 50 % of the range in which the motor reaches 0.5 g; another phone gets the same shares of its own range. A point at the highest one would silence the whole envelope with Android 16 (#179). |

**How it was chosen.** One tester, six versions in turn, each with its waveform to compare. The clips were rising hits in silence and over a steady vibration of 30 %, dull and sharp hits in turn, and the demos Switch, Button, Kick and Box.

| Tried | Felt |
| :--- | :--- |
| 12 ms at the designed strength | Every hit is felt, but over the vibration "hardly". |
| 12, 20 and 30 ms, strength from 50 to 100 % | 30 ms seemed clearer at first; tried again, 20 ms was better. |
| Dull and sharp by frequency, 20 ms at full strength: 94 and 163 Hz, or 118 and 139 Hz | 94 and 163 Hz are the "strongest, clearest", although the phone reports less force there than near 130 Hz. |
| Around the hit: vibration lowered from 30 to 12 %, before and after; or 10 or 20 ms of silence before it | 10 ms of silence was chosen. |
| 129, 150 or 163 Hz, or a fall from 163 to 129 Hz | The fall was chosen. |
| Strength from 50, 65 or 75 % to 100 % | From 50 %, the soft hits are too weak; from 75 % "is good". |
| Dull and sharp by where the fall starts or ends, four ways | No verdict; length was chosen instead. |
| Dull and sharp by length: 30, 20 and 15 ms | "Differences are subtle, but good." |

**Why a hit starts above the resonance.** At the resonance the motor is strongest, but likely takes longest to rise and fall. At 129 Hz, 20 ms are two and a half swings of the motor, at 163 Hz more than three. This is the tester's reasoning; the movement of the phone was not measured.

**The waveform still feels better,** beside the first version and beside the chosen one, and the tester does not expect an envelope to beat it. On paper, nearly all hits of the envelopes are as strong or stronger. The likely reason, from the tester's experience: for a waveform the phone drives the motor harder than its lasting maximum for a moment (overdrive), so that a hit rises fast. An envelope asks for a strength and a frequency and does not get that. The drive of the motor was not measured.

**Read from the phone:** `dumpsys vibrator_manager` shows these envelopes played to their end, each hit with the strength, length and frequencies above.

**How far it reaches:** one phone and one tester. They were not played on a phone with Android 16.

## Android: Silence That Hums (#147)

In these tests the Haptics SDK wrote silence as 1 of 255. On a Pixel 9 the motor hums at 1. With 0 it is still, but a 0 switches the motor off, and then the 65 ms from above apply to the next hit.

- Two hits of 20 ms inside one waveform, 10 to 50 ms apart, on the Pixel 9: with 0 between them they are felt as two, but the second starts about 87 ms after the first, whatever the gap. With 1 between them they come on time and are felt as "one long squishy hit".
- With 0 in every silence of 15 ms or more, the second click of a clip with a 20 ms silence was "really weak".
- With 0 only in silences of 80 ms or more, both clicks were strong and nothing hummed after them.

So 80 ms, about the time the motor needs to be ready again (77 ms at most in these runs), is the limit between the two. On the Pixel 9 it was right for a clip with 20 ms of silence. No clip had a silence between 20 and 270 ms before a hit, so the limit itself is worked out, not felt. The Haptics SDK follows it: it writes 0 in silences of 80 ms or more, and 1 in shorter ones ([haptics-sdk#50](https://github.com/basslet/haptics-sdk/issues/50)). With that, the hum was gone on the Pixel 9: in One-shot with Three clicks and Kick, in Loop with Rowing and Switch.

## What Was Suspected and Is Not So

| Suspected | What showed otherwise |
| :--- | :--- |
| iPhone: the stop before a start cuts the haptics off | The motor alone, with the stop, keeps up at every rate. |
| iPhone: a start fails and the haptic engines are made anew | The log of fast turning holds no failed start. |
| iPhone: a sound player that never stops is the fix | With 21 ms blocks it still gallops; with 5 ms blocks the stop does no harm. |
| Android: the 0 in silences made fast hits disappear | The same hits disappear with the steps from before that rule. |
| Android: points closer than 20 ms are not played | They are. |
| Android: 15 ms is the right limit for switching off | The next hit is weak; 80 ms works. |
| It used to work on the Pixel 10 | The older build on the same phone loses the same hits. |

## Does Anything Stream?

The Haptics SDK can render haptics as a stream of samples, as headsets take it. The phone apps do not stream:

- **iOS:** the haptic engine runs all the time, and each hit is a pattern that starts in it. That does the same as putting a hit into a running stream.
- **Android:** each hit is one call, and it replaces the vibration before it. Sound files can carry haptic channels, but the constant for such a channel in an `AudioTrack` is not in the public API (checked in the Android 16 SDK). It was not tried.

## How to Measure

- **Fire hits by a timer**, not by a thumb, and change one thing at a time. The numbers here were measured with test screens in debug builds of the companion apps, which are no longer part of them.
- **Android:** `adb shell dumpsys vibrator_manager` lists the latest vibrations with the strengths that were played; `adb logcat` has the times of the motor's start and end, and on a Pixel a line of its driver when the motor is free again.
- **iPhone, sound:** record the main mixer to a file and count the time between the hits in it.
- **iPhone, haptics:** only the hand tells. The system reports no played haptics.
- **Read the log before believing an answer.** More than once another clip or way had been played than was asked for.
