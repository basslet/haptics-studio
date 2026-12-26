/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.annotation.SuppressLint
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import io.github.basslet.hapticsstudio.playback.Device
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A screen of [width] by [height] dp, at the size text is set to. */
fun atSize(width: Int, height: Int, fontScale: Float = 1f, run: () -> Unit) {
  try {
    Device.shell("wm density 320")
    Device.shell("wm size ${2 * width}x${2 * height}")
    Device.shell("settings put system font_scale $fontScale")
    Thread.sleep(1500)
    run()
  } finally {
    Device.shell("settings delete system font_scale")
    Device.shell("wm size reset")
    Device.shell("wm density reset")
    Thread.sleep(1500)
  }
}

/** The frames on the screen: inside it, apart from each other, and large enough to touch. */
class LayoutTest {
  private class Item(val name: String, val frame: Rect, val touched: Boolean)

  /** What can be touched or read, each once: what is inside a control belongs to it. */
  private fun items(): List<Item> {
    val out = mutableListOf<Item>()
    fun add(node: AccessibilityNodeInfo) {
      node.refresh()
      if (!node.isVisibleToUser) return
      val tag = node.viewIdResourceName
      val words = node.text ?: node.contentDescription
      val touched = node.isClickable || node.isCheckable
      // The ground of a sheet or of a list may be tapped and holds the rest; so does its scrim.
      val ground = tag == "list" || tag == null && touched && node.childCount > 1
      val control = (touched || tag == "dial") && !ground && words?.toString() != "Close sheet"
      if (control || !node.text.isNullOrEmpty()) {
        out.add(Item(tag ?: words.toString(), Ui.bounds(node), touched))
      }
      if (!control) for (i in 0 until node.childCount) node.getChild(i)?.let(::add)
    }
    add(Ui.nodes().first())
    return out
  }

  private fun AccessibilityNodeInfo.can(action: AccessibilityNodeInfo.AccessibilityAction) =
      action in actionList

  private val on = AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD
  private val back = AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD

  private fun scrollers() = Ui.nodes().filter { it.isScrollable || it.can(on) || it.can(back) }

  private fun forward() = Ui.nodes().firstOrNull { it.can(on) }

  /** The frames once nothing moves: a panel slides in. */
  private fun still(): List<Item> {
    var last = emptyList<Item>()
    Device.until("the screen to stand still", 10_000) {
      val now = items()
      Thread.sleep(200)
      val same = now.map { it.frame } == last.map { it.frame }
      last = now
      same && now.isNotEmpty()
    }
    return last
  }

  /**
   * Whether a frame reaches over an edge of a scroller, or is what is left of a touch target beyond
   * it: it is whole once scrolled to.
   */
  private fun cut(frame: Rect, edges: List<Rect>): Boolean {
    val smallest = (48 * Ui.density).toInt() - 1
    return edges.any {
      val beyond =
          frame.height() < smallest &&
              (frame.top in it.bottom..it.bottom + smallest ||
                  frame.bottom in it.top - smallest..it.top)
      frame.left < it.right &&
          frame.right > it.left &&
          (frame.top <= it.top && frame.bottom > it.top ||
              frame.bottom >= it.bottom && frame.top < it.bottom ||
              beyond)
    }
  }

  @SuppressLint("InternalInsetResource", "DiscouragedApi")
  private fun bar(): Int {
    val resources = Device.context.resources
    return resources.getDimensionPixelSize(
        resources.getIdentifier("status_bar_height", "dimen", "android"))
  }

  /** After a scroll only what scrolls is looked at again: the rest was, and rows reach under it. */
  private fun frames(state: String, scrolled: Boolean = false) {
    val screen = Ui.bounds(Ui.nodes().first())
    val smallest = (48 * Ui.density).toInt() - 1
    val all = still()
    val edges = scrollers().map(Ui::bounds)
    for (item in all) {
      assertTrue("$state: ${item.name} at ${item.frame} is off $screen", screen.contains(item.frame))
    }
    val items =
        all.filterNot { item ->
          cut(item.frame, edges) || scrolled && edges.none { it.contains(item.frame) }
        }
    for (item in items) {
      assertTrue(
          "$state: ${item.name} at ${item.frame} is under the status bar", item.frame.top >= bar())
    }
    for (item in items.filter { it.touched }) {
      assertTrue(
          "$state: ${item.name} is ${item.frame}, under 48 dp; scrollers $edges",
          item.frame.width() >= smallest && item.frame.height() >= smallest)
    }
    for ((i, one) in items.withIndex()) {
      for (other in items.drop(i + 1)) {
        val held = one.frame.contains(other.frame) || other.frame.contains(one.frame)
        assertTrue(
            "$state: ${one.name} ${one.frame} overlaps ${other.name} ${other.frame}",
            held || !Rect.intersects(one.frame, other.frame))
      }
    }
  }

