/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.R

/** The lessons that are played, in the order and the words of the desktop's tutorials. */
enum class Lesson(val title: Int, val subtitle: Int, val steps: List<Step>) {
  BASICS(
      R.string.basics_title,
      R.string.basics_subtitle,
      listOf(
          Step(R.string.what_title, R.string.what_text, listOf("kick")),
          Step(R.string.amplitude_title, R.string.amplitude_text, listOf("strong", "subtle")),
          Step(R.string.modulation_title, R.string.modulation_text, listOf("constant", "changing")),
          Step(
              R.string.frequency_title,
              R.string.frequency_text,
              listOf("low", "high", "sweep"),
              noFrequency = R.string.frequency_alike),
          Step(R.string.emphasis_title, R.string.emphasis_text, listOf("three_clicks")),
      )),
  TIPS(
      R.string.tips_title,
      R.string.tips_subtitle,
      listOf(
          Step(
              R.string.button_title,
              R.string.button_text,
              listOf("button"),
              noFrequency = R.string.frequency_heard),
          Step(R.string.snow_title, R.string.snow_text, listOf("snow")),
          Step(R.string.box_title, R.string.box_text, listOf("box")),
          Step(R.string.oar_title, R.string.oar_text, listOf("oar")),
      ));

  /**
   * One to three clips, by their ids in the clip library. [noFrequency] is said where the step is
   * about a difference of frequency and the phone plays none.
   */
  data class Step(val title: Int, val text: Int, val clips: List<String>, val noFrequency: Int? = null)
}

/** The screens behind Learn. */
sealed interface LearnRoute {
  data class Step(val lesson: Lesson, val index: Int) : LearnRoute

  data object MakeYourOwn : LearnRoute
}

/** The screens behind Settings. */
sealed interface SettingsRoute {
  data object Phone : SettingsRoute

  data object Licences : SettingsRoute

  data class Text(val licence: Licence) : SettingsRoute
}
