/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import io.github.basslet.hapticssdk.HapticsSdk
import io.github.basslet.hapticsstudio.model.AndroidPwle
import io.github.basslet.hapticsstudio.model.AndroidWaveform
import io.github.basslet.hapticsstudio.units.Column
import io.github.basslet.hapticsstudio.units.Phone
import io.github.basslet.hapticsstudio.units.Point
import io.github.basslet.hapticsstudio.units.Shape
import io.github.basslet.hapticsstudio.units.Simpler
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemMotorTest {
  private val calls = mutableListOf<String>()

  /** What the fake SDK renders, and what was asked of it. */
  private var steps: AndroidWaveform? = wave()
  private var points: AndroidPwle? = null
  private val rendered = mutableListOf<String>()

  private fun wave() = AndroidWaveform(intArrayOf(3, 90), longArrayOf(10, 10))

  private fun render(haptic: String, target: String): String? {
    rendered.add(target)
    return if (target == "waveform") {
      steps?.let {
        JSONObject()
            .put("amplitudes", JSONArray(it.amplitudes.toList()))
            .put("timings", JSONArray(it.timings.toList()))
            .toString()
      }
    } else {
      points?.let { of ->
        val all =
            List(of.size) {
              JSONObject()
                  .put("amplitude", of.amplitudes[it].toDouble())
                  .put("frequency", of.frequencies[it].toDouble())
                  .put("duration_ms", of.durationsMs[it])
            }
        JSONObject().put("control_points", JSONArray(all)).toString()
      }
    }
  }

  private fun SystemMotor.voice(
      waveform: AndroidWaveform?,
      envelope: AndroidPwle?,
      lengthMs: Int,
  ): MotorVoice? {
    steps = waveform
    points = envelope
    return prepare(shape(lengthMs), envelopeAllowed = true)
  }

  private fun shape(lengthMs: Int) =
      Shape(lengthMs, listOf(Point(0.0, 1.0), Point(lengthMs.toDouble(), 1.0)), emptyList(), emptyList())

  private fun motor(
      vibrator: Boolean,
      amplitudeControl: Boolean,
      limits: EnvelopeLimits? = null,
      render: (String, String) -> String? = ::render,
  ) =
      SystemMotor(
          vibrator,
          amplitudeControl,
          { w, repeat ->
            calls.add("${w.amplitudes.toList()} ${w.timings.toList()} repeat $repeat")
          },
          { calls.add("cancel") },
          limits,
          { envelope, repeats ->
            val points = envelope.points.map { "${it.amplitude}@${it.durationMs}" }
            calls.add("envelope $points repeats $repeats")
          },
          render,
      )

  private val envelope = pwle(Triple(0f, 0.5f, 0), Triple(1f, 0.5f, 10), Triple(0f, 0.5f, 10))
  private val limits = EnvelopeLimits(1000, 50f..150f)

  @Test
  fun playsRepeatsWithTheWaveformsIndexAndCancels() {
    val voice = motor(vibrator = true, amplitudeControl = true).voice(wave(), envelope, 20)!!
    voice.play(repeats = false)
    voice.play(repeats = true)
    voice.stop()
    assertEquals(
        listOf("[3, 90] [10, 10] repeat -1", "[3, 90] [10, 10] repeat 0", "cancel"), calls)
  }

  /** Once, nothing follows the last hit; repeated, the silence belongs to the clip. */
  @Test
  fun onlyALoopPlaysTheSilenceAtTheEnd() {
    val hit = AndroidWaveform(intArrayOf(90, 0), longArrayOf(10, 90))
    val fading = pwle(Triple(1f, 0.5f, 10), Triple(0.0002f, 0.5f, 10), Triple(0f, 0.5f, 80))
    for (given in listOf(null, limits)) {
      val voice =
          motor(vibrator = true, amplitudeControl = true, given).voice(hit, fading, 100)!!
      voice.play(repeats = false)
      voice.play(repeats = true)
    }
    assertEquals(
        listOf(
            "[90] [10] repeat -1",
            "[90, 0] [10, 90] repeat 0",
            "envelope [1.0@10, 0.0@10] repeats false",
            "envelope [1.0@10, 0.0@10, 0.0@80] repeats true",
        ),
        calls)
  }

  /** The system takes no empty waveform, and one that is never felt would only hum in Loop. */
  @Test
  fun aClipThatIsNeverFeltPlaysNothing() {
    val silent = AndroidWaveform(intArrayOf(1), longArrayOf(10))
    val voice = motor(vibrator = true, amplitudeControl = true).voice(silent, null, 10)!!
    voice.play(repeats = false)
    voice.play(repeats = true)
    assertEquals(emptyList<String>(), calls)
  }

  @Test
  fun aCutHitPlaysTheStartOfItsWaveform() {
    val hit = AndroidWaveform(intArrayOf(200, 90, 40), longArrayOf(20, 40, 50))
    val voice = motor(vibrator = true, amplitudeControl = true).voice(hit, null, 110)!!
    voice.play(repeats = false, firstMs = 35)
    voice.play(repeats = false, firstMs = 500)
    assertEquals(
        listOf("[200, 90] [20, 15] repeat -1", "[200, 90, 40] [20, 40, 50] repeat -1"), calls)
  }

  /** A clip whose force comes late would fall silent in a fast turn, with its sound going on. */
  @Test
  fun aCutThatWouldLoseTheForcePlaysTheHitWhole() {
    val motor = motor(vibrator = true, amplitudeControl = true)
    for (start in listOf(1, 99)) {
      val late = AndroidWaveform(intArrayOf(start, 200), longArrayOf(40, 20))
      motor.voice(late, null, 60)!!.play(repeats = false, firstMs = 30)
    }
    val half = AndroidWaveform(intArrayOf(100, 200), longArrayOf(40, 20))
    motor.voice(half, null, 60)!!.play(repeats = false, firstMs = 30)
    assertEquals(
        listOf(
            "[1, 200] [40, 20] repeat -1",
            "[99, 200] [40, 20] repeat -1",
            "[100] [30] repeat -1",
        ),
        calls)
  }

  /** An envelope needs no time between two hits. */
  @Test
  fun anEnvelopeIsNeverCut() {
    motor(vibrator = true, amplitudeControl = true, limits)
        .voice(wave(), envelope, 20)!!
        .play(repeats = false, firstMs = 5)
    assertEquals(listOf("envelope [1.0@10, 0.0@10] repeats false"), calls)
  }

  @Test
  fun noVibratorIsNoError() {
    val motor = motor(vibrator = false, amplitudeControl = false)
    assertFalse(motor.isAvailable)
    assertNull(motor.voice(wave(), null, 20))
  }

  @Test
  fun noAmplitudeControlTurnsTheMotorOnAndOff() {
    motor(vibrator = true, amplitudeControl = false).voice(wave(), null, 20)!!.play(repeats = false)
    assertEquals(listOf("[0, 255] [10, 10] repeat -1"), calls)
  }

  @Test
  fun aPhoneWithEnvelopesPlaysTheEnvelopeAndRepeatsIt() {
    val motor = motor(vibrator = true, amplitudeControl = true, limits)
    assertTrue(motor.hasFrequency)
    val voice = motor.voice(wave(), envelope, 20)!!
    assertTrue(voice.isEnvelope)
    voice.play(repeats = false)
    voice.play(repeats = true)
    voice.stop()
    assertEquals(
        listOf(
            "envelope [1.0@10, 0.0@10] repeats false",
            "envelope [1.0@10, 0.0@10] repeats true",
            "cancel",
        ),
        calls)
  }

  @Test
  fun aClipThatDoesNotFitOrHasNoEnvelopePlaysItsWaveform() {
    val motor = motor(vibrator = true, amplitudeControl = true, limits)
    // More points than the clip has milliseconds, and no envelope at all.
    for (given in listOf(pwle(*Array(21) { Triple(1f, 0.5f, 0) }), null)) {
      val voice = motor.voice(wave(), given, 20)!!
      assertFalse(voice.isEnvelope)
      voice.play(repeats = false)
    }
    assertEquals(List(2) { "[3, 90] [10, 10] repeat -1" }, calls)
  }

  /** Reading 360,000 points took seconds. This text cannot be read, so doing that would throw. */
  @Test
  fun anEnvelopeOfFarTooManyPointsIsNotRead() {
    val motor =
        motor(vibrator = true, amplitudeControl = true, limits) { haptic, target ->
          if (target == "envelope") "{".repeat(MAX_STEPS + 3) else render(haptic, target)
        }
    motor.prepare(shape(20), envelopeAllowed = true)!!.play(repeats = false)
    assertEquals(listOf("[3, 90] [10, 10] repeat -1"), calls)
  }

  @Test
  fun aPhoneWithoutEnvelopesPlaysTheWaveform() {
    val motor = motor(vibrator = true, amplitudeControl = true)
    assertFalse(motor.hasFrequency)
    motor.voice(wave(), envelope, 20)!!.play(repeats = false)
    assertEquals(listOf("[3, 90] [10, 10] repeat -1"), calls)
  }

  @Test
  fun onlyWhatIsPlayedIsRendered() {
    val motor = motor(vibrator = true, amplitudeControl = true, limits)
    motor.voice(wave(), envelope, 20)
    assertEquals(listOf("envelope"), rendered)
    rendered.clear()
    motor.voice(wave(), null, 20)
    assertEquals(listOf("envelope", "waveform"), rendered)
    rendered.clear()
    motor.prepare(shape(20), envelopeAllowed = false)
    assertEquals(listOf("waveform"), rendered)
  }

  /** After a motor that was off, the next hit is weak, so a short silence is 1 of 255. */
  @Test
  fun onOffKeepsTheMotorOnInAShortSilence() {
    val points = listOf(0 to 1, 200 to 1, 200 to 0, 250 to 0, 250 to 1, 450 to 1)
    val clip =
        Shape(450, points.map { Point(it.first.toDouble(), it.second.toDouble()) }, emptyList(), emptyList())
    val simpler = Simpler.shape(clip, Simpler.preset(Phone.OLD, Column.WAVEFORM))
    for (control in listOf(true, false)) {
      motor(vibrator = true, amplitudeControl = control, render = HapticsSdk::render)
          .prepare(simpler, envelopeAllowed = false)!!
          .play(repeats = false)
    }
    assertEquals(listOf(1, 0).map { "[255, $it, 255] [210, 40, 200] repeat -1" }, calls)
  }

  @Test
  fun aClipTheSdkDoesNotRenderPlaysNothing() {
    for (limits in listOf(limits, null)) {
      val motor = motor(vibrator = true, amplitudeControl = true, limits) { _, _ -> null }
      assertNull(motor.prepare(shape(20), envelopeAllowed = true))
    }
  }

  @Test
  fun theSdkRendersTheShape() {
    motor(vibrator = true, amplitudeControl = true, render = HapticsSdk::render)
        .prepare(shape(20), envelopeAllowed = true)!!
        .play(repeats = false)
    assertEquals(listOf("[255] [20] repeat -1"), calls)
  }
}
