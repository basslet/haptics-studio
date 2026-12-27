/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.phonehapticstest

/** One stretch of a clip at one strength, 0 to 1. A strength of 0 is silence. */
data class Step(val ms: Long, val strength: Float)

/**
 * A pattern written in code. Haptics and sound are both made from its steps, and the iPhone app has
 * the same clips, so that the two platforms are asked for the same thing.
 */
class Clip(val name: String, val steps: List<Step>) {
  val lengthMs = steps.sumOf { it.ms }

  /** Where a hit starts: a felt step at the start or after silence. */
  fun onsets(): List<Pair<Long, Float>> {
    var at = 0L
    var last = 0f
    val found = mutableListOf<Pair<Long, Float>>()
    for (step in steps) {
      if (step.strength > 0 && last == 0f) found.add(at to step.strength)
      last = step.strength
      at += step.ms
    }
    return found
  }

  override fun toString() = name
}

val CLIPS =
    listOf(
        // The force is in the first 30 to 40 ms; the rest is the weak tail of a real click.
        Clip(
            "Click",
            listOf(
                Step(10, 1f),
                Step(10, 0.8f),
                Step(10, 0.5f),
                Step(10, 0.15f),
                Step(20, 0.1f),
                Step(10, 0.06f),
                Step(10, 0.03f),
                Step(10, 0.02f),
                Step(20, 0.01f),
            )),
        // Is the second click still there, and as strong as the first?
        Clip(
            "Two clicks",
            listOf(Step(10, 1f), Step(10, 0.6f), Step(20, 0f), Step(10, 1f), Step(10, 0.6f))),
        // Does anything hum between the hits?
        Clip("Long silences", listOf(Step(20, 1f), Step(1000, 0f), Step(20, 1f), Step(1000, 0f))),
        // Middle strengths only, which show how the two envelope builders scale a strength.
        Clip(
            "Middle strength",
            List(5) { listOf(Step(60, 0.45f), Step(40, 0.35f), Step(60, 0.4f), Step(40, 0f)) }
                .flatten()),
    )
