/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** A caption on a button shrinks before a word of it breaks. */
class CaptionTest {
  /** Each letter as wide as half the size. */
  private fun size(caption: String, room: Float) =
      captionSize(caption, room) { word, size -> word.length * size / 2f }

  @Test
  fun theLargestSizeAtWhichEveryWordFits() {
    assertEquals(20, size("Kick", 100f))
    assertEquals(16, size("Changing", 64f))
    assertEquals("by its longest word", 16, size("Three clicks", 48f))
    assertEquals("never below the smallest", 8, size("Changing", 1f))
  }
}
