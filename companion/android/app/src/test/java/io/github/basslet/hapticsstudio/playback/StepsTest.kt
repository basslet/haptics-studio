/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import io.github.basslet.hapticsstudio.model.AndroidWaveform
import io.github.basslet.hapticsstudio.units.Constants
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StepsTest {
  private fun wave(vararg steps: Pair<Int, Long>) =
      AndroidWaveform(
          IntArray(steps.size) { steps[it].first }, LongArray(steps.size) { steps[it].second })

  private fun assertWave(expected: AndroidWaveform, actual: AndroidWaveform) {
    assertArrayEquals(expected.amplitudes, actual.amplitudes)
    assertArrayEquals(expected.timings, actual.timings)
  }

  @Test
  fun equalNeighboursAreOneStep() {
    val input = wave(5 to 10, 5 to 10, 0 to 0, 5 to 10, 9 to 10)
    assertWave(wave(5 to 30, 9 to 10), fitted(input, 40))
  }

  @Test
  fun itIsExactlyAsLongAsTheClip() {
    assertWave(wave(5 to 10, 1 to 20), fitted(wave(5 to 10), 30))
    assertWave(wave(5 to 10, 9 to 2), fitted(wave(5 to 10, 9 to 10, 7 to 10), 12))
    assertWave(wave(1 to 30), fitted(wave(), 30))
    assertWave(wave(1 to 30), fitted(wave(5 to -4), 30))
  }

  /** The SDK writes 1 where a clip is silent, and the motor hums at 1. */
  @Test
  fun aSilenceTurnsTheMotorOffFromItsShortestLengthOn() {
    val off = Constants.motorOffFromMs.toLong()
    val input = wave(1 to off, 9 to 10, 1 to off - 1, 9 to 10, 2 to 500, 1 to 500)
    assertWave(
        wave(0 to off, 9 to 10, 1 to off - 1, 9 to 10, 2 to 500, 0 to 500),
        fitted(input, input.timings.sum().toInt()))
  }

  /** The simulated on/off phone gives a true 0, which a real one gets too. */
  @Test
  fun aGivenZeroStaysOffHoweverShort() {
    assertWave(wave(255 to 10, 0 to 10, 255 to 10), fitted(wave(255 to 10, 0 to 10, 255 to 10), 30))
    assertWave(wave(255 to 10, 0 to 11), fitted(wave(255 to 10, 0 to 10), 21))
  }

  /** What the clip's length adds counts as silence too, so a repeat gets no gap of 1 ms. */
  @Test
  fun theMissingEndBelongsToTheSilenceBeforeIt() {
    val off = Constants.motorOffFromMs
    assertWave(wave(9 to 10, 0 to off.toLong()), fitted(wave(9 to 10, 1 to off - 1L), 10 + off))
    assertWave(wave(9 to 10, 1 to 1), fitted(wave(9 to 10), 11))
  }

  @Test
  fun playedOnceItEndsWithTheLastStepThatIsFelt() {
    assertWave(
        wave(0 to 20, 9 to 10, 1 to 10, 9 to 10),
        untilLastFelt(wave(0 to 20, 9 to 10, 1 to 10, 9 to 10, 0 to 900)))
    assertWave(wave(9 to 10), untilLastFelt(wave(9 to 10, 1 to 10)))
    assertWave(wave(9 to 10), untilLastFelt(wave(9 to 10)))
    assertWave(wave(), untilLastFelt(wave(0 to 900)))
  }

  @Test
  fun withoutAmplitudeControlAStepIsFullOrNothing() {
    // 2 % of 255 is 5.1.
    val input = wave(5 to 10, 6 to 10, 200 to 10)
    assertWave(wave(0 to 10, 255 to 20), fitted(input, 30, hasAmplitudeControl = false))
  }

  @Test
  fun aClipOfTenMinutesFitsOneCallInACoarserForm() {
    val input =
        AndroidWaveform(IntArray(60_000) { 1 + it % 200 }, LongArray(60_000) { 10L })
    val out = fitted(input, 600_000)
    assertTrue("${out.timings.size}", out.timings.size <= MAX_STEPS)
    assertEquals(600_000L, out.timings.sum())
    // Each coarser step is as strong as the strongest moment in it.
    assertEquals(200, out.amplitudes.max())
    assertTrue(out.amplitudes.min() >= 12)
  }

  @Test
  fun aShortWaveformPlayedOnceIsMadeLongerThanTouchFeedback() {
    assertWave(wave(9 to 785, 0 to 4216), pastTouchLength(wave(9 to 785), -1))
    assertWave(wave(9 to 5000, 0 to 1), pastTouchLength(wave(9 to 5000), -1))
    assertWave(wave(9 to 5001), pastTouchLength(wave(9 to 5001), -1))
    // One that repeats is never taken for touch feedback, and keeps its length.
    assertWave(wave(9 to 785), pastTouchLength(wave(9 to 785), 0))
  }

  @Test
  fun aClipThatFitsKeepsItsSteps() {
    val input = AndroidWaveform(IntArray(MAX_STEPS) { 2 + it % 2 }, LongArray(MAX_STEPS) { 10L })
    assertEquals(MAX_STEPS, fitted(input, MAX_STEPS * 10).timings.size)
  }
}
