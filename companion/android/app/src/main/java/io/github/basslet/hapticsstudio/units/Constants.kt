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
  /** The least time between two hits of Scroll, as both apps have it. */
  const val minHitGapMs = 50
  /**
   * The same for a clip that plays as a waveform, on Android: a Pixel 9 plays at most one waveform
   * every 80 ms.
   */
  const val minWaveformHitGapMs = 80
  /**
   * How long before the next hit a cut hit ends. A Pixel 9's motor stays busy for 80 to 95 ms after
   * the last step of a waveform that ends by itself, as a cut hit does; after one that is cut off, for
   * about 65 ms. A waveform sent in that time starts late, at the step that is due by then, so a click
   * loses its force.
   */
  const val motorBusyMs = 95
  /** A cut hit keeps at least this much: the strong part of a click is its first 30 ms. */
  const val shortestHitMs = 30
  /**
   * The longest time after the last hit at which a hit is still cut: the slow end of Scroll, 10
   * turns a minute. A longer clip is still playing then and keeps the motor busy. For a finger that
   * moves on slower than that nothing is cut: a hit plays until the next one stops it.
   */
  const val longestCutGapMs = 500
  /**
   * The share of a waveform's strongest step that a cut must keep, or the hit plays whole: a clip
   * whose force comes late would otherwise fall silent.
   */
  const val keptPeakOfACut = 0.5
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
   * How far from the ends of that range a frequency stays. A Pixel 10 refuses the highest frequency it
   * reports, 163.62167 Hz, and with it the whole envelope, without an error; it plays 163.6216.
   */
  const val insideRangeHz = 0.1f
  /** A strength, 0 to 1: anything below it is silent. */
  const val silentBelow = 1.0 / 255
}
