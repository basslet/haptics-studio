/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.PlayEvent
import org.junit.Assert.assertEquals
import org.junit.Test

/** One test per row of the design's "Play modes", and one per way of leaving Play. */
class PlayModeTest {
  @Test
  fun oneShotPlaysTheWholeClip() {
    val screen = Screen(Mode.ONESHOT, clip("kick", 2000), soundMs = 1500)
    screen.press()
    screen.release()
    assertEquals(START, screen.rig.take())
    screen.rig.advance(1999)
    assertEquals(0, screen.ended)
    screen.rig.advance(1)
    assertEquals(1, screen.ended)
    assertEquals(emptyList<String>(), screen.rig.take())
  }

  @Test
  fun oneShotStopsOnPressAndHoldAndATapRestarts() {
    val screen = Screen(Mode.ONESHOT, clip("kick", 2000), soundMs = 2000)
    screen.press()
    screen.release()
    screen.rig.advance(500)
    screen.rig.take()
    screen.press()
    assertEquals(STOP, screen.rig.take())
    screen.rig.advance(500)
    screen.release()
    assertEquals(emptyList<String>(), screen.rig.take())
    screen.press()
    screen.release()
    screen.rig.advance(100)
    screen.rig.take()
    screen.press()
    screen.rig.advance(100)
    screen.release()
    assertEquals(STOP + START, screen.rig.take())
  }

  @Test
  fun aShortOneShotStartsAgainOnEveryPress() {
    val screen = Screen(Mode.ONESHOT, clip("kick", 500), soundMs = 500)
    screen.press()
    screen.release()
    screen.rig.advance(100)
    screen.press()
    assertEquals(START + STOP + START, screen.rig.take())
  }

  @Test
  fun holdPlaysOnceWhilePressed() {
    val screen = Screen(Mode.HOLD, clip("kick", 2000))
    screen.press()
    screen.rig.advance(300)
    screen.release()
    assertEquals(START + STOP, screen.rig.take())
    screen.rig.advance(5000)
    assertEquals(0, screen.ended)
    screen.press()
    screen.rig.advance(2000)
    assertEquals(1, screen.ended)
    screen.release()
    assertEquals(START, screen.rig.take())
  }

  @Test
  fun loopRepeatsInTheSystemUntilRelease() {
    val screen = Screen(Mode.LOOP, clip("kick", 785), soundMs = 2000)
    screen.press()
    assertEquals(
        listOf("motor play kick repeating", "sound play kick.wav every 785"), screen.rig.take())
    screen.rig.advance(60_000)
    assertEquals(0, screen.ended)
    assertEquals(emptyList<String>(), screen.rig.take())
    screen.release()
    assertEquals(STOP, screen.rig.take())
  }

  @Test
  fun inScrollEachHitCutsTheOneBefore() {
    val screen = Screen(Mode.SCROLL, clip("kick", 2000))
    screen.press()
    screen.send(PlayEvent.Turn(30.0))
    screen.rig.advance(100)
    screen.send(PlayEvent.Turn(30.0))
    screen.release()
    assertEquals(START + STOP + START + STOP, screen.rig.take())
  }

  /**
   * The screen sends the same `Leave` for each way but another clip, which the player sees. Who sends
   * it is the screen's to show.
   */
  private fun leaving(way: String, leave: Screen.(Mode) -> Unit = { send(PlayEvent.Leave) }) {
    for (mode in Mode.entries) {
      val screen = Screen(mode, clip("kick", 2000))
      screen.press()
      if (mode == Mode.SCROLL) screen.send(PlayEvent.Turn(30.0))
      assertEquals("$way, $mode", 2, screen.rig.take().size)
      screen.leave(mode)
      assertEquals("$way, $mode", STOP, screen.rig.take())
      // Coming back: the same clip is opened again, and the finger lifts.
      screen.rig.player.open(clip("kick", 2000))
      screen.release()
      screen.rig.advance(5000)
      assertEquals("$way, $mode", emptyList<String>(), screen.rig.take())
      assertEquals("$way, $mode", 0, screen.ended)
    }
  }

  @Test
  fun anotherModeStops() =
      leaving("another mode") { from -> change(Mode.entries[(from.ordinal + 1) % Mode.entries.size]) }

  @Test fun anotherTabStops() = leaving("another tab")

  @Test fun theClipListStops() = leaving("the clip list")

  @Test fun theConnectionPanelStops() = leaving("the connection")

  @Test fun theSimplerPhonePanelStops() = leaving("the simpler phone")

  @Test fun leavingTheAppStops() = leaving("leaving the app")

  @Test
  fun anotherClipStops() {
    val screen = Screen(Mode.LOOP, clip("kick", 2000))
    screen.press()
    screen.rig.take()
    screen.rig.player.open(clip("rain", 2000))
    assertEquals(STOP, screen.rig.take())
  }

  @Test
  fun turningOrFoldingThePhoneIsNotLeaving() {
    val screen = Screen(Mode.ONESHOT, clip("kick", 2000))
    screen.press()
    screen.release()
    screen.rig.take()
    screen.rig.player.open(clip("kick", 2000))
    assertEquals(emptyList<String>(), screen.rig.take())
    screen.rig.advance(2000)
    assertEquals(1, screen.ended)
  }
}
