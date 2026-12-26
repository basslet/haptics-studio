/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.MainActivity
import io.github.basslet.hapticsstudio.playback.Device
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The panel of the paired computer, the names of the screens and how the app is opened. */
class PanelTest {
  @get:Rule val screen = PhoneScreen()

  private fun until(what: String, done: () -> Boolean) = Device.until(what, 30_000, done)

  private fun pair() =
      Ui.play("desktop" to "paired") { Ui.reads("clipName", "drawer_open") }

  private fun panel(desktop: String, run: () -> Unit) =
      Ui.play("desktop" to desktop, keep = true) {
        Ui.reads("connect", "MacBook Pro")
        Ui.activate("connect")
        Ui.node("panel")
        run()
      }

  @Test
  fun aPairedComputerThatIsAwayIsNotCalledLostAndAnotherIsOffered() {
    pair()
    Ui.play("desktop" to "unreachable", keep = true) {
      // Kept over the restart: the computer and its name.
      Ui.reads("connect", "MacBook Pro")
      until("the note") { Ui.says("No answer from the computer. Trying again.") }
      Ui.tap("tab.settings")
      Ui.reads("computer", "No answer. Is Haptics Studio open on the computer?")
      Ui.activate("computer")
      Ui.reads("status", "No answer. Is Haptics Studio open on the computer?")
      Ui.node("other")
      Ui.node("disconnect")
    }
  }

  @Test
  fun aRefusedComputerAndOneThatAsksForTheCodeCanStillBeDisconnected() {
    pair()
    panel("refused") {
      Ui.node("openSettings")
      Ui.node("disconnect")
    }
    panel("new") {
      Ui.node("enterCode")
      Ui.node("disconnect")
    }
  }

  @Test
  fun aSwipeThatScrollsThePanelDoesNotCloseIt() =
      atSize(375, 667, 2f) {
        Ui.play("desktop" to "paired") { activity ->
          Ui.reads("connect", "MacBook Pro")
          Ui.activate("connect")
          var top = -1
          until("the panel at rest") {
            val before = top
            top = Ui.bounds(Ui.node("status").also { it.refresh() }).top
            (before == top).also { if (!it) Thread.sleep(200) }
          }
          Ui.swipe("disconnect", 0f, -150 * Ui.density)
          until("a scroll") {
            val status = Ui.find("status")?.also { it.refresh() }
            status == null || Ui.bounds(status).top < top
          }
          assertEquals(Panel.CONNECT, Ui.model(activity).panel)
        }
      }

  private fun focused() = Ui.nodes(fresh = true).any { it.isFocused }

  private fun key(name: String) = Device.shell("input keyevent KEYCODE_$name")

  /** From [tag], by keyboard: the panel opens, and the keys stay in it. */
  private fun openedByKeyboard(tag: String) {
    Ui.tabTo(tag)
    key("ENTER")
    until("the panel to have the keys") { Ui.find("done")?.also { it.refresh() }?.isFocused == true }
    for (name in listOf("TAB", "DPAD_DOWN", "TAB", "DPAD_DOWN", "TAB", "TAB", "DPAD_UP")) {
      key(name)
      // What is under the panel is not in the tree: a focus there is not seen.
      until("the keys in the panel after $name") { focused() }
    }
    key("BACK")
    Ui.gone("panel")
  }

  @Test
  fun aKeyboardOpensThePanelAndStaysInIt() =
      Ui.play("desktop" to "paired") {
        Ui.reads("clipName", "drawer_open")
        openedByKeyboard("connect")
        Ui.tap("tab.settings")
        openedByKeyboard("computer")
      }

  private fun arrives(title: String) =
      until("the screen $title") { Ui.nodes(fresh = true, hidden = true).any { it.paneTitle?.toString() == title } }

  @Test
  fun eachScreenOfTheWayInIsNamedToAScreenReader() {
    Ui.play("desktop" to "nothing") {
      Ui.tap("connect")
      arrives("Find your computer")
      Ui.tap("continue")
      arrives("Your computer")
      // The search ends by itself.
      arrives("No computer found")
    }
    Ui.play("desktop" to "new") {
      Ui.tap("connect")
      Ui.tap("continue")
      Ui.tap("computer.MacBook Pro")
      arrives("Enter the code")
    }
  }

  /** As after an installer's "Open", which starts without the launcher's category. */
  @Test
  fun openedAgainFromTheLauncherItIsTheSameApp() =
      Ui.play {
        key("HOME")
        val app = "${Device.context.packageName}/${MainActivity::class.java.name}"
        Device.shell("am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $app")
        Ui.node("tab.play")
        val started = Regex("Hist +#\\d+: ActivityRecord.*MainActivity")
        val activities = Device.shell("dumpsys activity activities").lines().filter { started in it }
        assertEquals(activities.toString(), 1, activities.size)
      }

  /** Any app can start this one, with whatever it likes beside. */
  @Test
  fun aPortThatIsNoNumberDoesNotStopTheStart() =
      Ui.play("desktopPort" to "9999") { assertTrue(Ui.node("tab.play").isVisibleToUser) }
}
