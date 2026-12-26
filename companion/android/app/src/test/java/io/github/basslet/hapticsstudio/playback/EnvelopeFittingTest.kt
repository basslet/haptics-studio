/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import io.github.basslet.hapticsstudio.model.AndroidPwle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class EnvelopeFittingTest {

  private val limits =
      EnvelopeLimits(
          maxSize = 10,
          minPointDurationMs = 10,
          maxPointDurationMs = 100,
          maxDurationMs = 1000,
      )

  private fun FittedEnvelope.durations() = points.map { it.durationMs }

  private fun fit(envelope: AndroidPwle, limits: EnvelopeLimits = this.limits) =
      fitEnvelope(envelope, envelope.durationMs, limits)

  @Test
  fun emptyEnvelopeIsRejected() {
    assertNull(fit(pwle()))
  }

  @Test
  fun silentFirstPointOnlySetsInitialSharpness() {
    val fitted =
        fit(
            pwle(Triple(0f, 0.25f, 0), Triple(1f, 0.5f, 500), Triple(0f, 0.5f, 0)),
            limits.copy(maxPointDurationMs = 1000))!!

    assertEquals(0.25f, fitted.initialSharpness, 0f)
    assertEquals(listOf(490L, 10L), fitted.durations())
    assertEquals(listOf(1f, 0f), fitted.points.map { it.amplitude })
  }

  @Test
  fun nonSilentFirstPointRampsUpOverMinDuration() {
    val fitted =
        fit(
            pwle(Triple(0.5f, 0.5f, 0), Triple(0f, 0.5f, 500)),
            limits.copy(maxPointDurationMs = 1000))!!

    assertEquals(listOf(10L, 490L), fitted.durations())
    assertEquals(0.5f, fitted.points[0].amplitude, 0f)
  }

  @Test
  fun silentFirstPointWithLeadInIsKept() {
    val fitted = fit(pwle(Triple(0f, 0.5f, 30), Triple(1f, 0.5f, 50), Triple(0f, 0.5f, 50)))!!

    assertEquals(listOf(30L, 50L, 50L), fitted.durations())
  }

  @Test
  fun trailingZeroPointTakesItsTimeFromTheOneBefore() {
    val fitted =
        fit(
            pwle(Triple(0f, 0f, 0), Triple(1f, 0f, 500), Triple(0f, 0f, 0)),
            limits.copy(maxPointDurationMs = 1000))!!

    assertEquals(listOf(490L, 10L), fitted.durations())
    assertEquals(0f, fitted.points.last().amplitude, 0f)
  }

  /** The system builds only an envelope that ends at zero. */
  @Test
  fun anEnvelopeThatEndsLoudGetsASilentEndWithinItsLength() {
    val fitted = fit(pwle(Triple(0f, 0f, 0), Triple(1f, 0f, 50), Triple(0.5f, 0f, 50)))!!

    assertEquals(listOf(50L, 40L, 10L), fitted.durations())
    assertEquals(0f, fitted.points.last().amplitude, 0f)
  }

  /** Haptics and sound repeat together, so the envelope is as long as the clip. */
  @Test
  fun aShorterEnvelopeEndsInSilenceUpToTheClipsLength() {
    val envelope = pwle(Triple(0f, 0f, 0), Triple(1f, 0f, 50), Triple(0f, 0f, 50))

    assertEquals(listOf(50L, 50L, 80L), fitEnvelope(envelope, 180, limits)!!.durations())
    assertEquals(listOf(50L, 55L), fitEnvelope(envelope, 105, limits)!!.durations())
  }

  @Test
  fun anEnvelopeNeverAsStrongAsTwoPercentIsRejected() {
    assertNull(fit(pwle(Triple(0f, 0f, 0), Triple(0.019f, 0f, 50), Triple(0f, 0f, 50))))
    assertNotNull(fit(pwle(Triple(0f, 0f, 0), Triple(0.02f, 0f, 50), Triple(0f, 0f, 50))))
  }

  @Test
  fun ofPointsCloseTogetherTheStrongestAndTheLastAreKept() {
    val fitted =
        fit(
            pwle(
                Triple(0f, 0f, 0),
                Triple(1f, 0f, 50),
                Triple(0.8f, 0f, 4),
                Triple(0.6f, 0f, 4),
                Triple(0.4f, 0f, 20),
                Triple(0f, 0f, 20),
            ))!!

    assertEquals(listOf(50L, 10L, 18L, 20L), fitted.durations())
    assertEquals(listOf(1f, 0.6f, 0.4f, 0f), fitted.points.map { it.amplitude })
  }

  /** What the emulator of Android 16 reports. */
  private val phone = EnvelopeLimits(16, 20, 1000, 10_000)

  @Test
  fun aStepKeepsBothItsLevels() {
    val fitted =
        fit(
            pwle(
                Triple(0f, 0f, 0),
                Triple(0.2f, 0f, 0),
                Triple(0.2f, 0f, 500),
                Triple(1f, 0f, 0),
                Triple(1f, 0f, 500),
                Triple(0f, 0f, 0),
            ),
            phone)!!

    assertEquals(listOf(0.2f, 0.2f, 1f, 1f, 0f), fitted.points.map { it.amplitude })
    assertEquals(listOf(20L, 480L, 20L, 460L, 20L), fitted.durations())
  }

  @Test
  fun aPeakBetweenTwoShortPointsStays() {
    val envelope = pwle(Triple(0f, 0f, 0), Triple(1f, 0f, 5), Triple(0f, 0f, 50))

    val fitted = fit(envelope)!!

    assertEquals(listOf(1f, 0f), fitted.points.map { it.amplitude })
    assertEquals(listOf(10L, 45L), fitted.durations())
    // A phone that needs longer for it would play something else.
    assertNull(fit(envelope, phone))
  }

  @Test
  fun aPeakAfterASilentStartKeepsItsTime() {
    val fitted =
        fit(pwle(Triple(0f, 0f, 10), Triple(1f, 0f, 30), Triple(0f, 0f, 200)), phone)!!

    assertEquals(listOf(20L, 20L, 200L), fitted.durations())
    assertEquals(listOf(0f, 1f, 0f), fitted.points.map { it.amplitude })
  }

  /** A click shorter than the phone follows is played as designed by the waveform. */
  @Test
  fun anEnvelopeThatWouldNotBeTheClipsIsRejected() {
    val click =
        pwle(Triple(0f, 0f, 0), Triple(1f, 0f, 0), Triple(1f, 0f, 6), Triple(0f, 0f, 0),
            Triple(0f, 0f, 200))

    assertNull(fit(click, phone))
    assertNotNull(fit(click, phone.copy(minPointDurationMs = 1)))
  }

  @Test
  fun longSegmentsAreSplitWithLinearInterpolation() {
    val fitted = fit(pwle(Triple(0f, 0f, 0), Triple(1f, 1f, 250), Triple(0f, 1f, 50)))!!

    assertEquals(listOf(84L, 83L, 83L, 50L), fitted.durations())
    // Each piece ends on the line at its own time.
    assertEquals(84f / 250f, fitted.points[0].amplitude, 1e-6f)
    assertEquals(167f / 250f, fitted.points[1].amplitude, 1e-6f)
    assertEquals(1f, fitted.points[2].amplitude, 1e-6f)
    assertEquals(84f / 250f, fitted.points[0].frequency, 1e-6f)
  }

  @Test
  fun splitPiecesNeverExceedMaxDuration() {
    val fitted = fit(pwle(Triple(0f, 0f, 0), Triple(1f, 0f, 299), Triple(0f, 0f, 50)))!!

    assertEquals(listOf(100L, 100L, 99L, 50L), fitted.durations())
  }

  @Test
  fun tooManyPointsAreRejected() {
    val points = (0..11).map { Triple(if (it % 2 == 0) 0f else 1f, 0f, 20L) }.toTypedArray()
    val envelope = pwle(*points, Triple(0f, 0f, 20))

    assertNull(fit(envelope, limits.copy(maxSize = 5)))
    assertNotNull(fit(envelope, limits.copy(maxSize = 13)))
  }

  @Test
  fun tooLongEnvelopeIsRejected() {
    val envelope = pwle(Triple(0f, 0f, 0), Triple(1f, 0f, 60), Triple(0f, 0f, 60))

    assertNull(fit(envelope, limits.copy(maxDurationMs = 100)))
    assertNotNull(fit(envelope, limits.copy(maxDurationMs = 120)))
  }

  @Test
  fun splitIntoPiecesShorterThanMinIsRejected() {
    val envelope = pwle(Triple(0f, 0f, 0), Triple(1f, 0f, 21), Triple(0f, 0f, 20))
    val tight = EnvelopeLimits(10, 15, 20, 1000)

    assertNull(fit(envelope, tight))
  }

  @Test
  fun aClipShorterThanOnePointIsRejected() {
    assertNull(fit(pwle(Triple(0f, 0f, 0), Triple(1f, 0f, 4), Triple(0f, 0f, 4))))
  }
}
