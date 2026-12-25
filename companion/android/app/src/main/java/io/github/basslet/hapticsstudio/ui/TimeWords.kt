/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.units.Age
import io.github.basslet.hapticsstudio.units.AgeUnit
import io.github.basslet.hapticsstudio.units.Length

/** The string resources, so that the words can be tested without a phone. */
interface Words {
  fun string(id: Int, vararg args: Any): String

  fun plural(id: Int, count: Int): String
}

private fun seconds(tenths: Int) = "${tenths / 10}.${tenths % 10}"

/** The length on Play. */
fun Length.text(words: Words): String =
    when (this) {
      Length.Empty -> words.string(R.string.length_empty)
      is Length.Millis -> words.string(R.string.length_ms, ms)
      is Length.Seconds ->
          elapsedTenths?.let {
            words.string(R.string.length_playing, seconds(it), seconds(tenths))
          } ?: words.string(R.string.length_s, seconds(tenths))
    }

/** The length in the clip list, which does not count while the clip plays. */
fun Length.listText(words: Words): String =
    when (this) {
      Length.Empty -> words.string(R.string.length_empty_in_list)
      is Length.Millis -> text(words)
      is Length.Seconds -> copy(elapsedTenths = null).text(words)
    }

fun Age.text(words: Words): String =
    when (this) {
      Age.JustNow -> words.string(R.string.age_just_now)
      is Age.Ago ->
          when (unit) {
            AgeUnit.SECOND -> words.string(R.string.age_seconds, count)
            AgeUnit.MINUTE -> words.string(R.string.age_minutes, count)
            AgeUnit.HOUR -> words.string(R.string.age_hours, count)
            AgeUnit.DAY -> words.plural(R.plurals.age_days, count)
            AgeUnit.WEEK -> words.plural(R.plurals.age_weeks, count)
            AgeUnit.MONTH -> words.plural(R.plurals.age_months, count)
          }
    }

/** What a screen reader says for [text]. */
fun Age.spoken(words: Words): String =
    when (this) {
      Age.JustNow -> words.string(R.string.age_just_now)
      is Age.Ago -> {
        val id =
            when (unit) {
              AgeUnit.SECOND -> R.plurals.age_seconds_spoken
              AgeUnit.MINUTE -> R.plurals.age_minutes_spoken
              AgeUnit.HOUR -> R.plurals.age_hours_spoken
              AgeUnit.DAY -> R.plurals.age_days_spoken
              AgeUnit.WEEK -> R.plurals.age_weeks_spoken
              AgeUnit.MONTH -> R.plurals.age_months_spoken
            }
        words.plural(id, count)
      }
    }
