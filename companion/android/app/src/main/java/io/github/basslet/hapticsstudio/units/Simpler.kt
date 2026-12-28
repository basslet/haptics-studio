/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

import kotlin.math.abs

/** How a phone is given a vibration. */
enum class Method { ENVELOPE, WAVEFORM, ONOFF }

enum class Phone { MID_RANGE, BUDGET, OLD }

/** What plays the clip: an app with AHAP, or one with vibration methods. */
enum class Column { AHAP, WAVEFORM }

/** An end of the frequency range. */
enum class End { LOW, HIGH }

/** A simpler phone. [method] is `null` where there is no choice, [range] is in percent. */
data class Settings(
    val method: Method?,
    val fixedStrength: Boolean,
    val fixedFrequency: Boolean,
    val emphasis: Boolean,
    val range: IntRange,
)

/** What the phone really does, after the vibration method has locked some settings. */
internal class Limits(settings: Settings) {
  val fixedStrength = settings.fixedStrength || settings.method == Method.ONOFF
  val fixedFrequency =
      settings.fixedFrequency || settings.method == Method.WAVEFORM || settings.method == Method.ONOFF
  private val low = settings.range.first / 100.0
  private val high = settings.range.last / 100.0

  /** A narrower range squeezes: 0 and 1 become its ends. */
  fun tune(frequency: Double) =
      if (fixedFrequency) (low + high) / 2 else low + (high - low) * frequency

  fun tuned(points: List<Point>) = points.map { Point(it.ms, tune(it.value)) }
}

/** "Full or nothing", with a step added where the line between two points reaches the threshold. */
internal fun fullOrNothing(points: List<Point>): List<Point> {
  val at = Constants.fullStrengthFrom
  fun step(value: Double) = if (value >= at) 1.0 else 0.0
  val out = mutableListOf<Point>()
  fun add(ms: Double, value: Double) {
    val last = out.lastOrNull()
    if (last == null || abs(last.ms - ms) >= 1e-9 || last.value != value) out.add(Point(ms, value))
  }
  points.forEachIndexed { i, (ms, value) ->
    add(ms, step(value))
    val next = points.getOrNull(i + 1) ?: return@forEachIndexed
    if (step(value) == step(next.value)) return@forEachIndexed
    var crossing = ms + (at - value) / (next.value - value) * (next.ms - ms)
    // A point keeps its own time to the last digit, because its emphasis is found by it.
    if (abs(next.ms - crossing) < 1e-9) crossing = next.ms
    add(crossing, step(value))
    add(crossing, step(next.value))
  }
  return out
}

/** Takes away from a clip what a simpler phone cannot do. */
object Simpler {
  private val FULL_RANGE = 0..100

  /** The settings a phone starts with. */
  fun preset(phone: Phone, column: Column): Settings {
    val ahap = column == Column.AHAP
    fun method(method: Method) = if (ahap) null else method
    return when (phone) {
      Phone.MID_RANGE -> Settings(method(Method.ENVELOPE), false, false, true, 25..75)
      Phone.BUDGET -> Settings(method(Method.WAVEFORM), false, ahap, false, FULL_RANGE)
      Phone.OLD -> Settings(method(Method.ONOFF), ahap, ahap, false, FULL_RANGE)
    }
  }

  /** The range with one end moved; the ends stay apart and do not cross. */
  fun range(range: IntRange, end: End, to: Int): IntRange {
    val width = Constants.minRangeWidthPercent
    return when (end) {
      End.LOW -> to.coerceIn(0, range.last - width)..range.last
      End.HIGH -> range.first..to.coerceIn(range.first + width, 100)
    }
  }

  fun shape(input: Shape, settings: Settings): Shape {
    val limits = Limits(settings)
    val amplitude =
        if (limits.fixedStrength) fullOrNothing(input.amplitude) else input.amplitude
    val silentTone = limits.tune(0.0)
    val frequency =
        if (input.frequency.isEmpty() && input.lengthMs > 0 && silentTone != 0.0) {
          listOf(Point(0.0, silentTone), Point(input.lengthMs.toDouble(), silentTone))
        } else {
          limits.tuned(input.frequency)
        }
    val emphasis =
        input.emphasis
            .filter { settings.emphasis }
            .filter { !limits.fixedStrength || it.amplitude >= Constants.fullStrengthFrom }
            .map {
              val strength = if (limits.fixedStrength) 1.0 else it.amplitude
              Emphasis(it.ms, strength, limits.tune(it.frequency))
            }
    return Shape(input.lengthMs, amplitude, frequency, emphasis)
  }
}
