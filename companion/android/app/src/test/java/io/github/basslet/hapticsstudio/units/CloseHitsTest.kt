/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Hits of Scroll that follow closely, on a clip that plays as a waveform. Android only. */
class CloseHitsTest {
  private var gapMs = Constants.minWaveformHitGapMs
  private val logic = PlayLogic(Mode.SCROLL, 500) { gapMs }.apply { on(PlayEvent.Press(), 0) }

  private fun step(atMs: Long) = logic.on(PlayEvent.Turn(30.0), atMs)

  /** What a hit [ms] after the first of the turn plays. */
  private fun cutAfter(ms: Long): Int? {
    step(1000)
    assertEquals(Command.START, step(1000 + ms))
    return logic.hapticsCutMs
  }

  @Test
  fun aHitSoonerThanTheGapStaysDue() {
    step(1000)

    assertNull(step(1089))
    assertEquals(Command.START, logic.on(PlayEvent.Turn(1.0), 1090))
  }

  @Test
  fun theGapIsAskedAtEveryTurn() {
    step(1000)
    gapMs = 50

    assertEquals(Command.START, step(1050))
  }

  @Test
  fun theFirstHitOfATurnPlaysWhole() {
    assertEquals(Command.START, step(1000))
    assertNull(logic.hapticsCutMs)

    logic.on(PlayEvent.Release(), 1010)
    logic.on(PlayEvent.Press(), 1020)
    assertEquals(Command.START, step(1100))
    assertNull(logic.hapticsCutMs)
  }

  @Test
  fun aHitVeryCloseKeepsItsShortestPart() = assertEquals(30, cutAfter(90))

  @Test
  fun aCloseHitLosesTheTimeTheMotorIsBusy() = assertEquals(55, cutAfter(150))

  /** 500 ms from hit to hit is the slow end of Scroll. */
  @Test
  fun upToTheSlowEndOfScrollAHitIsCut() = assertEquals(405, cutAfter(500))

  @Test
  fun aLaterHitPlaysWhole() = assertNull(cutAfter(501))

  /** The time counts from the last hit that played, not from a step that was held back. */
  @Test
  fun aHeldBackStepDoesNotCount() {
    step(1000)
    step(1040)
    logic.on(PlayEvent.Turn(1.0), 1150)

    assertEquals(55, logic.hapticsCutMs)
  }

  @Test
  fun aPressInAnotherModeIsNeverCut() {
    for (mode in listOf(Mode.ONESHOT, Mode.LOOP)) {
      val button = PlayLogic(mode, 500) { gapMs }
      for (atMs in listOf(0L, 90L)) {
        button.on(PlayEvent.Press(), atMs)
        assertNull(button.hapticsCutMs)
        button.on(PlayEvent.Release(), atMs + 10)
      }
    }
  }
}
