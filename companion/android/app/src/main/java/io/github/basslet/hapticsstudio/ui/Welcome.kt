/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The first screen: a clip to feel, then, on a phone that is not paired, the choice between a
 * computer and the demos. Once: [isDone] says whether it was, [keep] remembers it. Settings shows
 * it again.
 */
class Welcome(isDone: Boolean, private val keep: () -> Unit, private val model: PlayModel) {
  enum class Screen { FEEL, CHOOSE }

  var screen by mutableStateOf(Screen.FEEL.takeUnless { isDone })
    private set

  var isFelt by mutableStateOf(false)
    private set

  /** Asked for in Settings: then there is something to go back to. */
  var isAgain = false
    private set

  init {
    if (screen == Screen.FEEL) model.isAtStart = true
  }

  fun press() {
    isFelt = true
  }

  fun next() {
    keep()
    model.isAtStart = false
    screen = Screen.CHOOSE.takeUnless { model.desk.isPaired }
  }

  fun done() {
    model.isAtStart = false
    screen = null
  }

  fun again() {
    isAgain = true
    isFelt = false
    screen = Screen.FEEL
    model.isAtStart = true
  }
}
