/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

/** A value from 0 to 1 at a time. */
data class Point(val ms: Double, val value: Double)

data class Emphasis(val ms: Double, val amplitude: Double, val frequency: Double)

/** The value at [ms] on the line through the points; at a step the later one, 0 without points. */
fun List<Point>.valueAt(ms: Double): Double {
  if (isEmpty()) return 0.0
  val i = indexOfLast { it.ms <= ms }
  if (i < 0) return first().value
  val from = this[i]
  if (i == lastIndex) return from.value
  val to = this[i + 1]
  return from.value + (to.value - from.value) * (ms - from.ms) / (to.ms - from.ms)
}

/** A clip's haptics. All lists are empty when [lengthMs] is 0. */
data class Shape(
    val lengthMs: Int,
    val amplitude: List<Point>,
    val frequency: List<Point>,
    val emphasis: List<Emphasis>,
) {
  /**
   * How long a rendering of this clip can be; a longer one is of another version of it. The SDK
   * rounds in single precision, so its own can be 1 ms longer than the clip, which playing cuts off.
   */
  val longestRenderingMs
    get() = lengthMs + 1L

  companion object {
    private const val MAX_MS = 3_600_000
    private val EMPTY = Shape(0, emptyList(), emptyList(), emptyList())

    /** From a clip's `haptic` JSON; [trimAt] is in seconds, 0 for none. */
    fun from(haptic: JSONObject, trimAt: Double = 0.0): Shape {
      val envelopes =
          haptic.getJSONObject("signals").getJSONObject("continuous").getJSONObject("envelopes")
      val amplitudes = envelopes.optJSONArray("amplitude").objects()
      val points = amplitudes.points("amplitude")
      val frequency = envelopes.optJSONArray("frequency").objects().points("frequency")
      // The only door a clip comes through: no unit behind it guards its numbers again.
      if (!points.arePossible() || !frequency.arePossible()) return EMPTY
      // A point added at the trim has no emphasis, so emphasis comes from the points kept.
      val emphasis =
          amplitudes
              .filter { it.has("emphasis") && (trimAt <= 0 || it.getDouble("time") <= trimAt) }
              .map {
                val e = it.getJSONObject("emphasis")
                Emphasis(ms(it), unit(e, "amplitude"), unit(e, "frequency"))
              }
      val amplitude = trimmed(points, trimAt * 1000)
      val lengthMs = amplitude.lastOrNull()?.ms?.roundToInt() ?: 0
      if (lengthMs == 0 || amplitude.first().ms == amplitude.last().ms) return EMPTY
      return Shape(lengthMs, amplitude, trimmed(frequency, trimAt * 1000), emphasis)
    }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else List(length()) { getJSONObject(it) }

    private fun ms(point: JSONObject) = point.getDouble("time") * 1000

    /** A value of the clip, limited to 0 to 1. */
    private fun unit(json: JSONObject, key: String) = json.getDouble(key).coerceIn(0.0, 1.0)

    private fun List<JSONObject>.points(key: String) = map { Point(ms(it), unit(it, key)) }

    /** From 0 on, never back, at most an hour; `false` for a time that is not a number. */
    private fun List<Point>.arePossible() =
        (listOf(0.0) + map { it.ms }).zipWithNext().all { (from, to) -> to >= from } &&
            (lastOrNull()?.ms ?: 0.0) <= MAX_MS

    /** The points up to the trim, with one added at the trim where the line went on. */
    private fun trimmed(points: List<Point>, trimMs: Double): List<Point> {
      if (trimMs <= 0) return points
      val kept = points.takeWhile { it.ms <= trimMs }
      val goesOn = kept.size < points.size && kept.lastOrNull()?.ms != trimMs
      return if (goesOn) kept + Point(trimMs, points.valueAt(trimMs)) else kept
    }
  }
}
