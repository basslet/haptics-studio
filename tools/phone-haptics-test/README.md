| | |
| :--- | :--- |
| **Haptics Studio** | [Overview](../../README.md) · [Design & Integration](../../docs/design-and-integration/README.md) · [Source Code](../../docs/building.md) · [Architecture](../../docs/architecture.md) |
| **Haptics SDK** | [Overview](https://github.com/basslet/haptics-sdk) · [Getting Started](https://github.com/basslet/haptics-sdk/blob/main/docs/getting-started.md) · [Documentation](https://github.com/basslet/haptics-sdk/blob/main/docs/README.md) |
| **Haptics Studio Examples** | [Overview](https://github.com/basslet/haptics-studio-examples) · [Guidelines](https://github.com/basslet/haptics-studio-examples/blob/main/1%20Design%20Guidelines/README.md) · [Examples](https://github.com/basslet/haptics-studio-examples/blob/main/2%20Design%20Examples/README.md) · [Code](https://github.com/basslet/haptics-studio-examples/blob/main/3%20Integration%20%26%20Code%20Snippets/README.md) · [Knowledge](https://github.com/basslet/haptics-studio-examples/blob/main/4%20Knowledge%20Base/README.md) · [Skills](https://github.com/basslet/haptics-studio-examples/blob/main/5%20Skills/README.md) |
| **General** | [Code of Conduct](../../CODE_OF_CONDUCT.md) · [Contributing](../../CONTRIBUTING.md) · [License](../../LICENSE) · [Security](../../SECURITY.md) |

# Phone Haptics Test

Two small debug apps, for iPhone and Android, to measure what a phone does with fast haptics and
sound, and three scripts to read what they leave behind. This page is written for a developer, or a
developer's coding agent, who starts from nothing.

**They are for** asking one question at a time: are 20 hits still 20 hits when they are 50 ms apart,
does a second click survive a 20 ms silence, does the motor hum in a silence, how strong does a
middle strength come out, do sound and haptics arrive together.

**They are not** a product, a test suite or a benchmark. They are in no build, test run or CI job.
They pair with nothing, load no files and have no design. A number they give holds for the phone,
system version and settings it was taken on.

What one iPhone 15, one Pixel 10 and one Pixel 9 did is written in
[What Phones Do with Fast Haptics and Sound](https://github.com/basslet/haptics-studio/blob/main/docs/design/phone-haptics-findings.md).
Read it before you start: it says what to expect and what has been ruled out.

## What You Need

| For | Needed |
| :--- | :--- |
| iPhone app | A Mac with Xcode (tried with Xcode 27.2), an iPhone with iOS 17 or later in Developer Mode, and your own Apple developer team, with its Apple account signed in under Xcode > Settings > Accounts, or `-allowProvisioningUpdates` fails |
| Android app | JDK 17, the Android SDK with platform 36 and its licences accepted (`sdkmanager --licenses`), or Gradle cannot fetch what is missing; a phone with Android 12 or later and USB debugging on. Envelopes need Android 16 |
| Scripts | Python 3.9 or later, standard library only |

Each platform's commands start in this folder. `<device>`, `<serial>` and `<TEAM_ID>` are yours to fill in.

## Before You Touch a Phone

- Ask its owner before you install or run anything, and do not install over another app. Both apps
  use the identifier `io.github.basslet.phonehapticstest`; check that nothing else on the phone has it,
  and remove the test app when you are done (the commands are under each platform).
- A person has to hold the phone. Only the hand tells what was felt.

## iPhone

```bash
cd ios
# Does it compile? No team needed.
xcodebuild build -project PhoneHapticsTest.xcodeproj -scheme PhoneHapticsTest \
  -destination 'generic/platform=iOS Simulator' -derivedDataPath build
xcodebuild build -project PhoneHapticsTest.xcodeproj -scheme PhoneHapticsTest \
  -destination 'generic/platform=iOS' -derivedDataPath build CODE_SIGNING_ALLOWED=NO

# For a phone, signed with your team, which is given here and never written into the project.
xcrun devicectl list devices
# Is something with this identifier on the phone already?
xcrun devicectl device info apps --device '<device>' --bundle-id io.github.basslet.phonehapticstest
xcodebuild build -project PhoneHapticsTest.xcodeproj -scheme PhoneHapticsTest \
  -destination 'platform=iOS,name=<device>' -derivedDataPath build \
  -allowProvisioningUpdates DEVELOPMENT_TEAM=<TEAM_ID>
xcrun devicectl device install app --device '<device>' \
  build/Build/Products/Debug-iphoneos/PhoneHapticsTest.app

# Start it and keep the log. The phone has to be unlocked.
xcrun devicectl device process launch --console --terminate-existing --device '<device>' \
  --environment-variables '{"OS_ACTIVITY_DT_MODE": "enable"}' \
  io.github.basslet.phonehapticstest 2>&1 | tee -a iphone.log

# When you are done, after the recordings are copied:
xcrun devicectl device uninstall app --device '<device>' io.github.basslet.phonehapticstest
```

If your team cannot register the identifier, add `PRODUCT_BUNDLE_IDENTIFIER=<your identifier>` to the
build and use it in the other commands. The simulator has no motor: it shows the screen and nothing
else worth measuring.

The recordings are in the app's Documents folder:

```bash
xcrun devicectl device copy from --device '<device>' \
  --domain-type appDataContainer --domain-identifier io.github.basslet.phonehapticstest \
  --source Documents --destination rec
```

### Controls

| Control | What it does | Question it answers |
| :--- | :--- | :--- |
| Clip | The pattern that all buttons play | |
| Stop | Ends the run | |
| Stop before each start | Stops the player that started last before starting the next | Does the stop cut haptics off? |
| Players in turn | 1 to 3 haptic players of the same pattern | Does a fresh player do better than the one that just played? |
| 20 hits, motor alone | 20 starts by a timer, 200 to 50 ms apart | Is Core Haptics the limit? |
| Sound: Stopped, started | The sound's player is stopped and started for each hit | What a simple app does |
| Sound: Never stopped, next block | The player runs; each hit is scheduled "as soon as possible" and cuts off the one before | Does stopping the player cost the hits? |
| Sound: Never stopped, exact time | The same, at a time one block and 5 ms ahead. Expected to fail with the 21 ms block: one block of lead is too short, and hits are lost or come weak. It is here to show that | Can hits be placed exactly? |
| Block of sound | Asks for 21 ms or 5 ms (`setPreferredIOBufferDuration`) | How much does the block decide? |
| 20 hits with sound | One run of the way and block above. Motor and sound, recorded | |
| All ways and blocks | 18 runs one after the other, at 100, 64 and 50 ms | The whole table at once |
| One hit a second | The sound is placed two blocks and 5 ms ahead, so that it is on time with either block. The motor starts at once, when the sound starts, or after `outputLatency` too | Which feels in step with the sound? |
| Read the audio values | Shows and logs `outputLatency`, `ioBufferDuration`, sample rate and route | What did the system really give? |

### Reading the Log and the Recordings

Each run logs one line with what is played and the audio values, then per hit
`hit 3 0.4 ms late, called for 12.3 ms`: how late the timer was and how long the call took. Wait for
`all runs done` (and `recorded <name>` for each file) before you copy. A run in which motor or sound
do not start ends, and the screen says `Failed, see the log`; in the simulator every run does.

```bash
python3 ../scripts/onsets.py $(find rec -name '*.wav')
```

The recording is the app's own mix, tapped at the engine's main mixer: it shows when the app's sound
was played, not what left the loudspeaker, and nothing about the motor.

| Result | Good | Bad |
| :--- | :--- | :--- |
| Log | under 2 ms late, a call of a few ms | calls of 10 ms and more: the hits wait for the sound |
| 20 hits 100 ms apart | 20 hits, gaps of 99 to 101 | gaps that swing, such as 85 and 107: hits land on the edges of the blocks |
| 20 hits 50 ms apart | 20 hits | 1 hit: each start removed the one before |
| Peak | about 0.75 | far lower: the hits lost their attack |
| `ioBufferDuration` | about what was asked | another length: the run did not test what you think |

## Android

```bash
cd android
export JAVA_HOME='<path to JDK 17>' ANDROID_HOME='<path to the Android SDK>'
./gradlew assembleDebug

adb devices
# Prints a line if an app with this identifier is on the phone already.
adb -s <serial> shell pm list packages io.github.basslet.phonehapticstest
adb -s <serial> install build/outputs/apk/debug/PhoneHapticsTest-debug.apk
adb -s <serial> shell am start -n io.github.basslet.phonehapticstest/.MainActivity

# In a second terminal, in the same folder, for as long as you press buttons:
# `Vibrator` is the motor's driver. Nothing else of the phone's log is saved.
adb -s <serial> logcat -v time -T 1 -s HapticTest Vibrator | tee -a ../run.log
# After EACH run, with a new file name:
mkdir -p ../dumps
adb -s <serial> shell dumpsys vibrator_manager > ../dumps/run-1.txt

# When you are done:
adb -s <serial> uninstall io.github.basslet.phonehapticstest
```

Android 16 keeps only the last 20 vibrations one by one, so a dump that is taken later has lost the
run.

### Controls

| Control | What it does | Question it answers |
| :--- | :--- | :--- |
| Clip | The pattern that Once, Loop and the hits play | |
| Way: Waveform, 0 in long silences | Silence as 0 (motor off) where it lasts as long as chosen below, else 1 of 255. The Haptics SDK writes it so, from 80 ms on | From which length on can the motor be switched off? |
| Way: Waveform, 1 in every silence | Silence as the weakest strength, however long | Does the phone hum at 1? |
| Way: Waveform, strong part only | Motor off after the last step of a fifth of the strongest, or more | Is a fast hit lost because the motor is busy with a weak tail? |
| Way: BasicEnvelopeBuilder | An envelope of felt intensity and sharpness (Android 16) | How does this builder scale a strength? |
| Way: WaveformEnvelopeBuilder | An envelope of amplitude and frequency (Android 16) | The same, with nothing converted |
| 0 from a silence of | The length for the first way | |
| Sharpness of an envelope | 0 is the lowest usable frequency of the phone, 1 the highest | How weak does the same strength get away from the resonance? |
| Cancel before each hit | `cancel()` before each of the 20 | Does it matter who ends the vibration before? |
| With sound | A click from an `AudioTrack` with each start | Do they arrive together? |
| Once, Loop, Stop | The clip once, repeated by the system, or stopped | |
| 20 hits | 20 starts by a timer, 200 to 50 ms apart | From which distance on are hits lost? |
| Two hits, motor off / 1 of 255 | Two full hits of 20 ms in one waveform, with 10 to 100 ms between them | Are they felt as two, does the second come on time, and from which silence on is it as strong as the first? |
| Read its values | Amplitude control, envelope support and limits, resonance, primitives, API level | What does this phone say it can do? |

Envelope ways log `this phone cannot play ...` before Android 16 and on phones without envelopes.

### Reading the Log and the Dumps

```bash
python3 ../scripts/timeline.py ../run.log ../dumps/    # asked and played, in the order of time
python3 ../scripts/hits.py ../run.log ../dumps/        # per run of 20 hits
```

`--after "MM-DD HH:MM:SS"` leaves out what came before, `--package` and `--tag` read another app.
The log has, for each start, what was asked and the effect that was sent (`sent:`). The dump has
what the system made of it (`played:`) and when the motor ran. The scripts read the dumps of Android
16 and 17; another version may write them differently. They stop with a message where a dump has no
entry for what the log holds.

#### How Long the Motor Is Busy

Two lines of the motor's driver, log tag `Vibrator`, tell it:

| Line | Says |
| :--- | :--- |
| `Took N ms to wait for the actuator activation.` | The motor was running and is now told to stop |
| `waitForComplete: Vibrator is already off` | The motor reports that it stands still |

The time from the first to the second is how long the motor stays busy after the stop, whether the
next hit cut a vibration off or it came to its end. `hits.py` prints it per run as
`motor busy after a stop ms least/median/most`. On the measured Pixels it was mostly 62 to 70 ms after
a waveform (up to 77) and about 20 ms after an envelope of `WaveformEnvelopeBuilder`. Single values were
lower, and so was a whole run of a 30 ms waveform 100 ms apart (12 to 26 ms): read the figure of
your own run. A vibration that ends without the first line is not counted. The lines are those of the
Pixels'
[vibrator driver](https://android.googlesource.com/platform/hardware/google/pixel/+/refs/heads/android15-release/vibrator/cs40l26/Vibrator.cpp),
read in its Android 15 source; another phone may write none.

| Result | Good | Bad |
| :--- | :--- | :--- |
| Hits in the record | 20 of 20, none never started | some never started: the system dropped them |
| Start after request | a few ms | tens of ms |
| Status | `finished`, or `cancelled_by_user` and `cancelled_superseded` where the next hit ends the one before | `ignored_...`: the system refused, and the word says why |
| `played:` | the strengths that were sent | lower strengths: a builder or a setting scaled them |
| The hand | all 20 | fewer, although the record shows all of them: the motor was still busy |

## A Working Method

1. Change one thing at a time.
2. Run a control in the same session: something that is known to work, or to fail, on this phone.
3. Read in the log what was really played before you believe what was felt. A wrong button is easy to press.
4. Ask the person one question at a time ("how many did you feel?", "were the two equally strong?"),
   and do not say what you expect.
5. Write down the phone, the system version, the vibration settings and the output (speaker, cable,
   Bluetooth) with every result.
6. Say for each result whether it was felt or measured.

## Known Traps

- The call returns on time also when nothing is felt.
- After a waveform the motor of the measured Pixels stays busy, for about 65 ms if it was cut off and
  80 to 95 ms if it ended by itself. A hit sent in that time starts on time in the record, late on
  the motor, and loses its attack.
- Android's media vibration setting applies to these vibrations. Android 12 treats a short one as
  touch feedback, so the touch setting can silence it.
- `WaveformEnvelopeBuilder` takes a share of what the motor can do at that frequency. One Pixel 10
  reports 1.49 g near 130 Hz and 0.085 g at 51 Hz: full strength there is barely felt.
- With Android 16 the Pixel 10 refuses the highest frequency it reports, 163.62167 Hz, and an envelope with a point
  there stays silent as a whole. That is sharpness 1 in this app, for both envelope ways, so that the
  case can be tried; 0.5 plays. Android 17 fixed it.
- A phone without amplitude control plays every strength but 0 at full. The app then sends full or
  nothing, and the Android sound stays as designed.
- The system may give another block of sound than the one asked for. Read it in the log.
- With `xcrun devicectl ... process launch`, arguments for the app go after `--`, or devicectl takes
  them for its own.
- A recording that is copied while its run goes on is cut off.
- Leaving the app ends the run.

## Code

| Folder | Holds |
| :--- | :--- |
| `ios/PhoneHapticsTest/` | `Clips`, `Motor` (Core Haptics), `Speaker` (sound and recording), `Bench` (the runs), and the screen |
| `android/src/main/java/` | `Clips`, `Effects` (the five ways), `Sound`, `Bench` (the runs), `MainActivity` (the screen) |
| `scripts/` | `timeline.py`, `hits.py`, `onsets.py`, and `vibrator_log.py`, which the first two share |

The clips are written twice, in `ios/PhoneHapticsTest/Clips.swift` and in
`android/src/main/java/io/github/basslet/phonehapticstest/Clips.kt`: change both together. The
folder needs nothing outside itself.
