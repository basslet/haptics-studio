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
  private val table = Table(listOf(clip("kick", 785), clip("gear", 500)))
  private var kept = false

  private fun welcome() = Welcome(kept, { kept = true }, table.model)

  @Test
  fun itIsShownOnceWithAClipToFeelAndLeavesPlaysClipAlone() {
    val first = welcome()
    assertEquals(Welcome.Screen.FEEL, first.screen)
    assertTrue(table.model.isAtStart)
    assertFalse(first.isFelt)
    first.press()
    assertTrue(first.isFelt)
    first.next()
    assertTrue(kept)
    assertEquals(Welcome.Screen.CHOOSE, first.screen)
    assertFalse(table.model.isAtStart)
    assertEquals("kick", table.model.clip?.id)
    assertNull(welcome().screen)
    first.done()
    assertNull(first.screen)
  }

  @Test
  fun askedForAgainItStartsOverAndAPairedPhoneGetsNoChoice() {
    kept = true
    table.model.open("gear")
    table.model.desk = Desk(isPaired = true)
    val welcome = welcome()
    welcome.again()
    assertEquals(Welcome.Screen.FEEL, welcome.screen)
    assertTrue(table.model.isAtStart)
    assertFalse(welcome.isFelt)
    welcome.next()
    assertNull(welcome.screen)
    assertEquals("gear", table.model.clip?.id)
  }
}
