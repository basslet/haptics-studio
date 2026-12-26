/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.desktop.Change
import io.github.basslet.hapticsstudio.desktop.ClipLoading

/** What Play knows about the computer. */
data class Desk(
    /** The computer's name on the button, `null` while there is nothing to show of one. */
    val computer: String? = null,
    val isLive: Boolean = false,
    /** The button opens the panel; else the way to a computer. */
    val isPaired: Boolean = false,
    /** What the line above the clip says. */
    val note: Note? = null,
    /** Of each clip of the project. */
    val states: Map<String, ClipLoading> = emptyMap(),
    /** Lost a moment ago: nothing moves on the screen for that. */
    val isRetrying: Boolean = false,
    val change: Change? = null,
    val isEmptyProject: Boolean = false,
) {
  enum class Note { LOST, UNREACHED, REFUSED, CODE, OLDER }
}

/** A change of the connection, for a screen reader. */
sealed interface Said {
  data class Connected(val computer: String) : Said

  data object Lost : Said

  data object Disconnected : Said
}
