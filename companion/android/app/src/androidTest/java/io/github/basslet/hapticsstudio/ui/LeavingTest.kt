/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.lifecycle.Lifecycle
import io.github.basslet.hapticsstudio.playback.Device
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** Every way of leaving Play stops the clip; the system rebuilding the screen does not. */
class LeavingTest {
  @get:Rule val screen = PhoneScreen()

  private fun playing(run: (PlayModel) -> Unit) =
      Ui.play("clip" to "rain", "mode" to "LOOP") { activity ->
        val model = Ui.model(activity)
        Ui.activate("play")
        Device.until("a start", 10_000) { model.playing != null }
        run(model)
      }

  private fun stops(way: String, leave: () -> Unit) = playing { model ->
    leave()
    Device.until("$way to stop the clip", 10_000) { model.playing == null }
  }

  @Test fun anotherClip() = stops("an arrow") { Ui.tap("next") }

  @Test fun aSwipe() = stops("a swipe") { Ui.swipe("clipName", -60 * Ui.density) }

  @Test fun anotherMode() = stops("a mode") { Ui.tap("mode.HOLD") }

  @Test fun learn() = stops("Learn") { Ui.tap("tab.learn") }

  @Test fun settings() = stops("Settings") { Ui.tap("tab.settings") }

  @Test fun theClipList() = stops("the list") { Ui.tap("clipName") }

  @Test fun theSimplerPhone() = stops("the simpler phone") { Ui.tap("simpler") }

  @Test fun theConnection() = stops("the connection") { Ui.tap("connect") }

  @Test fun theBackground() = stops("Home") { Device.shell("input keyevent KEYCODE_HOME") }

  @Test
  fun theScreenRebuiltKeepsPlayingAndKeepsItsSound() =
      Ui.play("clip" to "rain", "mode" to "LOOP") { activity ->
        val model = Ui.model(activity)
        Ui.activate("play")
        Device.until("a start", 10_000) { model.playing != null }
        activity.recreate()
        Ui.node("play")
        Thread.sleep(500)
        assertEquals(Trigger.PLAY, model.playing)
        assertEquals(true, model.player.hasSound.value)
        assertEquals(model, Ui.model(activity))
        Ui.activate("play")
        Device.until("a stop") { model.playing == null }
        // Gone for good: the sounds are freed.
        activity.moveToState(Lifecycle.State.DESTROYED)
        Device.until("the sounds freed") { !model.player.hasSound.value }
        assertNull(model.playing)
      }

  @Test
  fun resizingKeepsPlaying() = playing { model ->
    try {
      Device.shell("wm size 1000x2100")
      Thread.sleep(2000)
      Ui.node("play")
      assertEquals(Trigger.PLAY, model.playing)
    } finally {
      Device.shell("wm size reset")
    }
  }
}
