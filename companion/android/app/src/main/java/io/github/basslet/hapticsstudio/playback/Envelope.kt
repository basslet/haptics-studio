/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import io.github.basslet.hapticsstudio.model.AndroidPwle
import io.github.basslet.hapticsstudio.units.Constants

/**
 * What the vibrator takes as a point of an envelope, and the frequencies the clip's sharpness, 0 to
 * 1, stands for. A longer envelope than it reports, in points or time, is split by the system.
 */
internal data class EnvelopeLimits(
    val maxPointDurationMs: Long,
    val rangeHz: ClosedFloatingPointRange<Float>,
) {
  /**
   * Linear over the range, as Android 16 itself turns a sharpness into a frequency, but just inside
   * its two ends.
   */
  fun hz(sharpness: Float): Float {
    val widthHz = rangeHz.endInclusive - rangeHz.start
    val inside = minOf(Constants.insideRangeHz, widthHz / 2)
    val hz = rangeHz.start + sharpness * widthHz
    return maxOf(minOf(hz, rangeHz.endInclusive - inside), rangeHz.start + inside)
  }
}

/** A control point of an envelope, with the duration from the previous control point. */
internal data class ControlPoint(val amplitude: Float, val frequency: Float, val durationMs: Long)

/** An envelope whose points the vibrator takes, ready for the envelope builder. */
internal class FittedEnvelope(val initialSharpness: Float, val points: List<ControlPoint>) {
  /** As it is played once: up to where it reaches zero for the last time. */
  fun untilLastFelt() =
      FittedEnvelope(initialSharpness, points.take(points.indexOfLast { it.amplitude > 0f } + 2))
}

/**
 * Fits [pwle] to the vibrator's [limits], as long as the clip, [lengthMs], so that haptics and sound
 * repeat together, and ending at zero, so that the motor comes to rest. The envelope starts from
 * zero by itself, so a silent point at time 0 only sets the first frequency. What is silent is
 * exactly 0, as in the waveform, which also tells where the last felt point is. `null` for what
 * plays as a waveform instead: an envelope that is never felt, has more points than the clip has
 * time for, or has more than [MAX_STEPS] points.
 */
internal fun fitEnvelope(pwle: AndroidPwle, lengthMs: Long, limits: EnvelopeLimits): FittedEnvelope? {
  if (pwle.amplitudes.none { it >= Constants.faintestEnvelope }) return null
  val points = timed(spaced(pwle), lengthMs) ?: return null
  val initialSharpness = pwle.frequencies[0]
  val fitted = split(points, initialSharpness, limits.maxPointDurationMs) ?: return null
  return FittedEnvelope(initialSharpness, fitted)
}

private const val MIN_MS = Constants.shortestEnvelopePointMs

private fun orZero(amplitude: Float) = amplitude.takeIf { it >= Constants.silentBelow } ?: 0f

/** A jump, a point of 0 ms, takes the shortest duration, which the next points give back. */
private fun spaced(pwle: AndroidPwle): MutableList<ControlPoint> {
  val out = mutableListOf<ControlPoint>()
  var owedMs = 0L
  for (i in 0 until pwle.size) {
    val ms = pwle.durationsMs[i]
    if (i == 0 && ms == 0L && pwle.amplitudes[0] < Constants.faintestEnvelope) continue
    val givenMs = maxOf(ms - owedMs, MIN_MS)
    owedMs += givenMs - ms
    out.add(ControlPoint(orZero(pwle.amplitudes[i]), pwle.frequencies[i], givenMs))
  }
  return out
}

/** Ends [points] at zero and makes them last [lengthMs]; time is taken from the latest first. */
private fun timed(points: MutableList<ControlPoint>, lengthMs: Long): List<ControlPoint>? {
  val rest = lengthMs - points.sumOf { it.durationMs }
  val last = points.lastOrNull() ?: return null
  if (rest >= MIN_MS || last.amplitude > 0f) {
    points.add(ControlPoint(0f, last.frequency, maxOf(rest, MIN_MS)))
  }
  var excess = points.sumOf { it.durationMs } - lengthMs
  for (i in points.indices.reversed()) {
    val given = minOf(excess, points[i].durationMs - MIN_MS)
    points[i] = points[i].copy(durationMs = points[i].durationMs - given)
    excess -= given
  }
  return points.takeIf { excess <= 0 }
}

/** Longer points are split, on the line from the one before. */
private fun split(
    points: List<ControlPoint>,
    initialSharpness: Float,
    longestMs: Long,
): List<ControlPoint>? {
  val maxMs = if (longestMs > 0) longestMs else Long.MAX_VALUE
  val out = mutableListOf<ControlPoint>()
  var from = ControlPoint(0f, initialSharpness, 0)
  for (point in points) {
    if (point.durationMs > maxMs) {
      val pieces = ((point.durationMs + maxMs - 1) / maxMs).toInt()
      val pieceMs = point.durationMs / pieces
      val extraMs = (point.durationMs % pieces).toInt()
      for (k in 1..pieces) {
        val t = k.toFloat() / pieces
        out.add(
            ControlPoint(
                orZero(from.amplitude + (point.amplitude - from.amplitude) * t),
                from.frequency + (point.frequency - from.frequency) * t,
                if (k <= extraMs) pieceMs + 1 else pieceMs,
            ))
      }
    } else {
      out.add(point)
    }
    if (out.size > MAX_STEPS) return null
    from = point
  }
  return out
}
