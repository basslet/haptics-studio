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
data class Bar(val height: Double, val hue: Int)

/** An emphasis point on a bar. */
data class Dot(val bar: Int, val strength: Double)

/** The ring of a clip, worked out once for a clip and a mode; a `null` bar is after the end. */
class Ring(shape: Shape, mode: Mode) {
  private val lengthMs = shape.lengthMs
  private val loops = mode == Mode.LOOP

  /** The bars the clip takes. */
  private val count =
      if (lengthMs == 0) {
        0
      } else {
        val turnMs = if (loops) lengthMs else max(lengthMs, Constants.shortTurnMs)
        max(1, (Constants.barCount.toDouble() * lengthMs / turnMs).roundToInt())
      }

  val bars: List<Bar?> =
      List(Constants.barCount) { i -> if (i < count) bar(shape, start(i), start(i + 1)) else null }

  val dots: List<Dot> = dots(shape)

  /** Which bars are lit, [elapsedMs] after the start; `null` while nothing has played. */
  fun lit(elapsedMs: Long?): List<Boolean> =
      List(Constants.barCount) { i ->
        elapsedMs != null && i < count && isLit(start(i), elapsedMs)
      }

  /**
   * What one stroke for [group] bars from [from] stands for; `null`, the small grey dot, where all of
   * them are silent or after the end.
   */
  fun stroke(from: Int, group: Int): Bar? {
    val sounding =
        bars.subList(from, min(from + group, bars.size)).filterNotNull().filter {
          it.height >= Constants.silentBelow
        }
    return sounding.firstOrNull()?.copy(height = sounding.maxOf { it.height })
  }

  private fun start(bar: Int) = bar.toDouble() * lengthMs / count

  private fun bar(shape: Shape, from: Double, to: Double): Bar {
    val inside = shape.amplitude.filter { it.ms in from..to }.maxOfOrNull { it.value } ?: 0.0
    val height = maxOf(shape.amplitude.valueAt(from), shape.amplitude.valueAt(to), inside)
    val hue = floor(shape.frequency.valueAt((from + to) / 2) * HUES).toInt()
    return Bar(height, min(HUES - 1, hue))
  }

  private fun isLit(start: Double, elapsedMs: Long): Boolean {
    if (elapsedMs < start) return false
    if (!loops) return elapsedMs < lengthMs || elapsedMs - start < Constants.minLitMs
    val inTurn = elapsedMs % lengthMs
    if (inTurn >= start) return true
    // Passed last in the turn before.
    return elapsedMs >= lengthMs && inTurn + lengthMs - start < Constants.minLitMs
  }

  /** At most one dot in a group of bars: the strongest, the earlier one on a tie. */
  private fun dots(shape: Shape): List<Dot> {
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

  private companion object {
    const val HUES = 6
  }
}
