/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import io.github.basslet.hapticsstudio.playback.Device
import io.github.basslet.hapticsstudio.playback.SystemMotor
import io.github.basslet.hapticsstudio.ui.theme.SelectedMode
import io.github.basslet.hapticsstudio.units.Mode
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Play with the real shell, the demos, motor and sound: what a finger and a screen reader do. */
class PlayScreenTest {
  @get:Rule val screen = PhoneScreen()

  private fun until(what: String, done: () -> Boolean) = Device.until(what, 10_000, done)

  @Test
  fun aPressStartsOnTouchDown() =
      Ui.play("clip" to "rain") { activity ->
        val model = Ui.model(activity)
        val finger = Ui.touch("play")
        until("a start before the release") { model.playing == Trigger.PLAY }
        finger.up()
        Thread.sleep(200)
        assertEquals(Trigger.PLAY, model.playing)
      }

  @Test
  fun releaseAndSystemCancelStopAHold() =
      Ui.play("clip" to "rain", "mode" to "HOLD") { activity ->
        val model = Ui.model(activity)
        for (end in listOf(Ui.Finger::up, Ui.Finger::cancel)) {
          val finger = Ui.touch("play")
          until("a start") { model.playing == Trigger.PLAY }
          end(finger)
          until("a stop") { model.playing == null }
        }
      }

  @Test
  fun outsideTheRingNothingStarts() =
      Ui.play("clip" to "rain", "mode" to "HOLD") { activity ->
        val box = Ui.bounds("play")
        // A corner of the button's frame is outside its circle.
        val finger = Ui.Finger(box.left + 4f, box.top + 4f)
        Thread.sleep(300)
        assertNull(Ui.model(activity).playing)
        finger.up()
      }

  @Test
  fun activatingStartsAndActivatingAgainStops() {
    for (mode in listOf("ONESHOT", "HOLD", "LOOP")) {
      Ui.play("clip" to "rain", "mode" to mode) { activity ->
        val model = Ui.model(activity)
        Ui.reads("play", "Play")
        Ui.activate("play")
        until("$mode to start") { model.playing == Trigger.PLAY }
        Ui.reads("play", "Stop")
        Ui.activate("play")
        until("$mode to stop") { model.playing == null }
      }
    }
  }

  /** A screen reader speaks each change, over the clip. */
  @Test
  fun theStateOfTheButtonStaysWhileTheClipPlays() =
      Ui.play("testClips" to true, "clip" to "engine") {
        Ui.activate("play")
        until("a start") { Ui.model(it).playing == Trigger.PLAY }
        Ui.reads("play", "Stop")
        val state = { Ui.node("play").also { it.refresh() }.stateDescription.toString() }
        val first = state()
        until("the line to count") { Ui.node("length").also { it.refresh() }.text.contains(" of ") }
        Thread.sleep(1200)
        assertEquals(first, state())
      }

  @Test
  fun aKeyboardReachesThePlayButtonAndPressesIt() =
      Ui.play("clip" to "rain", "mode" to "LOOP") { activity ->
        val model = Ui.model(activity)
        // Just inside the button's edge, at its top.
        val edge = {
          Thread.sleep(500)
          val frame = Ui.bounds("play")
          Ui.screen().getPixel(frame.centerX(), frame.top + (1.5f * Ui.density).toInt())
        }
        assertEquals(Color.WHITE, edge())
        Ui.tabTo("play")
        assertEquals("no ring around what has the focus", SelectedMode.toArgb(), edge())
        for (key in listOf("ENTER", "DPAD_CENTER")) {
          Device.shell("input keyevent KEYCODE_$key")
          until("$key to start") { model.playing == Trigger.PLAY }
          Device.shell("input keyevent KEYCODE_SPACE")
          until("Space to stop") { model.playing == null }
        }
      }

  @Test
  fun aKeyboardTurnsTheRingWithTheArrows() =
      Ui.play("clip" to "switch", "mode" to "SCROLL") { activity ->
        val model = Ui.model(activity)
        Ui.tabTo("dial")
        Device.shell("input keyevent KEYCODE_DPAD_RIGHT")
        until("a step on") { model.gripDeg == 120.0 }
        Device.shell("input keyevent KEYCODE_DPAD_LEFT")
        until("a step back") { model.gripDeg == 90.0 }
      }

  @Test
  fun theModesAreChosenOnPlay() =
      Ui.play { activity ->
        for (mode in Mode.entries) {
          Ui.tap("mode.${mode.name}")
          until("$mode") { Ui.model(activity).mode == mode }
          Device.until("$mode selected") { Ui.node("mode.${mode.name}").isSelected }
        }
        Ui.node("dial")
        Ui.gone("play")
      }

  @Test
  fun theLineAboveTheModesShowsWhileALongOneShotPlays() =
      Ui.play("clip" to "rain") {
        val hint = "Press and hold to stop, tap to restart"
        assertFalse(Ui.says(hint))
        Ui.tap("play")
        until("the hint") { Ui.says(hint) }
      }

