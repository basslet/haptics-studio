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
 * What the vibrator takes as a point of an envelope. A longer envelope than it reports, in points or
 * time, is split by the system.
 */
internal data class EnvelopeLimits(val minPointDurationMs: Long, val maxPointDurationMs: Long)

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
 * repeat together, and ending at zero, without which the system builds nothing. The envelope starts
 * from zero by itself, so a silent point at time 0 only sets the first frequency. What is silent
 * is exactly 0: the system turns the motor off only there, and raises the rest until it is felt.
 * `null` for what plays as a waveform instead: an envelope that is never felt, has a point the
 * vibrator does not take, or has more than [MAX_STEPS] points.
 */
internal fun fitEnvelope(pwle: AndroidPwle, lengthMs: Long, limits: EnvelopeLimits): FittedEnvelope? {
  if (pwle.amplitudes.none { it >= Constants.faintestEnvelope }) return null
  val minMs = limits.minPointDurationMs.coerceAtLeast(1L)
  val points = timed(spaced(pwle, minMs) ?: return null, lengthMs, minMs) ?: return null
  val initialSharpness = pwle.frequencies[0]
  val fitted = split(points, initialSharpness, limits, minMs) ?: return null
  return FittedEnvelope(initialSharpness, fitted)
}

private fun orZero(amplitude: Float) = amplitude.takeIf { it >= Constants.silentBelow } ?: 0f

/** A jump, a point of 0 ms, takes [minMs], which the next points give back. None is dropped. */
private fun spaced(pwle: AndroidPwle, minMs: Long): MutableList<ControlPoint>? {
  val out = mutableListOf<ControlPoint>()
  var owedMs = 0L
  for (i in 0 until pwle.size) {
    val ms = pwle.durationsMs[i]
    if (i == 0 && ms == 0L && pwle.amplitudes[0] < Constants.faintestEnvelope) continue
    if (ms in 1 until minMs) return null
    val givenMs = maxOf(ms - owedMs, minMs)
    owedMs += givenMs - ms
    out.add(ControlPoint(orZero(pwle.amplitudes[i]), pwle.frequencies[i], givenMs))
  }
  return out
}

/** Ends [points] at zero and makes them last [lengthMs]; time is taken from the latest first. */
private fun timed(
    points: MutableList<ControlPoint>,
    lengthMs: Long,
    minMs: Long,
): List<ControlPoint>? {
  val rest = lengthMs - points.sumOf { it.durationMs }
  val last = points.lastOrNull() ?: return null
  if (rest >= minMs || last.amplitude > 0f) {
    points.add(ControlPoint(0f, last.frequency, maxOf(rest, minMs)))
  }
  var excess = points.sumOf { it.durationMs } - lengthMs
  if (excess < 0) {
    points[points.lastIndex] = points.last().let { it.copy(durationMs = it.durationMs - excess) }
  }
  for (i in points.indices.reversed()) {
    val given = minOf(excess, points[i].durationMs - minMs).coerceAtLeast(0)
    points[i] = points[i].copy(durationMs = points[i].durationMs - given)
    excess -= given
  }
  return points.takeIf { excess <= 0 }
}

/** Longer points are split, on the line from the one before. */
private fun split(
    points: List<ControlPoint>,
    initialSharpness: Float,
    limits: EnvelopeLimits,
    minMs: Long,
): List<ControlPoint>? {
  val maxMs = if (limits.maxPointDurationMs > 0) limits.maxPointDurationMs else Long.MAX_VALUE
  val out = mutableListOf<ControlPoint>()
  var from = ControlPoint(0f, initialSharpness, 0)
  for (point in points) {
    if (point.durationMs > maxMs) {
      val pieces = ((point.durationMs + maxMs - 1) / maxMs).toInt()
      val pieceMs = point.durationMs / pieces
      if (pieceMs < minMs) return null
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
