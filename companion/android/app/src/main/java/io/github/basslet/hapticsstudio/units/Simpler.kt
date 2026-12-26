/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

import io.github.basslet.hapticsstudio.model.AndroidPwle
import io.github.basslet.hapticsstudio.model.AndroidWaveform
import kotlin.math.abs
import kotlin.math.roundToLong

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
  val emphasis = settings.emphasis && settings.method != Method.ENVELOPE
  val low = settings.range.first / 100.0
  val high = settings.range.last / 100.0
  val middle = (low + high) / 2
}

/** A value the line between two points is cut at, and what a value on each side of it becomes. */
internal class Threshold(val at: Double, val step: (Double) -> Double)

/** Maps each value, adding a point where the line between two points crosses a threshold. */
internal fun limit(
    points: List<Point>,
    thresholds: List<Threshold>,
    map: (Double) -> Double,
): List<Point> {
  val out = mutableListOf<Point>()
  fun add(ms: Double, value: Double) {
    val last = out.lastOrNull()
    if (last == null || abs(last.ms - ms) >= 1e-9 || abs(last.value - value) >= 1e-9) {
      out.add(Point(ms, value))
    }
  }
  points.forEachIndexed { i, (ms, value) ->
    add(ms, map(value))
    val next = points.getOrNull(i + 1) ?: return@forEachIndexed
    thresholds
        .filter { (value - it.at) * (next.value - it.at) < 0 || it.step(value) != it.step(next.value) }
        .map { it to ms + (it.at - value) / (next.value - value) * (next.ms - ms) }
        .sortedBy { it.second }
        .forEach { (threshold, crossing) ->
          add(crossing, threshold.step(value))
          add(crossing, threshold.step(next.value))
        }
  }
  return out
}

/** "Full or nothing": 1 from [at] on, else 0. */
internal fun fullOrNothing(points: List<Point>, at: Double): List<Point> {
  val step = { v: Double -> if (v >= at) 1.0 else 0.0 }
  return limit(points, listOf(Threshold(at, step)), step)
}

internal fun clamp(points: List<Point>, low: Double, high: Double): List<Point> {
  val ends = listOf(low, high).map { end -> Threshold(end) { end } }
  return limit(points, ends) { it.coerceIn(low, high) }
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
        if (limits.fixedStrength) {
          fullOrNothing(input.amplitude, Constants.fullStrengthFrom)
        } else {
          input.amplitude
        }
    fun tune(frequency: Double) =
        if (limits.fixedFrequency) limits.middle else frequency.coerceIn(limits.low, limits.high)
    val frequency =
        when {
          input.frequency.isEmpty() && input.lengthMs > 0 && tune(0.0) != 0.0 ->
              listOf(Point(0.0, tune(0.0)), Point(input.lengthMs.toDouble(), tune(0.0)))
          limits.fixedFrequency -> input.frequency.map { Point(it.ms, limits.middle) }
          else -> clamp(input.frequency, limits.low, limits.high)
        }
    val emphasis =
        input.emphasis
            .filter { limits.emphasis }
            .filter { !limits.fixedStrength || it.amplitude >= Constants.fullStrengthFrom }
            .map {
              val strength = if (limits.fixedStrength) 1.0 else it.amplitude
              Emphasis(it.ms, strength, tune(it.frequency))
            }
    return Shape(input.lengthMs, amplitude, frequency, emphasis)
  }

  /** Strength and frequency, as for a shape; an envelope has no emphasis to take out. */
  fun envelope(input: AndroidPwle, settings: Settings): AndroidPwle {
    val limits = Limits(settings)
    var at = 0.0
    val times = input.durationsMs.map { duration -> (at + duration).also { at = it } }
    fun points(values: FloatArray) = times.mapIndexed { i, ms -> Point(ms, values[i].toDouble()) }
    var amplitude = points(input.amplitudes)
    if (limits.fixedStrength) amplitude = fullOrNothing(amplitude, Constants.fullStrengthFrom)
    var frequency = points(input.frequencies)
    frequency =
        if (limits.fixedFrequency) frequency.map { Point(it.ms, limits.middle) }
        else clamp(frequency, limits.low, limits.high)
    return joined(amplitude, frequency)
  }

  /** One envelope with a control point wherever one of the two curves has one. */
  private fun joined(amplitude: List<Point>, frequency: List<Point>): AndroidPwle {
    val strengths = amplitude.groupBy({ it.ms }, { it.value })
    val tones = frequency.groupBy({ it.ms }, { it.value })
    val joined =
        (strengths.keys + tones.keys).sorted().flatMap { ms ->
          val strength = strengths[ms] ?: listOf(amplitude.between(ms))
          val tone = tones[ms] ?: listOf(frequency.between(ms))
          // At a step one curve has two values and the other one.
          List(maxOf(strength.size, tone.size)) {
            Triple(ms, strength.getOrElse(it) { strength.last() }, tone.getOrElse(it) { tone.last() })
          }
        }
    var before = 0L
    return AndroidPwle(
        FloatArray(joined.size) { joined[it].second.toFloat() },
        FloatArray(joined.size) { joined[it].third.toFloat() },
        LongArray(joined.size) {
          val ms = joined[it].first.roundToLong()
          (ms - before).also { before = ms }
        })
  }

  /** [valueAt] a time without a point, found by halving: a long clip has very many points. */
  private fun List<Point>.between(ms: Double): Double {
    val after = -binarySearch { it.ms.compareTo(ms) } - 1
    return subList(maxOf(after - 1, 0), minOf(after + 1, size)).valueAt(ms)
  }

  /** Only strength applies to a waveform; give it the rendering without emphasis. */
  fun waveform(input: AndroidWaveform, settings: Settings): AndroidWaveform {
    if (!Limits(settings).fixedStrength) return input
    val amplitudes =
        input.amplitudes.map { if (it / 255.0 >= Constants.fullStrengthFrom) 255 else 0 }
    return AndroidWaveform(amplitudes.toIntArray(), input.timings)
  }
}
