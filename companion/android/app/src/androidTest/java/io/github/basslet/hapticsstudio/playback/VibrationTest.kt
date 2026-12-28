/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import android.os.Build
import android.os.VibrationEffect
import android.os.VibratorManager
import android.util.Log
import androidx.lifecycle.Lifecycle
import io.github.basslet.hapticsstudio.units.Command
import io.github.basslet.hapticsstudio.units.Constants
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.PlayEvent
import io.github.basslet.hapticsstudio.units.PlayLogic
import io.github.basslet.hapticsstudio.units.Point
import io.github.basslet.hapticsstudio.units.Shape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The app's vibrations as `dumpsys vibrator_manager` lists them, with the real motor and sound. */
class VibrationTest {
  private val library = ClipLibrary(Device.context.assets)
  private val rain = library.demos.first { it.id == "rain" }

  /**
   * The lines of the app's vibrations that are over, one per vibration. Their layout differs
   * between Android versions; the status and the played steps are in each.
   *
   * The system keeps every step of the large waveforms of the tests below, megabytes that grow with
   * each run. Their lines are dropped first, or one reading takes seconds.
   */
  private fun over(): List<String> =
      Device.shell("dumpsys vibrator_manager")
          .lineSequence()
          .filter { it.length < LONGEST_LINE }
          .map { it.trim() }
          .filter {
            Device.context.packageName in it &&
                ("start:" in it || "startTime:" in it) &&
                Regex("finished|cancelled|ignored", RegexOption.IGNORE_CASE).containsMatchIn(it)
          }
          .distinct()
          .toList()

  /** Runs one mode on a demo, Rain of four seconds by default, and returns what the system lists. */
  private fun play(
      mode: Mode,
      expected: Int,
      clip: PlayableClip = rain,
      act: (send: (PlayEvent) -> Unit) -> Unit,
  ): List<String> {
    var lines = emptyList<String>()
    Device.inForeground {
      val before = over().toSet()
      val sound = SystemSound(Device.context)
      val player = Device.onMain { Player(SystemMotor(Device.context), sound) }
      val logic = PlayLogic(mode, clip.shape.lengthMs) { player.minHitGapMs }
      var started = false
      var ended = false
      val send = { event: PlayEvent ->
        val command =
            Device.onMain {
              started = false
              logic.on(event, System.currentTimeMillis())?.also {
                player.perform(it, repeats = mode == Mode.LOOP, hapticsCutMs = logic.hapticsCutMs)
              }
            }
        // A finger that lifts while the sound still loads starts nothing.
        if (command == Command.START) Device.until("the start") { started }
      }
      Device.onMain {
        player.onStarted = { started = true }
        player.onEnded = {
          ended = true
          logic.on(PlayEvent.Ended, System.currentTimeMillis())
        }
        player.open(clip)
      }
      try {
        act(send)
        if (mode == Mode.ONESHOT) Device.until("ended", 8000) { ended }
        Device.until("$expected vibrations", 20_000) { (over().toSet() - before).size >= expected }
        lines = (over() - before)
      } finally {
        Device.onMain { player.close() }
        sound.close()
      }
    }
    lines.forEach { Log.i(TAG, "$mode: $it") }
    assertEquals(lines.joinToString("\n"), expected, lines.size)
    return lines
  }

  private fun String.has(word: String) = contains(word, ignoreCase = true)

  @Test
  fun oneShotPlaysToItsEnd() {
    val line =
        play(Mode.ONESHOT, 1) { send ->
              send(PlayEvent.Press())
              send(PlayEvent.Release())
            }
            .single()
    assertTrue(line, line.has("finished"))
  }

  /** Sets a system setting, and returns what puts it back. */
  private fun set(name: String, value: String): () -> Unit {
    val before = Device.shell("settings get system $name").trim()
    Device.shell("settings put system $name $value")
    return {
      Device.shell(
          if (before == "null") "settings delete system $name"
          else "settings put system $name $before")
    }
  }

  @Test
  fun aShortClipIsFeltWithTouchFeedbackOff() {
    val restore =
        listOf(set("haptic_feedback_enabled", "0"), set("haptic_feedback_intensity", "0"))
    try {
      Thread.sleep(1000)
      val kick = library.demos.first { it.id == "kick" }
      val line =
          play(Mode.ONESHOT, 1, kick) { send ->
                send(PlayEvent.Press())
                send(PlayEvent.Release())
              }
              .single()
      assertTrue(line, line.has("finished"))
    } finally {
      restore.asReversed().forEach { it() }
    }
  }

