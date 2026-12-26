/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import io.github.basslet.hapticsstudio.model.AndroidPwle
import kotlin.math.abs

/**
 * The area between the strength of [clip] and of what was [fitted] from it, as a share of the
 * clip's own, counted millisecond by millisecond: a second way to the measure of the fitting.
 */
internal fun apart(clip: AndroidPwle, fitted: FittedEnvelope, lengthMs: Long): Double {
  fun strengths(amplitudes: List<Float>, durations: List<Long>): DoubleArray {
    val out = DoubleArray(lengthMs.toInt())
    var fromMs = 0L
    var from = 0f
    amplitudes.zip(durations).forEach { (to, ms) ->
      for (i in 0 until ms) {
        val at = (fromMs + i).toInt()
        if (at < out.size) out[at] = from + (to - from) * (i + 0.5) / ms
      }
      fromMs += ms
      from = to
    }
    return out
  }
  val of = strengths(clip.amplitudes.toList(), clip.durationsMs.toList())
  val got = strengths(fitted.points.map { it.amplitude }, fitted.points.map { it.durationMs })
  return of.indices.sumOf { abs(of[it] - got[it]) } / of.sum()
}