  /** Checks the frames, and again after each scroll to the end. */
  private fun check(state: String) {
    frames(state)
    repeat(6) {
      val more = forward() ?: return
      more.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
      frames("$state, scrolled", scrolled = true)
    }
  }

  /** [fits] says that Play does not scroll. */
  private fun everyState(width: Int, height: Int, fontScale: Float = 1f, fits: Boolean = true) =
      atSize(width, height, fontScale) {
        val size = "${width}x$height at $fontScale"
        for (mode in listOf("ONESHOT", "SCROLL")) {
          Ui.play("clip" to "rain", "mode" to mode, "noHaptics" to (mode == "SCROLL")) {
            if (fits && mode == "ONESHOT") {
              still()
              val play = Ui.bounds("play")
              assertTrue("$size scrolls", scrollers().none { Ui.bounds(it).contains(play) })
            }
            check("$size $mode")
          }
        }
        Ui.play("phone" to "BUDGET") {
          Ui.activate("simpler")
          Ui.node("phone.OFF")
          check("$size simpler phone")
        }
        if (minOf(width, height) < 600) {
          Ui.play {
            Ui.activate("clipName")
            Ui.node("row.kick")
            check("$size list")
          }
        }
      }

  @Test fun smallPhone() = everyState(375, 667)

  @Test fun thePictures() = everyState(390, 844)

  @Test fun duoFolded() = everyState(466, 678)

  @Test fun duoUnfolded() = everyState(951, 669)

  @Test fun unfolded() = everyState(841, 701)

  @Test fun largestText() = everyState(390, 844, 2f, fits = false)

  @Test fun largestTextOnASmallPhone() = everyState(375, 667, 2f, fits = false)

  @Test fun largestTextUnfolded() = everyState(841, 701, 2f, fits = false)

  @Test
  fun unfoldedTheListStandsBesidePlay() =
      atSize(841, 701) {
        Ui.play { activity ->
          val model = Ui.model(activity)
          val list = Ui.bounds("row.kick")
          val play = Ui.bounds("play")
          assertTrue("$list and $play", list.right <= play.left)
          assertNull(Ui.find("next"))
          assertNull(Ui.find("previous"))
          Ui.tap("clipName")
          Thread.sleep(300)
          assertNull(model.panel)
          Ui.tap("row.gear")
          Device.until("Gear", 10_000) { model.clip?.id == "gear" }
        }
      }

  @Test
  fun unfoldingAndTurningKeepPlaying() =
      Ui.play("clip" to "rain", "mode" to "LOOP") { activity ->
        val model = Ui.model(activity)
        Ui.activate("play")
        Device.until("a start", 10_000) { model.playing != null }
        try {
          atSize(841, 701) {
            Ui.node("row.kick")
            assertEquals(Trigger.PLAY, model.playing)
            Device.shell("wm user-rotation lock 1")
            Thread.sleep(2000)
            Ui.node("row.kick")
            assertEquals(Trigger.PLAY, model.playing)
          }
          Ui.node("next")
          assertEquals(Trigger.PLAY, model.playing)
        } finally {
          Device.shell("wm user-rotation free")
        }
      }

  @Test
  fun unfoldingClosesTheListThatIsBesidePlayThen() =
      Ui.play { activity ->
        val model = Ui.model(activity)
        Ui.tap("clipName")
        Ui.node("done")
        atSize(841, 701) {
          Ui.gone("done")
          assertNull(model.panel)
        }
      }

  @Test
  fun aPhoneStaysUpright() =
      Ui.play { activity ->
        try {
          Device.shell("wm user-rotation lock 1")
          Thread.sleep(1500)
          val screen = Ui.bounds(Ui.nodes().first())
          assertTrue("$screen", screen.height() > screen.width())
        } finally {
          Device.shell("wm user-rotation free")
        }
      }

  /** A play button that moved between the modes would be missed by a thumb that knows its place. */
  @Test
  fun thePlayButtonStaysInPlace() =
      Ui.play("clip" to "rain") {
        val first = Ui.bounds("play")
        for (mode in listOf("HOLD", "LOOP")) {
          Ui.tap("mode.$mode")
          Device.until("$mode", 5000) { Ui.node("mode.$mode").isSelected }
          assertEquals(mode, first, Ui.bounds("play"))
        }
      }
}