  @Test
  fun holdIsCancelledByTheRelease() {
    val line =
        play(Mode.HOLD, 1) { send ->
              send(PlayEvent.Press())
              Thread.sleep(600)
              send(PlayEvent.Release())
            }
            .single()
    assertTrue(line, line.has("cancelled"))
  }

  @Test
  fun loopIsRepeatedByTheSystemUntilTheRelease() {
    val line =
        play(Mode.LOOP, 1) { send ->
              send(PlayEvent.Press())
              // Longer than the clip: it is still the one vibration.
              Thread.sleep(rain.shape.lengthMs + 1000L)
              send(PlayEvent.Release())
            }
            .single()
    assertTrue(line, line.has("cancelled"))
    assertTrue(line, line.has("repeat=0"))
  }

  /** Each hit cuts the one before, and a close hit of a waveform arrives with its first steps only. */
  @Test
  fun inScrollEachHitCutsTheOneBefore() {
    val lines =
        play(Mode.SCROLL, 3) { send ->
          send(PlayEvent.Press())
          // The first waits for its sound. The last comes 300 ms after the second, so it is cut: any
          // closer, and Rain, which starts softly, would play whole.
          repeat(3) {
            send(PlayEvent.Turn(30.0))
            Thread.sleep(300)
          }
          send(PlayEvent.Release())
        }
    val whole = lines.maxBy { it.length }
    assertTrue(whole, whole.has("cancelled"))
    val cut = lines.minBy { it.length }
    assertEquals(cut, !SystemMotor(Device.context).hasFrequency, cut.length < whole.length / 2)
  }

  @Test
  fun inTheBackgroundNothingCrashes() {
    Device.inForeground { activity ->
      val sound = SystemSound(Device.context)
      val player = Device.onMain { Player(SystemMotor(Device.context), sound) }
      var ended = false
      val kick = library.demos.first { it.id == "kick" }
      Device.onMain {
        player.onEnded = { ended = true }
        player.open(kick)
      }
      try {
        activity.moveToState(Lifecycle.State.CREATED)
        Device.shell("input keyevent KEYCODE_HOME")
        Device.onMain { player.perform(Command.START, repeats = false) }
        Device.until("ended") { ended }
      } finally {
        Device.onMain { player.close() }
        sound.close()
      }
    }
  }

  /** A short clip of the lessons, without emphasis. */
  private val high = library.lessons.first { it.id == "high" }

  /** The app's motor on a phone that plays envelopes. The app has to find out the same. */
  private fun envelopeMotor(): SystemMotor {
    assumeTrue(
        Build.VERSION.SDK_INT >= 36 &&
            vibrator.areEnvelopeEffectsSupported() &&
            (vibrator.frequencyProfile?.maxOutputAccelerationGs ?: 0f) >= Constants.sharpnessRangeG)
    return SystemMotor(Device.context).also { assertTrue("no envelopes", it.hasFrequency) }
  }

  private fun envelope(mode: Mode, holdMs: Long): String {
    envelopeMotor()
    return play(mode, 1, high) { send ->
          send(PlayEvent.Press())
          Thread.sleep(holdMs)
          send(PlayEvent.Release())
        }
        .single()
  }

  @Test
  fun anEnvelopeIsPlayedToItsEndWhereThePhoneTakesOne() {
    val line = envelope(Mode.ONESHOT, 0)
    assertTrue(line, line.has("pwle"))
    // As strong as the clip's strongest point: a silent envelope is listed too.
    val strengths = Regex("(?:amplitude=| to )([0-9.]+) @").findAll(line)
    val strongest = strengths.maxOf { it.groupValues[1].toFloat() }
    val clips = high.shape.amplitude.maxOf { it.value }.toFloat()
    assertEquals(line, clips, strongest, 0.02f)
    assertTrue(line, line.has("finished"))
  }

  @Test
  fun anEnvelopeIsRepeatedByTheSystemUntilTheRelease() {
    // Longer than the clip: it is still the one vibration.
    val line = envelope(Mode.LOOP, high.shape.lengthMs + 1000L)
    assertTrue(line, line.has("pwle"))
    assertTrue(line, line.has("cancelled"))
    assertTrue(line, line.has("repeat=0"))
  }

