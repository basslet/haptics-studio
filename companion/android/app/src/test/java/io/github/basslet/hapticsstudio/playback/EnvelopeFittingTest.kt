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

  private val limits = EnvelopeLimits(minPointDurationMs = 10, maxPointDurationMs = 100)

  private fun FittedEnvelope.durations() = points.map { it.durationMs }

  private fun fit(envelope: AndroidPwle, limits: EnvelopeLimits = this.limits) =
      fitEnvelope(envelope, envelope.durationMs, limits)

  @Test
  fun emptyEnvelopeIsRejected() {
    assertNull(fit(pwle()))
  }

  @Test
  fun silentFirstPointOnlySetsInitialSharpness() {
    val fitted = fit(pwle(Triple(0f, 0.25f, 0), Triple(1f, 0.5f, 50), Triple(0f, 0.5f, 0)))!!

    assertEquals(0.25f, fitted.initialSharpness, 0f)
    assertEquals(listOf(40L, 10L), fitted.durations())
    assertEquals(listOf(1f, 0f), fitted.points.map { it.amplitude })
  }

  @Test
  fun nonSilentFirstPointRampsUpOverMinDuration() {
    val fitted = fit(pwle(Triple(0.5f, 0.5f, 0), Triple(0f, 0.5f, 50)))!!

    assertEquals(listOf(10L, 40L), fitted.durations())
    assertEquals(0.5f, fitted.points[0].amplitude, 0f)
  }

  @Test
  fun silentFirstPointWithLeadInIsKept() {
    val fitted = fit(pwle(Triple(0f, 0.5f, 30), Triple(1f, 0.5f, 50), Triple(0f, 0.5f, 50)))!!

    assertEquals(listOf(30L, 50L, 50L), fitted.durations())
  }

  @Test
  fun trailingZeroPointTakesItsTimeFromTheOneBefore() {
    val fitted = fit(pwle(Triple(0f, 0f, 0), Triple(1f, 0f, 50), Triple(0f, 0f, 0)))!!

    assertEquals(listOf(40L, 10L), fitted.durations())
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

  /** The system turns the motor off only at 0, and raises any other value until it is felt. */
  @Test
  fun aStrengthBelowOneIn255IsZero() {
    val envelope =
        pwle(
            Triple(1f, 0f, 50),
            Triple(0.0039f, 0f, 50),
            Triple(0.004f, 0f, 50),
            Triple(1f, 0f, 50),
            Triple(0.0002f, 0f, 50),
        )

    assertEquals(listOf(1f, 0f, 0.004f, 1f, 0f), fit(envelope)!!.points.map { it.amplitude })
    assertEquals(List(5) { 50L }, fit(envelope)!!.durations())
  }

  @Test
  fun playedOnceItEndsWhereItReachesZeroForTheLastTime() {
    val fitted =
        fit(
            pwle(
                Triple(1f, 0f, 50),
                Triple(0.0002f, 0f, 50),
                Triple(1f, 0f, 50),
                Triple(0.0002f, 0f, 50),
                Triple(0.0002f, 0f, 250),
                Triple(0f, 0f, 50),
            ))!!

    assertEquals(listOf(1f, 0f, 1f, 0f), fitted.untilLastFelt().points.map { it.amplitude })
    assertEquals(500L, fitted.points.sumOf { it.durationMs })
    assertEquals(200L, fitted.untilLastFelt().points.sumOf { it.durationMs })
  }

  @Test
  fun aPointCloserThanThePhoneTakesIsRejected() {
    val envelope = pwle(Triple(0f, 0f, 0), Triple(1f, 0f, 50), Triple(0.5f, 0f, 9), Triple(0f, 0f, 50))

    assertNull(fit(envelope))
    assertNotNull(fit(envelope, limits.copy(minPointDurationMs = 9)))
  }

  /** A point of 0 ms takes the shortest duration, and the next point gives the time back. */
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
            EnvelopeLimits(20, 1000))!!

    assertEquals(listOf(0.2f, 0.2f, 1f, 1f, 0f), fitted.points.map { it.amplitude })
    assertEquals(listOf(20L, 480L, 20L, 460L, 20L), fitted.durations())
  }

  @Test
  fun aPointThatCannotGiveAllTheTimeBackPassesTheRestOn() {
    val fitted =
        fit(
            pwle(
                Triple(0f, 0f, 0),
                Triple(1f, 0f, 30),
                Triple(0.5f, 0f, 0),
                Triple(0.5f, 0f, 10),
                Triple(0f, 0f, 50),
            ))!!

    assertEquals(listOf(30L, 10L, 10L, 40L), fitted.durations())
  }

  @Test
  fun aPeakAfterASilentStartKeepsItsTime() {
    val fitted = fit(pwle(Triple(0f, 0f, 10), Triple(1f, 0f, 30), Triple(0f, 0f, 60)))!!

    assertEquals(listOf(10L, 30L, 60L), fitted.durations())
    assertEquals(listOf(0f, 1f, 0f), fitted.points.map { it.amplitude })
  }

  @Test
  fun aPeakAsShortAsThePhoneCannotFollowIsNotPlayedAsSilence() {
    val envelope = pwle(Triple(0f, 0f, 0), Triple(1f, 0f, 5), Triple(0f, 0f, 50))

    assertNull(fit(envelope, EnvelopeLimits(20, 1000)))
    assertEquals(1f, fit(envelope, limits.copy(minPointDurationMs = 1))!!.points[0].amplitude, 0f)
  }

  @Test
  fun longSegmentsAreSplitWithLinearInterpolation() {
    val fitted = fit(pwle(Triple(0f, 0f, 0), Triple(1f, 1f, 250), Triple(0f, 1f, 50)))!!

    assertEquals(listOf(84L, 83L, 83L, 50L), fitted.durations())
    assertEquals(1f / 3f, fitted.points[0].amplitude, 1e-6f)
    assertEquals(2f / 3f, fitted.points[1].amplitude, 1e-6f)
    assertEquals(1f, fitted.points[2].amplitude, 1e-6f)
    assertEquals(1f / 3f, fitted.points[0].frequency, 1e-6f)
  }

  @Test
  fun aPieceOfALongFadeIsZeroWhereItIsSilent() {
    val fitted = fit(pwle(Triple(0.03f, 0f, 50), Triple(0f, 0f, 1000)))!!

    assertEquals(
        listOf(0.03f, 0.027f, 0.024f, 0.021f, 0.018f, 0.015f, 0.012f, 0.009f, 0.006f, 0f, 0f),
        fitted.points.map { Math.round(it.amplitude * 1000) / 1000f })
  }

  @Test
  fun splitPiecesNeverExceedMaxDuration() {
    val fitted = fit(pwle(Triple(0f, 0f, 0), Triple(1f, 0f, 299), Triple(0f, 0f, 50)))!!

    assertEquals(listOf(100L, 100L, 99L, 50L), fitted.durations())
  }

  /** The system splits a long envelope by itself, so only the size of one call limits it. */
  @Test
  fun moreThanMaxStepsPointsAreRejected() {
    // The last point is silent: a loud end would take one more.
    fun points(count: Int) =
        pwle(*Array(count) { Triple(if (it == count - 1) 0f else 1f, 0f, 10L) })
    val fine = EnvelopeLimits(1, 1000)

    assertEquals(MAX_STEPS, fit(points(MAX_STEPS), fine)!!.points.size)
    assertNull(fit(points(MAX_STEPS + 1), fine))
  }

  /** The points of a split count. */
  @Test
  fun aPointSplitIntoMoreThanMaxStepsPiecesIsRejected() {
    val envelope = pwle(Triple(1f, 0f, (MAX_STEPS + 1) * 100L), Triple(0f, 0f, 50))

    assertNull(fit(envelope, limits))
  }

  @Test
  fun splitIntoPiecesShorterThanMinIsRejected() {
    val envelope = pwle(Triple(0f, 0f, 0), Triple(1f, 0f, 21), Triple(0f, 0f, 20))
    val tight = EnvelopeLimits(15, 20)

    assertNull(fit(envelope, tight))
  }

  @Test
  fun aClipShorterThanOnePointIsRejected() {
    assertNull(fit(pwle(Triple(0f, 0f, 0), Triple(1f, 0f, 4), Triple(0f, 0f, 4))))
  }
}
