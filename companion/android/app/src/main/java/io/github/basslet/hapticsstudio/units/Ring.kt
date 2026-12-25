/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** [height] is 0 to 1, [hue] 0 (low frequency) to 5 (high). */
data class Bar(val height: Double, val hue: Int, val lit: Boolean)

/** An emphasis point on a bar. */
data class Dot(val bar: Int, val strength: Double)

/** The ring of a clip; a `null` bar is after the clip's end. */
data class Ring(val bars: List<Bar?>, val dots: List<Dot>) {
  companion object {
    private const val HUES = 6

    /** [elapsedMs] since the start, `null` while nothing has played. */
    fun from(shape: Shape, mode: Mode, elapsedMs: Long?): Ring {
      val lengthMs = shape.lengthMs
      val turnMs = if (mode == Mode.LOOP) lengthMs else max(lengthMs, Constants.shortTurnMs)
      val count =
          if (lengthMs == 0) {
            0
          } else {
            max(1, (Constants.barCount.toDouble() * lengthMs / turnMs).roundToInt())
          }
      val bars =
          List(Constants.barCount) { i ->
            if (i >= count) {
              null
            } else {
              bar(shape, i.toDouble() * lengthMs / count, (i + 1.0) * lengthMs / count, mode, elapsedMs)
            }
          }
      return Ring(bars, dots(shape, count))
    }

    private fun bar(shape: Shape, from: Double, to: Double, mode: Mode, elapsedMs: Long?): Bar {
      val inside = shape.amplitude.filter { it.ms in from..to }.maxOfOrNull { it.value } ?: 0.0
      val height = maxOf(shape.amplitude.valueAt(from), shape.amplitude.valueAt(to), inside)
      val hue = floor(shape.frequency.valueAt((from + to) / 2) * HUES).toInt()
      return Bar(height, min(HUES - 1, hue), lit(from, shape.lengthMs, mode, elapsedMs))
    }

    private fun lit(start: Double, lengthMs: Int, mode: Mode, elapsedMs: Long?): Boolean {
      if (elapsedMs == null || elapsedMs < start) return false
      if (mode != Mode.LOOP) {
        return elapsedMs < lengthMs || elapsedMs - start < Constants.minLitMs
      }
      val inTurn = elapsedMs % lengthMs
      if (inTurn >= start) return true
      // Passed last in the turn before.
      return elapsedMs >= lengthMs && inTurn + lengthMs - start < Constants.minLitMs
    }

    /** At most one dot in a group of bars: the strongest, the earlier one on a tie. */
    private fun dots(shape: Shape, count: Int): List<Dot> {
      if (count == 0) return emptyList()
      return shape.emphasis
          .map {
            val bar = floor(it.ms / shape.lengthMs * count).toInt()
            Dot(min(count - 1, bar), it.amplitude)
          }
          .groupBy { it.bar / Constants.barsPerDot }
          .values
          .map { group -> group.maxBy { it.strength } }
          .sortedBy { it.bar }
    }
  }
}