  /**
   * A made-up envelope of [count] points of [pointMs], played by the app's motor; the first point
   * lasts [firstMs], which tells it from the others.
   */
  private fun prepare(count: Int, pointMs: Long, firstMs: Long = pointMs): MotorVoice {
    val lengthMs = firstMs + (count - 1) * pointMs
    // The silent point at the start only sets the first frequency.
    val points =
        List(count) {
          Point(
              (firstMs + it * pointMs).toDouble(),
              if (it == count - 1) 0.0 else 0.4 + 0.2 * (it % 2))
        }
    val shape = Shape(lengthMs.toInt(), listOf(Point(0.0, 0.0)) + points, emptyList(), emptyList())
    val motor = envelopeMotor()
    val voice = Device.onMain { motor.prepare(shape, envelopeAllowed = true)!! }
    assertTrue("not an envelope", voice.isEnvelope)
    return voice
  }

  /** More points than the system says an envelope holds, which it splits by itself. */
  private fun longEnvelope(repeats: Boolean, holdMs: Long): String {
    var line = ""
    Device.inForeground {
      val voice = prepare(LONG_POINTS, 40)
      val before = over().toSet()
      Device.onMain { voice.play(repeats) }
      Thread.sleep(holdMs)
      if (repeats) Device.onMain { voice.stop() }
      Device.until("the long envelope", 20_000) { (over() - before).isNotEmpty() }
      line = (over() - before).single()
    }
    Log.i(TAG, "long, repeats $repeats: $line")
    // The system lists what it played, with frequencies in Hz, beside what it was given.
    assertEquals(line, LONG_POINTS, Regex(" @ [0-9.]+Hz to ").findAll(line).count())
    return line
  }

  @Test
  fun anEnvelopeOfManyPointsIsPlayedWhole() {
    val line = longEnvelope(repeats = false, LONG_POINTS * 40L)
    assertTrue(line, line.has("finished"))
  }

  @Test
  fun anEnvelopeOfManyPointsIsRepeated() {
    val line = longEnvelope(repeats = true, LONG_POINTS * 40L * 2)
    assertTrue(line, line.has("cancelled"))
    assertTrue(line, line.has("repeat=0"))
  }

  @Test
  fun anEnvelopeOfTheMostStepsArrives() {
    Device.inForeground {
      val voice = prepare(MAX_STEPS, 20, firstMs = 997)
      Device.onMain { voice.play(repeats = false) }
      Thread.sleep(1000)
      val there = listed("duration=997}")
      Device.onMain { voice.stop() }
      assertTrue("the envelope is not listed", there)
    }
  }

  private val vibrator =
      Device.context.getSystemService(VibratorManager::class.java).defaultVibrator

  private fun listed(text: String) = text in Device.shell("dumpsys vibrator_manager")

  /** Whether the system took a waveform of [steps] steps; it drops a too large one silently. */
  private fun arrives(steps: Int): Boolean {
    // A first step of its own length tells this waveform from the others.
    val first = 1000L + steps % 997
    val timings = LongArray(steps) { if (it == 0) first else 10L }
    // Past the app's fitting: this measures the system.
    val effect = VibrationEffect.createWaveform(timings, IntArray(steps) { 50 + it % 2 }, -1)
    Device.onMain { vibrator.vibrate(effect) }
    Thread.sleep(700)
    val there = listed("duration=$first}")
    vibrator.cancel()
    Thread.sleep(300)
    return there
  }

  @Test
  fun oneCallTakesTheMostStepsTheAppGives() {
    Device.inForeground {
      var low = 100
      var high = 60_000
      while (high - low > 500) {
        val middle = (low + high) / 2
        if (arrives(middle)) low = middle else high = middle
      }
      Log.i(TAG, "one call takes about $low steps")
      assertTrue("the limit is $low", low >= MAX_STEPS)
    }
  }

  @Test
  fun aClipOfTenMinutesArrives() {
    Device.inForeground {
      val points = List(60_001) { Point(it * 10.0, (1 + it % 200) / 255.0) }
      val shape = Shape(600_000, points, emptyList(), emptyList())
      val voice =
          Device.onMain { SystemMotor(Device.context).prepare(shape, envelopeAllowed = false)!! }
      Device.onMain { voice.play(repeats = false) }
      Thread.sleep(1000)
      // 10 minutes in MAX_STEPS steps: each is 120 ms.
      val there = listed("duration=120}")
      Device.onMain { voice.stop() }
      assertTrue("the coarser waveform is not listed", there)
    }
  }

  private companion object {
    const val TAG = "VibrationTest"
    const val LONGEST_LINE = 100_000
    const val LONG_POINTS = 40
  }
}
