/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.content.Context
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.github.basslet.hapticsstudio.MainActivity
import io.github.basslet.hapticsstudio.desktop.ConnectionState
import io.github.basslet.hapticsstudio.desktop.DesktopModel
import io.github.basslet.hapticsstudio.playback.Device
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The first start, the way to a computer and Play while paired, over a made-up desktop. */
class ConnectTest {
  @get:Rule val screen = PhoneScreen()

  // Long: an emulator under load is slow.
  private fun until(what: String, done: () -> Boolean) = Device.until(what, 30_000, done)

  private fun says(text: String) = until("the words $text") { Ui.says(text) }

  private fun state(activity: ActivityScenario<MainActivity>): ConnectionState {
    var state: ConnectionState? = null
    activity.onActivity { state = ViewModelProvider(it)[DesktopModel::class.java].desktop.state.value }
    return state!!
  }

  /** Whether Play names the computer and its clips are there. */
  private fun paired() {
    until("the project") { Ui.find("clipName")?.let(Ui::words)?.contains("drawer_open") == true }
    Ui.reads("connect", "MacBook Pro")
    says("Objects")
  }

  @Test
  fun theFirstStartLetsAClipBeFeltAndNeverComesBack() {
    Ui.play("welcomed" to false) { activity ->
      val model = Ui.model(activity)
      Ui.reads("welcome.next", "Skip")
      Ui.reads("play", "Play, Rowing")
      Ui.activate("play")
      until("a start") { model.playing == Trigger.LESSON }
      Ui.reads("welcome.next", "Continue")
      Ui.tap("welcome.next")
      Ui.node("welcome.connect")
      assertNull(model.playing)
      assertEquals(ConnectionState.Idle, state(activity))
      Ui.tap("welcome.demos")
      Ui.node("tab.play")
      Ui.reads("clipName", "Kick")
    }
    // Without the argument that skips it, as an update or a restart finds it.
    Ui.play("welcomed" to "kept", keep = true) {
      Ui.node("connect")
      assertNull(Ui.find("welcome.next"))
    }
  }

  @Test
  fun aSilentPhoneIsAskedToTurnUpTheVolumeAndCanStillPress() =
      Ui.play("welcomed" to false, "volumeOff" to true) { activity ->
        // Taken before the clip plays: asking the activity waits until it is idle, which a ring
        // that moves is not.
        val model = Ui.model(activity)
        says("Your volume is off. Turn it up with the side buttons to hear the clip too.")
        Ui.activate("play")
        until("a start") { model.playing == Trigger.LESSON }
      }

  @Test
  fun theWayFromTheFirstStartToPairedPlayAndBack() =
      Ui.play("welcomed" to false) { activity ->
        Ui.tap("welcome.next")
        Ui.tap("welcome.connect")
        Ui.node("continue")
        assertEquals("the network before Continue", ConnectionState.Idle, state(activity))
        Ui.tap("continue")
        Ui.tap("computer.MacBook Pro")
        Ui.type("code", "0000")
        Ui.tap("submit")
        Ui.reads("problem", "That code is not right. Type it again.")
        // Also the second one is spoken, though the line stays as it is.
        Ui.type("code", "1111")
        val refused = announced { Ui.tap("submit") }
        assertEquals("That code is not right. Type it again.", refused)
        // At once, with no step between.
        Ui.type("code", "4827")
        Ui.tap("submit")
        paired()
        Ui.tap("connect")
        Ui.reads("status", "Connected")
        Ui.reads("panel", "Objects, 7 clips")
        Ui.reads("panel", "192.168.1.20")
        // By action, not by place: a finger can miss a panel that is still sliding.
        Ui.activate("disconnect")
        Ui.reads("status", "Not connected")
        Ui.activate("done")
        Ui.gone("panel")
        Ui.reads("connect", "Connect")
        Ui.reads("clipName", "Kick")
        // Paired, so the panel, and no code.
        Ui.tap("connect")
        // The panel before had the same button: ask the one that is there now, until it takes.
        until("a connection") {
          val again = Ui.find("again")?.also { it.refresh() }
          again?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
          state(activity).isConnected
        }
        Ui.reads("status", "Connected")
      }

  @Test
  fun notNowLeavesThePhoneAsItWas() =
      Ui.play { activity ->
        Ui.tap("connect")
        Ui.tap("notNow")
        Ui.node("tab.play")
        assertEquals(ConnectionState.Idle, state(activity))
      }

