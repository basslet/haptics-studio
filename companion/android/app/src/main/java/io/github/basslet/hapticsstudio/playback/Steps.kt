/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import io.github.basslet.hapticsstudio.model.AndroidWaveform
import io.github.basslet.hapticsstudio.units.Constants

/**
 * The most steps given to the system in one call. A step takes about 92 bytes of the roughly 1 MB
 * a call may carry, and the system drops a larger one without an error, so this stays under half.
 * A point of an envelope counts as a step: it takes about 145 bytes, and that many still arrive.
 */
internal const val MAX_STEPS = 5000

/** Android 12 takes a vibration played once and no longer than this for touch feedback. */
private const val TOUCH_UP_TO_MS = 5000L

/** Ends a short waveform that is played once with silence, past [TOUCH_UP_TO_MS]. */
internal fun pastTouchLength(wave: AndroidWaveform, repeat: Int): AndroidWaveform {
  val silence = TOUCH_UP_TO_MS + 1 - wave.timings.sum()
  if (repeat >= 0 || silence <= 0) return wave
  return AndroidWaveform(wave.amplitudes + 0, wave.timings + silence)
}

private class Step(val amplitude: Int, var ms: Long)

/** Appends a step, or lengthens the last one when it is as strong. */
private fun MutableList<Step>.add(amplitude: Int, ms: Long) {
  if (ms <= 0) return
  val last = lastOrNull()
  if (last != null && last.amplitude == amplitude) last.ms += ms else add(Step(amplitude, ms))
}

/** The SDK renders every strength below 2 of 255 as this, silence included, and never writes 0. */
private const val SILENT = 1

/**
 * Silence as 0, the only strength that turns the motor off. A silence shorter than
 * [Constants.motorOffFromMs] stays at [SILENT], because the motor would not come to rest in it.
 */
// shortcut: a silence that goes on at the start of the next turn of Loop counts as two; join them
// if a hum between two turns is ever felt.
private fun switchedOff(steps: List<Step>) =
    steps.map {
      if (it.amplitude == SILENT && it.ms >= Constants.motorOffFromMs) Step(0, it.ms) else it
    }

/** [wave] up to its last step that is felt, as it is played once; empty where none is. */
internal fun untilLastFelt(wave: AndroidWaveform): AndroidWaveform {
  val count = wave.amplitudes.indexOfLast { it > SILENT } + 1
  return AndroidWaveform(wave.amplitudes.copyOf(count), wave.timings.copyOf(count))
}

/** The first [ms] of [wave]. */
private fun first(wave: AndroidWaveform, ms: Int): AndroidWaveform {
  var left = ms.toLong()
  val timings = wave.timings.map { step -> minOf(step, left).also { left -= it } }.filter { it > 0 }
  return AndroidWaveform(wave.amplitudes.copyOf(timings.size), timings.toLongArray())
}

/** [wave] cut to its first [ms], or whole where that would lose [Constants.keptPeakOfACut]. */
internal fun cut(wave: AndroidWaveform, ms: Int): AndroidWaveform {
  // What is left may end in silence.
  val kept = untilLastFelt(first(wave, ms))
  fun AndroidWaveform.peak() = amplitudes.maxOrNull() ?: 0
  return if (kept.peak() >= wave.peak() * Constants.keptPeakOfACut) kept else wave
}

/** The strongest amplitude in each stretch of [widthMs]. */
private fun coarser(steps: List<Step>, widthMs: Long): List<Step> {
  val out = mutableListOf<Step>()
  var amplitude = 0
  var filled = 0L
  for (step in steps) {
    var left = step.ms
    while (left > 0) {
      val part = minOf(left, widthMs - filled)
      amplitude = maxOf(amplitude, step.amplitude)
      filled += part
      left -= part
      if (filled == widthMs) {
        out.add(amplitude, filled)
        amplitude = 0
        filled = 0
      }
    }
  }
  out.add(amplitude, filled)
  return out
}

/**
 * A waveform as one call to the system takes it: exactly [lengthMs] long, so that haptics and sound
 * repeat together, equal neighbours merged, the motor off in silence, and coarser where it has more
 * than [MAX_STEPS].
 */
internal fun fitted(
    input: AndroidWaveform,
    lengthMs: Int,
    hasAmplitudeControl: Boolean = true,
): AndroidWaveform {
  // Without it every amplitude but 0 is full strength, so what is almost silent has to be 0.
  fun strength(amplitude: Int) =
      when {
        hasAmplitudeControl -> amplitude
        amplitude / 255.0 >= Constants.fullStrengthFrom -> 255
        else -> 0
      }
  val steps = mutableListOf<Step>()
  var left = lengthMs.toLong()
  for (i in input.timings.indices) {
    val ms = input.timings[i].coerceIn(0, left)
    steps.add(strength(input.amplitudes[i]), ms)
    left -= ms
  }
  // More of the silence at the end. A 0 that was given, as by a simulated on/off phone, stays one.
  steps.add(if (steps.lastOrNull()?.amplitude == 0) 0 else strength(SILENT), left)
  val few =
      if (steps.size <= MAX_STEPS) steps
      else coarser(steps, (lengthMs + MAX_STEPS - 1L) / MAX_STEPS)
  // Without amplitude control 1 would be full strength.
  val out = if (hasAmplitudeControl) switchedOff(few) else few
  return AndroidWaveform(
      IntArray(out.size) { out[it].amplitude }, LongArray(out.size) { out[it].ms })
}
