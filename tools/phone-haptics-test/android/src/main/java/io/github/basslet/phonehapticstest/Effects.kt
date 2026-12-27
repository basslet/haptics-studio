/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.phonehapticstest

import android.annotation.TargetApi
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import kotlin.math.roundToInt

/** By which means a clip reaches the motor. Each is used as it is, whatever the phone reports. */
enum class Way(val label: String) {
  WAVEFORM_OFF("Waveform, 0 in long silences"),
  WAVEFORM_ON("Waveform, 1 in every silence"),
  STRONG("Waveform, strong part only"),
  BASIC("BasicEnvelopeBuilder"),
  EXACT("WaveformEnvelopeBuilder");

  override fun toString() = label
}

/** An effect and, for the log, what is in it: what was sent is what can be compared later. */
class Effect(val effect: VibrationEffect, val sent: String)

/** 1 of 255 is how the Haptics SDK writes a short silence; only 0 turns the motor off. */
private const val SILENT = 1

/** The acceleration from which Android counts a frequency as usable, in g. */
private const val USABLE_G = 0.085f

/** A clip as [way] sends it, or `null` where the phone cannot. */
fun Vibrator.effect(
    clip: Clip,
    way: Way,
    offFromMs: Long,
    sharpness: Float,
    repeats: Boolean,
): Effect? =
    when (way) {
      Way.WAVEFORM_OFF -> waveform(clip, offFromMs, repeats, strongOnly = false)
      Way.WAVEFORM_ON -> waveform(clip, Long.MAX_VALUE, repeats, strongOnly = false)
      Way.STRONG -> waveform(clip, Long.MAX_VALUE, repeats, strongOnly = true)
      Way.BASIC,
      Way.EXACT ->
          if (Build.VERSION.SDK_INT >= 36 && areEnvelopeEffectsSupported()) {
            envelope(clip, way, sharpness, repeats)
          } else null
    }

/** Neighbours of the same strength as one step. */
private fun merged(steps: List<Step>): List<Step> {
  val out = mutableListOf<Step>()
  for (step in steps) {
    val last = out.lastOrNull()
    if (last?.strength == step.strength) out[out.lastIndex] = last.copy(ms = last.ms + step.ms)
    else out.add(step)
  }
  return out
}

/**
 * The steps as amplitudes of 1 to 255, with 0 in silences of [offFromMs] or more. Played once it
 * ends with its last felt step: a silent tail would keep the motor busy into the next hit.
 */
private fun Vibrator.waveform(
    clip: Clip,
    offFromMs: Long,
    repeats: Boolean,
    strongOnly: Boolean,
): Effect {
  // Without amplitude control every amplitude but 0 is full strength.
  val control = hasAmplitudeControl()
  var steps =
      merged(clip.steps).map {
        val amplitude =
            if (control) (it.strength * 255).roundToInt().coerceAtLeast(SILENT)
            else if (it.strength > 0.1f) 255 else 0
        val off = control && amplitude == SILENT && it.ms >= offFromMs
        (if (off) 0 else amplitude) to it.ms
      }
  if (strongOnly) {
    val from = steps.maxOf { it.first } / 5
    val last = steps.indexOfLast { it.first >= from }
    // Motor off, not cut away: a loop stays as long as its sound.
    steps = steps.mapIndexed { i, step -> if (i > last) 0 to step.second else step }
  }
  if (!repeats) steps = steps.dropLastWhile { it.first <= SILENT }
  return Effect(
      VibrationEffect.createWaveform(
          steps.map { it.second }.toLongArray(),
          steps.map { it.first }.toIntArray(),
          if (repeats) 0 else -1),
      "waveform " + steps.joinToString(" ") { "${it.second}ms:${it.first}" })
}

/** A point of an envelope: the strength reached after [ms]. */
private class Point(val strength: Float, val ms: Long)

/** A jump of 1 ms to each step's strength, then held: the same shape as the waveform. */
private fun points(clip: Clip, repeats: Boolean): List<Point> {
  var steps = merged(clip.steps)
  if (!repeats) steps = steps.dropLastWhile { it.strength == 0f }
  val points =
      steps.flatMap {
        listOfNotNull(
            Point(it.strength, 1), if (it.ms > 1) Point(it.strength, it.ms - 1) else null)
      }
  // An envelope has to end at zero. The 1 ms for that comes from the last point, so that a loop
  // is as long as its sound.
  val last = points.last()
  return if (last.strength > 0) {
    points.dropLast(1) + Point(last.strength, last.ms - 1) + Point(0f, 1)
  } else points
}

@TargetApi(36)
private fun Vibrator.envelope(
    clip: Clip,
    way: Way,
    sharpness: Float,
    repeats: Boolean,
): Effect? {
  val points = points(clip, repeats)
  var sent =
      "envelope at sharpness $sharpness: " +
          points.joinToString(" ") { "${it.ms}ms:${it.strength}" }
  val once =
      if (way == Way.BASIC) {
        // Takes a felt intensity, which the system turns into an amplitude.
        val builder = VibrationEffect.BasicEnvelopeBuilder().setInitialSharpness(sharpness)
        points.forEach { builder.addControlPoint(it.strength, sharpness, it.ms) }
        builder.build()
      } else {
        // Takes the amplitude and the frequency as they are. The amplitude is a share of what the motor
        // can do at that frequency, which is little at the low end of the range.
        val range = frequencyProfile?.getFrequencyRange(USABLE_G) ?: return null
        val hz = range.lower + sharpness * (range.upper - range.lower)
        sent += " at $hz Hz"
        val builder = VibrationEffect.WaveformEnvelopeBuilder().setInitialFrequencyHz(hz)
        points.forEach { builder.addControlPoint(it.strength, hz, it.ms) }
        builder.build()
      }
  return Effect(if (repeats) VibrationEffect.createRepeatingEffect(once) else once, sent)
}

/** Media usage, so that the phone's media vibration setting applies, not the one for touch. */
fun Vibrator.playAsMedia(effect: VibrationEffect) {
  if (Build.VERSION.SDK_INT >= 33) {
    vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
  } else {
    @Suppress("DEPRECATION")
    vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
  }
}