  @Test
  fun theGripMovesByWhatTheFingerMoved() =
      Ui.play("clip" to "switch", "mode" to "SCROLL") { activity ->
        val model = Ui.model(activity)
        Ui.reads("dial", "Drag the ring around")
        val box = Ui.bounds("dial")
        val radius = box.width() * 0.4f
        fun at(degrees: Double) =
            Pair(
                box.exactCenterX() + radius * cos(Math.toRadians(degrees)).toFloat(),
                box.exactCenterY() + radius * sin(Math.toRadians(degrees)).toFloat())
        // Far from the grip: it does not jump to the finger.
        val (x, y) = at(200.0)
        val finger = Ui.Finger(x, y)
        assertEquals(90.0, model.gripDeg, 0.0)
        for (degrees in listOf(215.0, 230.0, 245.0, 260.0, 275.0)) {
          Thread.sleep(120)
          at(degrees).let { finger.move(it.first, it.second) }
        }
        until("the grip 75 degrees on") { model.gripDeg in 163.0..167.0 }
        until("the time between hits") { model.gapMs != null }
        Ui.reads("dial", "between hits")
        finger.up()
        until("a stop") { model.playing == null }
      }

  @Test
  fun aScreenReaderAdjustsTheRing() =
      Ui.play("clip" to "switch", "mode" to "SCROLL") { activity ->
        val model = Ui.model(activity)
        Ui.adjust("dial", 1f)
        until("a step on") { model.gripDeg == 120.0 }
        Ui.adjust("dial", -1f)
        until("a step back") { model.gripDeg == 90.0 }
      }

  @Test
  fun aSwipeAndTheArrowsChangeTheClipAndTheListWrapsAround() =
      Ui.play("clip" to "kick") { activity ->
        val model = Ui.model(activity)
        Ui.swipe("clipName", -60 * Ui.density)
        until("the next clip") { model.clip?.id == "switch" }
        Ui.swipe("clipName", 60 * Ui.density)
        until("the previous clip") { model.clip?.id == "kick" }
        Ui.swipe("clipName", 25 * Ui.density)
        Thread.sleep(300)
        assertEquals("kick", model.clip?.id)
        assertNull(model.panel)
        Ui.tap("previous")
        until("the last clip") { model.clip?.id == "rain" }
        Ui.tap("next")
        until("the first clip") { model.clip?.id == "kick" }
      }

  @Test
  fun aTapOnTheNameOpensTheListAndBackClosesIt() =
      Ui.play { activity ->
        val model = Ui.model(activity)
        Ui.tap("clipName")
        Ui.node("row.gear")
        Device.shell("input keyevent KEYCODE_BACK")
        Ui.gone("row.gear")
        // The sheet leaves the screen before it is marked as closed.
        until("no panel") { model.panel == null }
        Ui.tap("clipName")
        Ui.activate("row.gear")
        until("Gear") { model.clip?.id == "gear" && model.panel == null }
      }

  @Test
  fun theOtherTabsShowTheirTitle() =
      Ui.play { activity ->
        for (tab in listOf("learn", "settings")) {
          Ui.tap("tab.$tab")
          Ui.node("title.$tab")
          Ui.gone("play")
        }
        Ui.tap("tab.play")
        Ui.node("play")
      }

  @Test
  fun theLineBesideTheLength() {
    // Kick has emphasis, which an envelope leaves out.
    val left = if (SystemMotor(Device.context).hasFrequency) ", without emphasis" else ""
    Ui.play("clip" to "kick", "volumeOff" to true) {
      Ui.reads("length", "785 ms$left, volume off")
    }
    Ui.play("testClips" to true, "clip" to "silent") { Ui.reads("length", "785 ms, no sound") }
    Ui.play("testClips" to true, "clip" to "empty") {
      Ui.reads("length", "no haptics yet")
      Ui.tap("play")
      Thread.sleep(200)
      assertNull(Ui.model(it).playing)
    }
  }

  @Test
  fun aScreenReaderFindsEveryControlNamedAndInTheOrderOfTheScreen() =
      Ui.play("clip" to "kick") {
        // The selected mode and tab offer no click.
        val controls = Ui.nodes().filter { it.isClickable || it.isSelected }
        for (node in controls) assertTrue(node.viewIdResourceName, Ui.words(node).isNotBlank())
        val order = controls.mapNotNull { it.viewIdResourceName }
        assertEquals(
            listOf("connect", "previous", "clipName", "next", "play") +
                Mode.entries.map { "mode.${it.name}" } +
                listOf("simpler", "tab.play", "tab.learn", "tab.settings"),
            order)
      }

  @Test
  fun aDeviceWithoutHapticsSaysSo() =
      Ui.play("noHaptics" to true) {
        until("the note") { Ui.says("No haptics on this device, only sound.") }
      }
}
