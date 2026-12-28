/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.Rect
import android.view.WindowInsets
import android.view.WindowManager
import io.github.basslet.hapticsstudio.playback.Device
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** What only the pixels of the screen show. */
class LooksTest {
  @get:Rule val screen = PhoneScreen()

  /** How wide the white button is drawn: its frame stays as it is while it is pressed. */
  private fun white(): Int {
    Thread.sleep(500)
    val frame = Ui.bounds("play")
    val picture = Ui.screen()
    val lit =
        (frame.left until frame.right).filter {
          Color.luminance(picture.getPixel(it, frame.centerY())) > 0.95f
        }
    return lit.last() - lit.first()
  }

  /** Whether the button is white somewhere on its middle line. */
  private fun isWhite(): Boolean {
    val frame = Ui.bounds("play")
    val picture = Ui.screen()
    return (frame.left until frame.right).any {
      Color.luminance(picture.getPixel(it, frame.centerY())) > 0.95f
    }
  }

  @Test
  fun theButtonOfAClipWithoutHapticsIsNotWhite() {
    Ui.play("clip" to "gear") { Device.until("a white button", 10_000) { isWhite() } }
    Ui.play("desktop" to "empty") {
      Ui.reads("length", "no haptics yet")
      assertFalse(isWhite())
    }
  }

  /**
   * Where the lower edge of the panel is when it is first seen, and a second later. The scale is set
   * while the app is up: it is only told of a change.
   */
  private fun panelEdges(scale: Int): Pair<Int, Int> {
    var edges = 0 to 0
    setting("global", "animator_duration_scale", "$scale") {
      Device.until("the scale $scale", 10_000) { ValueAnimator.areAnimatorsEnabled() == scale > 0 }
      Ui.activate("connect")
      val edge = { Ui.bounds(Ui.node("panel").also { it.refresh() }).bottom }
      val first = edge()
      Thread.sleep(1000)
      edges = first to edge()
      Ui.activate("done")
      Ui.gone("panel")
    }
    return edges
  }

  @Test
  fun thePanelSlidesInAndWithoutAnimationsIsInItsPlaceAtOnce() =
      Ui.play("desktop" to "paired") {
        Ui.reads("connect", "MacBook Pro")
        val (first, later) = panelEdges(0)
        assertEquals("still moving", later, first)
        // So slow that the first look finds it on its way.
        val (onItsWay, _) = panelEdges(20)
        assertTrue("$onItsWay is not above $first", onItsWay < first)
      }

  private fun pixels(frame: Rect): IntArray {
    val out = IntArray(frame.width() * frame.height())
    Ui.screen().copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        .getPixels(out, 0, frame.width(), frame.left, frame.top, frame.width(), frame.height())
    return out
  }

  /** Whether the name moves with a finger that drags it. */
  private fun nameMoves(): Boolean {
    val frame = Ui.bounds("clipName")
    val before = pixels(frame)
    val finger = Ui.Finger(frame.exactCenterX(), frame.exactCenterY())
    finger.move(frame.exactCenterX() + 30 * Ui.density, frame.exactCenterY())
    Thread.sleep(500)
    val during = pixels(frame)
    finger.cancel()
    return !before.contentEquals(during)
  }

  @Test
  fun removedAnimationsDropThePressAndTheSlide() {
    for (scale in listOf(1, 0)) {
      setting("global", "animator_duration_scale", "$scale") {
        Ui.play("clip" to "rain", "mode" to "LOOP") { activity ->
          val idle = white()
          if (scale == 1) assertTrue("the name stays", nameMoves())
          else assertFalse("the name moves", nameMoves())
          Ui.activate("play")
          Device.until("a start", 10_000) { Ui.model(activity).playing != null }
          val playing = white()
          if (scale == 1) assertTrue("$playing of $idle", playing < idle * 0.98)
          else assertEquals(idle.toDouble(), playing.toDouble(), 2.0)
        }
      }
    }
  }

  @Test
  fun aSecondFingerThatLiftsLeavesTheButtonPressed() =
      Ui.play("clip" to "rain") { activity ->
        val model = Ui.model(activity)
        val idle = white()
        Ui.tap("play")
        Device.until("a start", 10_000) { model.playing != null }
        val finger = Ui.touch("play")
        Device.until("a stop") { model.halted != null }
        val box = Ui.bounds("play")
        try {
          finger.second(box.exactCenterX(), box.top + box.height() * 0.2f)
          assertTrue(model.halted != null)
          val pressed = white()
          assertTrue("$pressed of $idle", pressed < idle * 0.98)
        } finally {
          finger.up()
        }
      }

  /** A sheet is a window of its own, which would follow the phone's light mode. */
  @Test
  fun inLightModeTheStatusBarStaysReadableOverAPanel() {
    val before = Device.shell("cmd uimode night").substringAfter(':').trim()
    try {
      Device.shell("cmd uimode night no")
      Ui.play {
        val bar =
            Device.context
                .getSystemService(WindowManager::class.java)
                .maximumWindowMetrics
                .windowInsets
                .getInsets(WindowInsets.Type.statusBars())
                .top
        val frame = Rect(0, 0, Ui.bounds(Ui.nodes().first()).right, bar)
        fun bright() = pixels(frame).count { Color.luminance(it) > 0.6f }
        Thread.sleep(1000)
        val onPlay = bright()
        assertTrue("$onPlay on Play", onPlay > 20)
        Ui.activate("clipName")
        Ui.node("done")
        Thread.sleep(1500)
        assertTrue("${bright()} over the list, $onPlay on Play", bright() > onPlay / 2)
      }
    } finally {
      Device.shell("cmd uimode night $before")
    }
  }
}
