/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

/** How long a clip is, as far as its words need it. */
sealed interface Length {
  data object Empty : Length

  data class Millis(val ms: Int) : Length

  /** In tenths of a second; [elapsedTenths] while a clip plays. */
  data class Seconds(val tenths: Int, val elapsedTenths: Int?) : Length

  companion object {
    fun of(lengthMs: Int, elapsedMs: Long?): Length =
        when {
          lengthMs == 0 -> Empty
          lengthMs < 1000 -> Millis(lengthMs)
          else ->
              Seconds(tenths(lengthMs), elapsedMs?.let { tenths(minOf(it, lengthMs.toLong()).toInt()) })
        }

    /** Halves go up. */
    private fun tenths(ms: Int) = (ms + 50) / 100
  }
}
