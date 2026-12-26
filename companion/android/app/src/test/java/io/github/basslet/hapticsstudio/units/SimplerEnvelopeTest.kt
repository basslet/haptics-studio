/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

import io.github.basslet.hapticsstudio.model.AndroidPwle
import io.github.basslet.hapticsstudio.playback.EnvelopeLimits
import io.github.basslet.hapticsstudio.playback.apart
import io.github.basslet.hapticsstudio.playback.fitEnvelope
import io.github.basslet.hapticsstudio.playback.pwle
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Only the Android app has envelopes, so these rules have no shared case. */
class SimplerEnvelopeTest {
  private val envelope = pwle(Triple(0f, 0f, 0), Triple(1f, 1f, 100), Triple(0f, 1f, 100))

  private fun settings(strength: Boolean = false, frequency: Boolean = false, range: IntRange) =
      Settings(Method.ENVELOPE, strength, frequency, false, range)

  private fun written(envelope: AndroidPwle) =
      List(envelope.size) {
        "%.2f %.2f %d"
            .format(Locale.ENGLISH, envelope.amplitudes[it], envelope.frequencies[it], envelope.durationsMs[it])
      }

  @Test
  fun nothingSetChangesNothing() {
    assertEquals(written(envelope), written(Simpler.envelope(envelope, settings(range = 0..100))))
  }

  @Test
  fun aRangeClampsTheFrequencyAndAddsThePointsWhereItIsCrossed() {
    assertEquals(
        listOf("0.00 0.25 0", "0.25 0.25 25", "0.75 0.75 50", "1.00 0.75 25", "0.00 0.75 100"),
        written(Simpler.envelope(envelope, settings(range = 25..75))))
  }

  @Test
  fun aFixedFrequencyIsTheMiddleOfTheRange() {
    assertEquals(
        listOf("0.00 0.50 0", "1.00 0.50 100", "0.00 0.50 100"),
        written(Simpler.envelope(envelope, settings(frequency = true, range = 0..100))))
  }

  @Test
  fun fullOrNothingStepsWhereTheStrengthReachesTwoPercent() {
    assertEquals(
        listOf("0.00 0.00 0", "0.00 0.02 2", "1.00 0.02 0", "1.00 1.00 98", "1.00 1.00 98",
            "0.00 1.00 0", "0.00 1.00 2"),
        written(Simpler.envelope(envelope, settings(strength = true, range = 0..100))))
  }

  /** The added steps stay when the envelope is fitted to a phone: full strength or nothing. */
  @Test
  fun aFixedStrengthStepsUpAlsoAfterFitting() {
    val input = pwle(Triple(0f, 0f, 0), Triple(0f, 0f, 100), Triple(0.04f, 0f, 100),
        Triple(1f, 0f, 100), Triple(0f, 0f, 100))
    val simplified = Simpler.envelope(input, settings(strength = true, range = 0..100))

    val fitted = fitEnvelope(simplified, 400, EnvelopeLimits(16, 20, 1000, 10_000))!!

    assertTrue(apart(simplified, fitted, 400) < 0.1)
    val durations = fitted.points.map { it.durationMs }
    val full = fitted.points.indexOfFirst { it.amplitude == 1f }
    assertEquals(20L, durations[full])
    assertTrue(fitted.points[full - 1].amplitude < 0.05f)
  }

  @Test
  fun aTenMinuteEnvelopeTakesNoNoticeableTime() {
    // Every line crosses both ends of the range, and each crossing is a point to look up.
    val long = pwle(*Array(60_000) { Triple(if (it % 2 == 0) 0f else 1f, (it % 2).toFloat(), 10L) })
    val began = System.nanoTime()
    val out = Simpler.envelope(long, settings(range = 25..75))
    assertEquals(long.durationMs, out.durationMs)
    assertTrue(System.nanoTime() - began < 2_000_000_000)
  }
}