  @Test
  fun nothingFoundNamesTheNextStepAndAWrongAddressStays() =
      Ui.play("desktop" to "nothing") {
        Ui.tap("connect")
        Ui.tap("continue")
        says("No computer found")
        says("Look again")
        Ui.tap("type")
        Ui.type("address", "http://studio")
        Ui.tap("submit")
        Ui.reads("problem", "Type only a name or an address")
        Ui.reads("address", "http://studio")
      }

  @Test
  fun leavingTheAppStopsLooking() =
      Ui.play("desktop" to "nothing") { activity ->
        Ui.tap("connect")
        Ui.tap("continue")
        until("a search") { state(activity) is ConnectionState.Looking }
        activity.moveToState(Lifecycle.State.CREATED)
        assertEquals(ConnectionState.Idle, state(activity))
        activity.moveToState(Lifecycle.State.RESUMED)
        until("a search again") { state(activity) is ConnectionState.Looking }
        Ui.tap("close")
        until("no search") { state(activity) == ConnectionState.Idle }
      }

  @Test
  fun aRefusalLeadsToTheSettingsOfThePhone() =
      Ui.play("desktop" to "refused") {
        Ui.tap("connect")
        Ui.tap("continue")
        Ui.tap("computer.MacBook Pro")
        says("Network access is off")
        Ui.node("openSettings")
        Ui.tap("toDemos")
        Ui.node("tab.play")
      }

  @Test
  fun noAnswerOffersAnotherTry() =
      Ui.play("desktop" to "unreachable") {
        Ui.tap("connect")
        Ui.tap("continue")
        Ui.tap("computer.MacBook Pro")
        says("MacBook Pro did not answer.")
        Ui.node("tryAgain")
        Ui.node("type")
      }

  @Test
  fun aPairedPhoneConnectsByItselfAndSettingsOpensThePanel() {
    Ui.play("desktop" to "paired") { paired() }
    Ui.play("desktop" to "paired", keep = true) { activity ->
      paired()
      Ui.tap("tab.settings")
      Ui.reads("computer", "MacBook Pro Connected")
      Ui.tap("computer")
      Ui.reads("status", "Connected")
      assertEquals(Panel.CONNECT, Ui.model(activity).panel)
      // Back closes it.
      Device.shell("input keyevent KEYCODE_BACK")
      Ui.gone("panel")
      Ui.node("computer")
    }
  }

  @Test
  fun thePanelOverPlayStopsTheClipAndHidesWhatIsUnderIt() =
      // In Loop: a clip that ends by itself would tell nothing.
      Ui.play("desktop" to "paired", "mode" to "LOOP") { activity ->
        paired()
        val model = Ui.model(activity)
        Ui.activate("play")
        until("a start") { model.playing == Trigger.PLAY }
        Ui.activate("connect")
        Ui.node("panel")
        assertNull(model.playing)
        until("Play to be out of reach") { Ui.nodes(fresh = true).none { it.viewIdResourceName == "play" } }
      }

  /**
   * Opens the panel and makes [gesture] on it until it closes: the panel slides in, and under load
   * a finger can come before it has arrived.
   */
  private fun closes(how: String, gesture: () -> Unit) {
    Ui.activate("connect")
    Ui.node("panel")
    until("$how to close the panel") {
      if (Ui.find("panel") == null) return@until true
      gesture()
      Thread.sleep(500)
      false
    }
  }

  @Test
  fun aSwipeUpOrATapBesideItClosesThePanel() =
      Ui.play("desktop" to "paired") {
        paired()
        // Not past the top of the screen.
        closes("a swipe up") {
          if (Ui.find("status") != null) Ui.swipe("status", 0f, -100 * Ui.density)
        }
        // Low on the screen, far below the panel.
        closes("a tap beside it") {
          val screen = Ui.bounds(Ui.nodes().first())
          Ui.Finger(screen.exactCenterX(), screen.bottom - 80 * Ui.density).up()
        }
      }

  @Test
  fun aLostConnectionIsSaidAboveTheClipsThatStillPlay() =
      Ui.play("desktop" to "lost") { activity ->
        paired()
        says("Connection lost. Clips still play.")
        Ui.reads("connect", "Not connected")
        val model = Ui.model(activity)
        Ui.activate("play")
        until("a start") { model.playing == Trigger.PLAY }
        Ui.tap("connect")
        Ui.reads("status", "Connection lost. Trying again.")
      }

