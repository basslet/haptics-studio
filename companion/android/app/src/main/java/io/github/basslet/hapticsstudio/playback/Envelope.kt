/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import io.github.basslet.hapticsstudio.model.AndroidPwle
import io.github.basslet.hapticsstudio.units.Constants
import kotlin.math.abs

/** What the vibrator takes as one envelope. */
internal data class EnvelopeLimits(
    val maxSize: Int,
    val minPointDurationMs: Long,
    val maxPointDurationMs: Long,
    val maxDurationMs: Long,
)

/** A control point of an envelope, with the duration from the previous control point. */
internal data class ControlPoint(val amplitude: Float, val frequency: Float, val durationMs: Long)

/** An envelope that satisfies the vibrator's limits, ready for the envelope builder. */
internal class FittedEnvelope(val initialSharpness: Float, val points: List<ControlPoint>)

/**
 * Fits [pwle] to the vibrator's [limits], as long as the clip, [lengthMs], so that haptics and sound
 * repeat together, and ending at zero, without which the system builds nothing. The envelope starts
 * from zero by itself, so a silent point at time 0 only sets the first frequency. `null` for what
 * plays as a waveform instead: an envelope that is never felt, does not fit, or whose strength is no
 * longer the clip's.
 */
internal fun fitEnvelope(pwle: AndroidPwle, lengthMs: Long, limits: EnvelopeLimits): FittedEnvelope? {
  if (pwle.amplitudes.none { it >= Constants.faintestEnvelope }) return null
  if (lengthMs > limits.maxDurationMs) return null
  val minMs = limits.minPointDurationMs.coerceAtLeast(1L)
  val clip = timed(pwle)
  val points = closed(spaced(kept(clip, minMs), minMs), lengthMs, minMs) ?: return null
  if (!follows(clip, points, lengthMs)) return null
  val initialSharpness = pwle.frequencies[0]
  val fitted = split(points, initialSharpness, limits, minMs) ?: return null
  return FittedEnvelope(initialSharpness, fitted)
}

/** A control point at its time from the start. */
private data class TimedPoint(val atMs: Long, val amplitude: Float, val frequency: Float)

private fun timed(pwle: AndroidPwle): List<TimedPoint> {
  var atMs = 0L
  return List(pwle.size) {
    atMs += pwle.durationsMs[it]
    TimedPoint(atMs, pwle.amplitudes[it], pwle.frequencies[it])
  }
}

/**
 * Of the points within one [minMs] of each other, those that give the clip its shape: the strongest,
 * the foot of a step up to it, and the last.
 */
private fun kept(clip: List<TimedPoint>, minMs: Long): List<TimedPoint> {
  val silentStart = clip[0].atMs == 0L && clip[0].amplitude < Constants.faintestEnvelope
  val out = mutableListOf<TimedPoint>()
  var from = if (silentStart) 1 else 0
  while (from < clip.size) {
    var end = from + 1
    var strongest = from
    while (end < clip.size && clip[end].atMs < clip[from].atMs + minMs) {
      if (clip[end].amplitude > clip[strongest].amplitude) strongest = end
      end++
    }
    if (strongest > from && clip[strongest - 1].atMs == clip[strongest].atMs) {
      out.add(clip[strongest - 1])
    }
    out.add(clip[strongest])
    if (strongest < end - 1) out.add(clip[end - 1])
    from = end
  }
  return out
}

/** Each point at its own time, or [minMs] after the one before if that is later. */
private fun spaced(points: List<TimedPoint>, minMs: Long): MutableList<TimedPoint> {
  var atMs = 0L
  return points.mapTo(mutableListOf()) {
    atMs = maxOf(it.atMs, atMs + minMs)
    it.copy(atMs = atMs)
  }
}

/**
 * Ends [points] at zero at [lengthMs], moving the points that are too late for that earlier. `null`
 * if there are more of them than the length takes.
 */
