/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.playback.clip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WelcomeTest {
  private val table = Table(listOf(clip("kick", 785), clip("rowing", 3300)))
  private var kept = false

  private fun welcome() = Welcome(kept, { kept = true }, table.model)

  @Test
  fun itIsShownOnceWithAClipToFeelAndNeverAgain() {
    val first = welcome()
    assertEquals(Welcome.Screen.FEEL, first.screen)
    assertEquals("rowing", table.model.clip?.id)
    assertFalse(first.isFelt)
    table.press()
    first.press()
    assertTrue(first.isFelt)
    first.next()
    assertTrue(kept)
    assertEquals(Welcome.Screen.CHOOSE, first.screen)
    assertNull(table.model.playing)
    assertEquals("kick", table.model.clip?.id)
    assertNull(welcome().screen)
    first.done()
    assertNull(first.screen)
  }
}
