/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

/** The values the build plan names; phone tests may change them. */
object Constants {
  const val barCount = 72
  const val barsPerDot = 3
  /** A full turn of the ring for a clip shorter than this, except in Loop. */
  const val shortTurnMs = 1000
  const val minLitMs = 300
  /** Tap or hold on a playing one-shot: a shorter touch starts it again. */
  const val holdToStopMs = 400
  /** From this length on, a press on a playing one-shot stops it. */
  const val stoppableLengthMs = 1000
  const val scrollStepsPerTurn = 12
  const val minHitGapMs = 50
  /** How far a swipe on the clip name goes, in dp. */
  const val swipeDistance = 40
  const val minRangeWidthPercent = 10
  /** "Full or nothing" switches at this strength, 0 to 1. */
  const val fullStrengthFrom = 0.02
  /** An envelope that never reaches this strength, 0 to 1, plays as a waveform. */
  const val faintestEnvelope = 0.02f
  /**
   * The shortest point of an envelope, also where the phone reports a longer one: a Pixel 10 reports
   * 20 ms and plays points of 1 ms whole. No other phone was tried.
   */
  const val shortestEnvelopePointMs = 1L
  /**
   * The output, in g, the motor must reach at a frequency for the range of a sharpness to hold it.
   * The envelope builder takes an amplitude as a share of what the motor can do at that frequency, so
   * a wide range makes clips of low sharpness up to 17 times weaker than their waveform: a Pixel 10
   * reaches 0.085 g at 51 Hz and 1.49 g at its strongest. 0.5 g is 96 to 164 Hz there, narrower than
   * the range Android gives its own sharpness. A motor that reaches it nowhere has no range,
   * `getFrequencyRange` returns `null`, and the phone plays waveforms.
   */
  const val sharpnessRangeG = 0.5f
  /**
   * A silence of at least this length turns the motor off; a shorter one leaves it at 1 of 255. Off,
   * the motor stays busy for about 65 ms, in which the start of the next hit is lost (#147, #149).
   */
  const val motorOffFromMs = 80
  /** A strength, 0 to 1: anything below it is silent. */
  const val silentBelow = 1.0 / 255
}
