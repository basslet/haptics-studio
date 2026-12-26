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

/** The demo the first press plays. */
private const val FIRST_CLIP = "rowing"

/**
 * The first start: a clip to feel, then the choice between a computer and the demos. Once: [isDone]
 * says whether it was, [keep] remembers it.
 */
class Welcome(isDone: Boolean, private val keep: () -> Unit, private val model: PlayModel) {
  enum class Screen { FEEL, CHOOSE }

  var screen by mutableStateOf(Screen.FEEL.takeUnless { isDone })
    private set

  var isFelt by mutableStateOf(false)
    private set

  init {
    if (screen == Screen.FEEL) model.open(FIRST_CLIP)
  }

  fun press() {
    isFelt = true
  }

  fun next() {
    keep()
    model.leave()
    model.clips.firstOrNull()?.let { model.open(it.id) }
    screen = Screen.CHOOSE
  }

  fun done() {
    screen = null
  }
}