  @Test
  fun theCodeButtonWaitsForFourDigits() =
      Ui.play("desktop" to "new") {
        Ui.tap("connect")
        Ui.tap("continue")
        Ui.tap("computer.MacBook Pro")
        Ui.type("code", "48")
        until("a button that waits") { !Ui.node("submit").also { it.refresh() }.isEnabled }
        Ui.type("code", "4827")
        until("a button that takes a press") { Ui.node("submit").also { it.refresh() }.isEnabled }
      }

  @Test
  fun anOlderDesktopAProjectWithoutClipsAndAClipWithoutHaptics() {
    Ui.play("desktop" to "older") {
      paired()
      says("Update the app on your computer.")
    }
    Ui.play("desktop" to "noclips") {
      says("No clips yet")
      says("Add a clip to this project on your computer.")
    }
    Ui.play("desktop" to "empty") {
      Ui.reads("length", "no haptics yet")
      Ui.reads("play", "no haptics yet")
    }
  }

  /** The seconds count on, and neither the ring nor the screen is made anew for them. */
  @Test
  fun theAgeOfAnEditCountsByItselfAndNoControlSaysIt() =
      Ui.play("desktop" to "paired") { activity ->
        paired()
        val model = Ui.model(activity)
        val line = { Ui.node("length").also { it.refresh() }.text.toString() }
        until("the age") { "updated" in line() }
        var drawn = -1
        var composed = -1
        // At rest: a whole second goes by with no drawing.
        until("a ring at rest") {
          val before = drawn
          activity.onActivity {
            drawn = model.ringDraws
            composed = model.playCompositions
          }
          (before == drawn).also { if (!it) Thread.sleep(1000) }
        }
        val spoken = { Ui.node("length").also { it.refresh() }.contentDescription.toString() }
        val first = spoken()
        repeat(2) {
          val before = line()
          until("the age to count") { line() != before }
        }
        // What a screen reader stands on stays as it is.
        assertEquals(first, spoken())
        activity.onActivity {
          assertEquals("ring", drawn, model.ringDraws)
          assertEquals("screen", composed, model.playCompositions)
        }
        assertFalse("updated" in Ui.words(Ui.node("play").also { it.refresh() }))
        Ui.tap("clipName")
        val row = Ui.node("row.drawer_open").also { it.refresh() }
        assertEquals("Updated", row.stateDescription?.toString())
        assertFalse(Ui.words(row), "ago" in Ui.words(row))
        Ui.activate("done")
        Ui.gone("row.drawer_open")
        Ui.tap("connect")
        val age = { Ui.hidden("age").also { it.refresh() } }
        val said = age().contentDescription.toString()
        repeat(2) {
          val before = age().text.toString()
          until("the age in the panel to count") { age().text.toString() != before }
        }
        assertEquals(said, age().contentDescription.toString())
      }

  // The app announces with the type that is deprecated, as `DesktopModel` says why.
  @Suppress("DEPRECATION")
  private fun announced(by: () -> Unit) =
      InstrumentationRegistry.getInstrumentation()
          .uiAutomation
          .executeAndWaitForEvent(
              { by() }, { it.eventType == AccessibilityEvent.TYPE_ANNOUNCEMENT }, 30_000)
          .text
          .joinToString()

  @Test
  fun aChangeOfTheConnectionIsAnnounced() =
      Ui.play("desktop" to "paired") {
        paired()
        Ui.tap("connect")
        Ui.node("disconnect")
        assertEquals("Disconnected", announced { Ui.activate("disconnect") })
      }

  @Test
  fun whatWasKeptAndCannotBeReadDoesNotStopTheStart() {
    Ui.forget()
    val keep = { name: String -> Device.context.getSharedPreferences(name, Context.MODE_PRIVATE).edit() }
    keep("app").putString("welcomed", "yes").commit()
    keep("computer").putInt("name", 1).putString("port", "x").putString("disconnected", "no").commit()
    Ui.play("welcomed" to false, keep = true) { activity ->
      assertEquals(ConnectionState.Idle, state(activity))
    }
    Ui.forget()
  }

  @Test
  fun turningThePhoneKeepsTheWayInAndWhatWasTyped() =
      atSize(841, 701) {
        Ui.play("desktop" to "nothing") {
          Ui.tap("connect")
          Ui.tap("continue")
          Ui.tap("type")
          Ui.type("address", "studio")
          turned { Ui.reads("address", "studio") }
        }
      }
}
