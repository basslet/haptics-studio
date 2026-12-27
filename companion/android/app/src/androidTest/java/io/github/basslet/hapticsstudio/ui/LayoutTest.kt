/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.graphics.Rect
import android.view.WindowInsets
import android.view.WindowManager
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import io.github.basslet.hapticsstudio.playback.Device
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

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
    Ui.nodes().firstOrNull()?.let(::add)
    return out
  }

  private fun AccessibilityNodeInfo.can(action: AccessibilityNodeInfo.AccessibilityAction) =
      action in actionList

  private val on = AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD
  private val back = AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD

  private fun scrollers() = Ui.nodes(fresh = true).filter { it.isScrollable || it.can(on) || it.can(back) }

  /** The dial offers the same action, which turns it. */
  private fun forward() =
      Ui.nodes(fresh = true).firstOrNull { it.can(on) && it.viewIdResourceName != "dial" }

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

  private fun bar() =
      Device.context
          .getSystemService(WindowManager::class.java)
          .maximumWindowMetrics
          .windowInsets
          .getInsets(WindowInsets.Type.statusBars())
          .top

  /** After a scroll only what scrolls is looked at again: the rest was, and rows reach under it. */
  private fun frames(state: String, scrolled: Boolean = false) {
    val screen = Ui.bounds(Ui.root())
    val smallest = (48 * Ui.density).toInt() - 1
    val all = still()
    val edges = scrollers().map(Ui::bounds)
    // The panel's scroller tells its frame with the padding for the status bar, where nothing shows.
    if (scrolled) edges.forEach { it.top = maxOf(it.top, bar()) }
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

  /** The words of the dial are drawn whole, in the middle of the ring or else below it. */
  private fun readout(state: String) {
    for (tag in listOf("dial.value", "dial.unit")) {
      Device.until("$state: $tag whole", 10_000) { Ui.whole(Ui.hidden(tag)) == true }
      val words = Ui.hidden(tag)
      val ring = Ui.bounds("dial")
      val box = Ui.bounds(words.also { it.refresh() })
      // The ring is as high as wide; the screen may cut its frame off at the bottom.
      val side = ring.width()
      val middle =
          Rect(
              ring.left + side / 4, ring.top + side * 3 / 10,
              ring.right - side / 4, ring.top + side * 7 / 10 + 1)
      assertTrue("$state: $tag $box on the ring $ring", middle.contains(box) || box.top >= ring.bottom - 1)
      assertTrue("$state: the ring is $ring", ring.width() >= (160 * Ui.density).toInt() - 1)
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
            if (mode == "SCROLL") readout("$size before a turn")
            check("$size $mode")
          }
        }
        for (noHaptics in listOf(false, true)) {
          val turned = arrayOf("mode" to "SCROLL", "gripDeg" to 330, "gapMs" to 120)
          Ui.play("clip" to "rain", "noHaptics" to noHaptics, *turned) {
            readout("$size turned, note $noHaptics")
          }
        }
        Ui.play("phone" to "BUDGET") {
          Ui.activate("simpler")
          Ui.node("phone.OFF")
          check("$size simpler phone")
          // A changed setting brings Reset.
          Ui.activate("method.ONOFF")
          Ui.node("reset")
          check("$size changed simpler phone")
        }
        if (minOf(width, height) < 600) {
          Ui.play {
            Ui.activate("clipName")
            Ui.node("row.kick")
            check("$size list")
          }
        }
      }

  /** Every letter of every line, each scrolled to. */
  private fun wholeWords(state: String) {
    fun lines() = Ui.nodes(hidden = true).filter { !it.text.isNullOrEmpty() && !it.isEditable }
    // A clip's name is as long as it is: the made-up ones, with "_", stand for any.
    val shown = still().map { it.frame }
    val texts = lines().filter { Ui.bounds(it) in shown }.map { it.text.toString() }
    for (text in texts.filterNot { '_' in it }) {
      // A line that counts may change while its letters are asked for: its place says which it is.
      val find = { lines().firstOrNull { it.text.toString().replace(Regex("\\d+"), "") == text.replace(Regex("\\d+"), "") } }
      var tries = 0
      Device.until("$state: \"$text\" whole", 30_000) {
        val whole = find()?.let(Ui::whole)
        whole == true || whole == false && ++tries == 4
      }
      assertTrue("$state: \"$text\" is cut off or broken", tries < 4)
    }
  }

  private fun screen(state: String, words: Boolean) {
    if (words) wholeWords(state) else check(state)
  }

  /** A node that is there now, not one the cache still holds of a screen before. */
  private fun there(tag: String) =
      Ui.nodes(fresh = true, hidden = true).firstOrNull { it.viewIdResourceName == tag && it.refresh() }

  /**
   * Scrolls until [tag] is in the tree, and then does [with] it until that is taken: what a scroll
   * has moved away is not there to be found.
   */
  private fun reach(tag: String, with: (AccessibilityNodeInfo) -> Boolean = { it.isVisibleToUser }) {
    var scrolls = 0
    Device.until("$tag on the screen", 30_000) {
      val node = there(tag)
      node?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
      if (node != null && with(node)) return@until true
      val way = if (scrolls++ % 12 < 6) back else on
      Ui.nodes(fresh = true).firstOrNull { it.can(way) }?.performAction(way.id)
      Thread.sleep(300)
      false
    }
  }

  /** A screen reader's tap, also on what the keyboard or a scroll has taken out of view. */
  private fun press(tag: String) = reach(tag) {
    // A screen that has just arrived takes no tap for this long, and says nothing about it.
    Thread.sleep(ViewConfiguration.getDoubleTapTimeout().toLong())
    it.performAction(AccessibilityNodeInfo.ACTION_CLICK)
  }

  private fun arrives(title: String) = Device.until("the screen $title", 30_000) { Ui.says(title) }

  /** The screens of the first start, of the way to a computer and of Play while paired. */
  private fun connecting(width: Int, height: Int, fontScale: Float = 1f, words: Boolean = false) =
      atSize(width, height, fontScale) {
        val size = "${width}x$height at $fontScale"
        Ui.play("welcomed" to false, "volumeOff" to true) {
          screen("$size first start", words)
          press("welcome.next")
          arrives("Feel your clips while you edit")
          screen("$size choice", words)
        }
        Ui.play("desktop" to "new") {
          press("connect")
          arrives("Find your computer")
          screen("$size intro", words)
          press("continue")
          arrives("Your computer")
          screen("$size found", words)
          press("computer.MacBook Pro")
          arrives("Enter the code")
          screen("$size code", words)
          press("back")
          press("type")
          Ui.node("address")
          press("submit")
          reach("problem")
          screen("$size address", words)
        }
        for ((desktop, tag) in listOf("nothing" to "lookAgain", "refused" to "openSettings", "unreachable" to "tryAgain")) {
          Ui.play("desktop" to desktop) {
            press("connect")
            press("continue")
            if (desktop != "nothing") press("computer.MacBook Pro")
            reach(tag)
            screen("$size $desktop", words)
          }
        }
        for (desktop in listOf("older", "lost", "empty", "noclips")) {
          Ui.play("desktop" to desktop) {
            Ui.reads("connect", "MacBook Pro")
            if (desktop == "lost") {
              reach("note")
            }
            screen("$size $desktop", words)
          }
        }
        Ui.play("desktop" to "paired") {
          Ui.reads("connect", "MacBook Pro")
          Ui.reads("length", "updated")
          screen("$size paired", words)
          press("connect")
          Ui.node("panel")
          screen("$size panel", words)
          press("done")
          Ui.gone("panel")
          press("tab.settings")
          // Below This phone, where the screen is small or the text large.
          reach("computer")
          screen("$size settings", words)
          if (minOf(width, height) < 600) {
            press("tab.play")
            press("clipName")
            Ui.node("row.drawer_open")
            screen("$size project's list", words)
          }
        }
      }

  /** Learn, Settings and every screen behind them; each control is scrolled to. */
  private fun learning(width: Int, height: Int, fontScale: Float = 1f, words: Boolean = false) =
      atSize(width, height, fontScale) {
        val size = "${width}x$height at $fontScale"
        // A step arrives at its top, where its place in the lesson is.
        fun at(step: String) = Device.until("$size: step $step", 30_000) { Ui.says(step) }
        for ((extra, lesson, count) in
            listOf(
                Triple("uiTest", "basics", 5),
                Triple("uiTest", "tips", 4),
                Triple("noHaptics", "basics", 5),
                Triple("noFrequency", "basics", 5))) {
          Ui.play(extra to true) {
            press("tab.learn")
            if (extra == "uiTest" && lesson == "basics") screen("$size learn", words)
            press("learn.$lesson")
            for (step in 1..count) {
              at("$step of $count")
              screen("$size $extra $lesson $step", words)
              reach("next")
              if (step < count) press("next")
            }
          }
        }
        Ui.play {
          press("tab.learn")
          press("learn.own")
          reach("own.open")
          screen("$size make your own", words)
          press("back")
          press("tab.settings")
          reach("licences")
          screen("$size settings", words)
          press("thisPhone")
          reach("tap")
          screen("$size this phone", words)
          press("back")
          press("licences")
          reach("licence.licences/guava.txt")
          screen("$size licences", words)
          press("licence.LICENSE")
          reach("back")
          if (!words) check("$size a licence")
        }
        Ui.play("noHaptics" to true) {
          press("tab.settings")
          press("thisPhone")
          at("This device has no haptics.")
          screen("$size this phone without haptics", words)
        }
      }

  @Test fun learningSmallPhone() = learning(375, 667)

  @Test fun learningAsThePictures() = learning(390, 844)

  @Test fun learningDuoFolded() = learning(466, 678)

  @Test fun learningDuoUnfolded() = learning(951, 669)

  @Test fun learningUnfolded() = learning(841, 701)

  @Test fun learningSmallPhoneWithLargestText() = learning(375, 667, 2f)

  @Test fun learningNarrowWithLargestText() = learning(320, 568, 2f)

  // Where a word breaks depends on the width alone: on a screen so tall nothing has to scroll.
  @Test fun lessonsKeepWordsWholeOnANarrowScreen() = learning(320, 1800, 2f, words = true)

  @Test
  fun unfoldedLearnAndSettingsStayOneColumn() =
      atSize(951, 669) {
        Ui.play {
          val widest = (561 * Ui.density).toInt()
          Ui.activate("tab.learn")
          val card = Ui.bounds("learn.basics")
          assertTrue("$card", card.width() <= widest)
          assertEquals(card.left, Ui.bounds("learn.tips").left)
          Ui.activate("tab.settings")
          val row = Ui.bounds("thisPhone")
          assertTrue("$row", row.width() <= widest)
        }
      }

  @Test fun connectingSmallPhone() = connecting(375, 667)

  @Test fun connectingAsThePictures() = connecting(390, 844)

  @Test fun connectingDuoFolded() = connecting(466, 678)

  @Test fun connectingDuoUnfolded() = connecting(951, 669)

  @Test fun connectingUnfolded() = connecting(841, 701)

  @Test fun connectingNarrowWithLargestText() = connecting(320, 568, 2f)

  @Test fun connectingSmallPhoneWithLargestText() = connecting(375, 667, 2f)

  // Where a word breaks depends on the width alone: on a screen so tall nothing has to scroll.
  @Test fun wordsAreWholeAtTheLargestTextOnANarrowScreen() = connecting(320, 1800, 2f, words = true)

  @Test fun wordsAreWholeAtTheLargestTextOnASmallPhone() = connecting(375, 1800, 2f, words = true)

  @Test fun smallPhone() = everyState(375, 667)

  @Test fun thePictures() = everyState(390, 844)

  @Test fun duoFolded() = everyState(466, 678)

  @Test fun duoUnfolded() = everyState(951, 669)

  @Test fun unfolded() = everyState(841, 701)

  @Test fun largestText() = everyState(390, 844, 2f, fits = false)

  @Test fun largestTextOnASmallPhone() = everyState(375, 667, 2f, fits = false)

  @Test fun largestTextUnfolded() = everyState(841, 701, 2f, fits = false)

  /** Too narrow for the words in any ring: they stand below it, whole, and Play scrolls. */
  @Test
  fun wordsThatNoRingHoldsGoBelowIt() =
      atSize(320, 568, 2f) {
        Ui.play("clip" to "switch", "mode" to "SCROLL") {
          // What is off the screen is not there to be read.
          Ui.swipe("clipName", 0f, -400 * Ui.density)
          Thread.sleep(1000)
          readout("320x568 at 2.0")
          assertTrue(Ui.bounds(Ui.hidden("dial.value")).top >= Ui.bounds("dial").bottom)
        }
      }

  @Test
  fun aRingAboveItsWordsTakesTheRoomThereIs() =
      atSize(320, 900, 2f) {
        Ui.play("clip" to "switch", "mode" to "SCROLL") {
          val dial = Ui.bounds("dial")
          assertTrue(Ui.bounds(Ui.hidden("dial.value")).top >= dial.bottom)
          assertTrue("$dial", dial.width() > (SMALLEST_RING.value + 20) * Ui.density)
        }
      }

  @Test
  fun aDragThatStartsUpwardsScrollsThePageAndKeepsTheClip() =
      atSize(375, 667, 2f) {
        Ui.play("clip" to "rain") { activity ->
          val top = Ui.bounds("clipName").top
          Ui.swipe("clipName", -50 * Ui.density, -150 * Ui.density)
          Thread.sleep(1000)
          assertEquals("rain", Ui.model(activity).clip?.id)
          val now = Ui.bounds(Ui.node("clipName").also { it.refresh() }).top
          assertTrue("the page stayed at $now of $top", now < top)
        }
      }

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
        atSize(841, 701) {
          Ui.node("row.kick")
          assertEquals(Trigger.PLAY, model.playing)
          turned {
            Ui.node("row.kick")
            assertEquals(Trigger.PLAY, model.playing)
          }
        }
        Ui.node("play")
        assertEquals(Trigger.PLAY, model.playing)
      }

  /**
   * On an emulator of a foldable, with its own posture. Closing it locks the emulator, which is
   * leaving the app; where a phone goes on with the app, that is the change of size above.
   */
  @Test
  fun halfFoldingThePhoneKeepsPlaying() {
    assumeTrue(Device.context.resources.configuration.smallestScreenWidthDp >= 600)
    // A clip of 30 s that plays on with no finger on the screen.
    Ui.play("testClips" to true, "clip" to "engine") { activity ->
      val model = Ui.model(activity)
      Ui.activate("play")
      Device.until("a start", 10_000) { model.playing != null }
      try {
        for (posture in listOf(HALF_OPENED, OPENED)) {
          Device.shell("cmd device_state state $posture")
          Thread.sleep(2000)
          Ui.node("row.kick")
          assertEquals(Trigger.PLAY, model.playing)
        }
      } finally {
        Device.shell("cmd device_state state reset")
      }
    }
  }

  private companion object {
    const val HALF_OPENED = 1
    const val OPENED = 2
  }

  @Test
  fun unfoldingClosesTheListThatIsBesidePlayThen() =
      atSize(390, 844) {
        Ui.play { activity ->
          val model = Ui.model(activity)
          Ui.tap("clipName")
          Ui.node("done")
          atSize(841, 701) {
            Ui.gone("done")
            assertNull(model.panel)
          }
        }
      }

  @Test
  fun aPhoneStaysUpright() {
    assumeTrue(Device.context.resources.configuration.smallestScreenWidthDp < 600)
    Ui.play {
      turned {
        val screen = Ui.bounds(Ui.nodes().first())
        assertTrue("$screen", screen.height() > screen.width())
      }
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
