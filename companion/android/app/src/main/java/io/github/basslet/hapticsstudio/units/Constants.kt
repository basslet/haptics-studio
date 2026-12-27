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
   * How long the motor stays busy after a waveform ends or is cut off, on a Pixel 9 and a Pixel 10.
   * A waveform sent in that time loses its first steps.
   */
  const val motorBusyMs = 65
  /** A cut hit keeps at least this much: the strong part of a click is its first 30 ms. */
  const val shortestHitMs = 30
  /** A hit later than this after the last one plays whole: at 200 ms every hit was felt. */
  const val motorRestedAfterMs = 200
  /** How far a swipe on the clip name goes, in dp. */
  const val swipeDistance = 40
  const val minRangeWidthPercent = 10
  /** "Full or nothing" switches at this strength, 0 to 1. */
  const val fullStrengthFrom = 0.02
  /** An envelope that never reaches this strength, 0 to 1, plays as a waveform. */
  const val faintestEnvelope = 0.02f
  /**
   * The shortest point of an envelope. What a phone reports as its shortest is a recommendation: a
   * Pixel 10 reports 20 ms and plays points of 1 ms whole.
   */
  const val shortestEnvelopePointMs = 1L
  /**
   * The output, in g, a frequency must reach to take part in the range of a sharpness. Android 16
   * turns its own sharpness into a frequency over the range that is felt 10 dB above the threshold
   * of touch (`BasicToPwleSegmentAdapter`); at 40 to 200 Hz that is 0.07 to 0.09 g.
   */
  const val usableAccelerationG = 0.085f
  /** A silence of at least this length turns the motor off (#147); a shorter one leaves it at 1 of 255. */
  const val motorOffFromMs = 15
  /** A strength, 0 to 1: anything below it is silent. */
  const val silentBelow = 1.0 / 255
}