private fun closed(points: MutableList<TimedPoint>, lengthMs: Long, minMs: Long): List<TimedPoint>? {
  val last = points.lastOrNull() ?: return null
  if (last.amplitude == 0f && last.atMs > lengthMs - minMs) points.removeAt(points.lastIndex)
  points.add(TimedPoint(lengthMs, 0f, last.frequency))
  for (i in points.lastIndex - 1 downTo 0) {
    points[i] = points[i].copy(atMs = minOf(points[i].atMs, points[i + 1].atMs - minMs))
  }
  return points.takeIf { it[0].atMs >= minMs }
}

/** Whether the strength of [fitted] is still the one of [clip]: see [Constants.farthestEnvelope]. */
private fun follows(clip: List<TimedPoint>, fitted: List<TimedPoint>, lengthMs: Long): Boolean {
  val of = Strength(clip)
  val got = Strength(fitted)
  val times = (clip.map { it.atMs } + fitted.map { it.atMs } + 0L + lengthMs).distinct().sorted()
  var apart = 0.0
  var area = 0.0
  for (i in 1 until times.size) {
    val from = times[i - 1]
    val to = minOf(times[i], lengthMs)
    if (to <= from) break
    val (a, b) = of.over(from, to)
    val (c, d) = got.over(from, to)
    area += (a + b) / 2 * (to - from)
    apart += areaBetween(a - c, b - d) * (to - from)
  }
  return apart <= Constants.farthestEnvelope * area
}

/** The mean distance from zero of a line from [from] to [to]. */
private fun areaBetween(from: Double, to: Double): Double =
    if (from * to >= 0) abs(from + to) / 2
    else (from * from + to * to) / (2 * (abs(from) + abs(to)))

/** The strength over time: from zero along [points], and zero after the last one. */
private class Strength(points: List<TimedPoint>) {
  private val points = listOf(TimedPoint(0, 0f, 0f)) + points
  private var at = 0

  /** At both ends of a stretch without a point inside, asked for in the order of time. */
  fun over(fromMs: Long, toMs: Long): Pair<Double, Double> {
    while (at < points.lastIndex && points[at + 1].atMs <= fromMs) at++
    if (at == points.lastIndex) return 0.0 to 0.0
    val a = points[at]
    val b = points[at + 1]
    fun value(ms: Long) =
        a.amplitude + (b.amplitude - a.amplitude) * (ms - a.atMs).toDouble() / (b.atMs - a.atMs)
    return value(fromMs) to value(toMs)
  }
}

/** Longer points are split, on the line from the one before. */
private fun split(
    points: List<TimedPoint>,
    initialSharpness: Float,
    limits: EnvelopeLimits,
    minMs: Long,
): List<ControlPoint>? {
  val maxMs = if (limits.maxPointDurationMs > 0) limits.maxPointDurationMs else Long.MAX_VALUE
  val out = mutableListOf<ControlPoint>()
  var from = TimedPoint(0, 0f, initialSharpness)
  for (point in points) {
    val durationMs = point.atMs - from.atMs
    val pieces = if (durationMs > maxMs) ((durationMs + maxMs - 1) / maxMs).toInt() else 1
    val pieceMs = durationMs / pieces
    if (pieces > 1 && pieceMs < minMs) return null
    val extraMs = (durationMs % pieces).toInt()
    var elapsedMs = 0L
    for (k in 1..pieces) {
      val ms = if (k <= extraMs) pieceMs + 1 else pieceMs
      elapsedMs += ms
      // The line's value at the time the piece ends, which is not always a whole share of it.
      val t = elapsedMs.toFloat() / durationMs
      out.add(
          ControlPoint(
              from.amplitude * (1 - t) + point.amplitude * t,
              from.frequency * (1 - t) + point.frequency * t,
              ms,
          ))
    }
    if (out.size > limits.maxSize) return null
    from = point
  }
  return out
}
