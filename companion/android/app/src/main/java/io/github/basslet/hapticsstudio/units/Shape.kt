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

/** The points of a shape as a `.haptic` clip again, each emphasis on the point at its time. */
fun Shape.toHaptic(): JSONObject {
  fun point(ms: Double, key: String, value: Double) =
      JSONObject().put("time", ms / 1000).put(key, value)
  val strengths = amplitude.map { point(it.ms, "amplitude", it.value) }
  // Both lists are in the order of time.
  var index = 0
  emphasis.forEachIndexed { number, tap ->
    while (index < amplitude.size && amplitude[index].ms < tap.ms) index++
    index = amplitude.pointFor(tap, index, isLast = emphasis.getOrNull(number + 1)?.ms != tap.ms)
    if (amplitude.getOrNull(index)?.ms != tap.ms) return@forEachIndexed
    // The SDK refuses an emphasis that is weaker than its point.
    val strength = maxOf(tap.amplitude, amplitude[index].value)
    strengths[index].put(
        "emphasis", JSONObject().put("amplitude", strength).put("frequency", tap.frequency))
    index++
  }
  val envelopes = JSONObject().put("amplitude", JSONArray(strengths))
  if (frequency.isNotEmpty()) {
    envelopes.put("frequency", JSONArray(frequency.map { point(it.ms, "frequency", it.value) }))
  }
  val continuous = JSONObject().put("envelopes", envelopes)
  return JSONObject()
      .put("version", JSONObject().put("major", 1).put("minor", 0).put("patch", 0))
      .put("signals", JSONObject().put("continuous", continuous))
}

/**
 * From the point at [from] on: on a step, the strongest point that is not stronger than [tap]. Where
 * a second emphasis follows, so that [tap] is not the last, it needs the later point.
 */
private fun List<Point>.pointFor(tap: Emphasis, from: Int, isLast: Boolean): Int {
  var index = from
  while (index + 1 < size && this[index + 1].ms == tap.ms) {
    val here = this[index].value
    val next = this[index + 1].value
    val isNextBetter = isLast && here < next && next <= tap.amplitude
    if (here <= tap.amplitude && !isNextBetter) break
    index++
  }
  return index
}
