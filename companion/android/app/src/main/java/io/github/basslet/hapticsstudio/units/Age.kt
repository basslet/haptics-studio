/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

enum class AgeUnit(val seconds: Long) {
  SECOND(1),
  MINUTE(60),
  HOUR(3600),
  DAY(86400),
  WEEK(604800),
  MONTH(2592000),
}

/** How long ago something changed: the largest full unit, or [JustNow]. */
sealed interface Age {
  data object JustNow : Age

  data class Ago(val count: Int, val unit: AgeUnit) : Age

  companion object {
    fun of(seconds: Long): Age {
      if (seconds < 2) return JustNow
      val unit = AgeUnit.entries.last { seconds >= it.seconds }
      return Ago((seconds / unit.seconds).toInt(), unit)
    }
  }
}
