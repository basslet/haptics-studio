/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

import kotlin.math.abs
import kotlin.math.min

/**
 * The ring of Scroll. Degrees run clockwise from 3 o'clock. A step is 0 (not drawn), 1 (drawn) or
 * 2 (bright).
 */
data class Dial(val grip: Double, val steps: List<Int>, val arrows: Boolean) {
  companion object {
    /** Steps this close to the grip make room for the arrows before the first turn. */
    private const val ARROWS_DEGREES = 40.0

    /** Steps closer to the grip than this are bright after it. */
    private const val BRIGHT_DEGREES = 62.0

    fun from(gripDeg: Double, turned: Boolean): Dial {
      val grip = gripDeg.mod(360.0)
      val steps =
          List(Constants.scrollStepsPerTurn) {
            val apart = abs(it * 360.0 / Constants.scrollStepsPerTurn - grip)
            val distance = min(apart, 360 - apart)
            when {
              !turned -> if (distance <= ARROWS_DEGREES) 0 else 1
              distance < BRIGHT_DEGREES -> 2
              else -> 1
            }
          }
      return Dial(grip, steps, !turned)
    }
  }
}
