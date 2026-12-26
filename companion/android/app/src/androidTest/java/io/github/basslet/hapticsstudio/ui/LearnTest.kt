/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.activity.BackEventCompat
import io.github.basslet.hapticsstudio.BuildConfig
import io.github.basslet.hapticsstudio.playback.Device
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Learn, Settings and This phone, driven as a screen reader and a finger drive them. */
class LearnTest {
  private fun until(what: String, done: () -> Boolean) = Device.until(what, 10_000, done)

  private fun says(text: String) = until("\"$text\"") { Ui.says(text) }

  /** To the step [number] of the basics. */
  private fun step(number: Int) {
    Ui.activate("tab.learn")
    Ui.activate("learn.basics")
    for (at in 2..number) {
      Ui.activate("next")
      says("$at of 5")
    }
  }

  @Test
  fun aLessonIsPlayedToItsEndAndHasNoTabs() =
      Ui.play { activity ->
        val model = Ui.model(activity)
        step(2)
        assertNull(Ui.find("tab.learn"))
        Ui.activate("play.subtle")
        until("a start") { model.playing == Trigger.LESSON }
        assertEquals("subtle", model.stagedId)
        Ui.activate("next")
        until("quiet") { model.playing == null }
        for (at in 4..5) {
          says("${at - 1} of 5")
          Ui.activate("next")
        }
        says("5 of 5")
        Ui.reads("next", "Done")
        Ui.activate("next")
        Ui.node("tab.learn")
        Ui.node("learn.tips")
      }

  @Test
  fun aLessonPlayAndTheLessonAgainLeaveTheStepWhole() =
      Ui.play { activity ->
        val model = Ui.model(activity)
        step(1)
        Ui.activate("back")
        Ui.activate("tab.play")
        Ui.reads("play", "Play")
        step(1)
        Ui.activate("play")
        until("a start") { model.playing == Trigger.LESSON }
        assertEquals("kick", model.stagedId)
      }

  @Test
  fun aBackGestureThatIsLetGoLeavesTheStepAsItWas() =
      Ui.play { activity ->
        step(2)
        activity.onActivity {
          val back = it.onBackPressedDispatcher
          back.dispatchOnBackStarted(BackEventCompat(0f, 500f, 0f, BackEventCompat.EDGE_LEFT))
          back.dispatchOnBackProgressed(BackEventCompat(200f, 500f, 0.6f, BackEventCompat.EDGE_LEFT))
          back.dispatchOnBackCancelled()
        }
        Thread.sleep(500)
        says("2 of 5")
        Ui.node("play.strong")
        Ui.node("play.subtle")
        Ui.node("next")
        assertNull(Ui.find("tab.learn"))
        Device.shell("input keyevent KEYCODE_BACK")
        says("1 of 5")
        Device.shell("input keyevent KEYCODE_BACK")
        Ui.node("learn.basics")
      }

  @Test
  fun withoutHapticsAStepSaysSoAndItsButtonsStillShowWhatItIsAbout() =
      Ui.play("noHaptics" to true) { activity ->
        val model = Ui.model(activity)
        step(2)
        says("This device has no haptics, so there is nothing to feel here.")
        Ui.activate("play.strong")
        until("the bars") { model.lit?.clip?.id == "strong" }
        Ui.activate("back")
        says("1 of 5")
        // Kick has a sound.
        says("No haptics on this device, only sound.")
        Ui.activate("back")
        Ui.activate("tab.settings")
        Ui.activate("thisPhone")
        says("This device has no haptics.")
        says("Vibrator")
        assertNull(Ui.find("tap"))
        for (row in listOf("Strength control", "Resonance", "Output by frequency")) {
          assertTrue(row, !Ui.says(row))
        }
      }

  @Test
  fun aPhoneThatPlaysNoFrequencySaysSoWhereAStepIsAboutIt() =
      Ui.play("noFrequency" to true) {
        step(3)
        assertTrue(!Ui.says("No frequency on this phone: the two feel alike."))
        Ui.activate("next")
        says("No frequency on this phone: the two feel alike.")
      }

  @Test
  fun thisPhoneTapsAndSaysWhatTheSystemReports() =
      Ui.play { activity ->
        val model = Ui.model(activity)
        Ui.activate("tab.settings")
        Ui.activate("thisPhone")
        Ui.reads("tap", "Play, Test tap")
        Ui.activate("tap")
        until("the tap") { model.playing == Trigger.LESSON }
        assertEquals(TEST_TAP, model.stagedId)
        says("Model")
        says("Vibrator")
        Ui.activate("back")
        Ui.node("thisPhone")
        assertNull(model.playing)
      }

  @Test
  fun theFirstScreenIsShownAgainAndLeadsBack() =
      Ui.play("clip" to "gear", "mode" to "SCROLL") { activity ->
        val model = Ui.model(activity)
        Ui.activate("tab.settings")
        Ui.activate("again")
        Ui.reads("welcome.next", "Skip")
        Ui.activate("play")
        until("the demo") { model.playing == Trigger.LESSON }
        Ui.reads("welcome.next", "Continue")
        Ui.activate("welcome.next")
        Ui.activate("welcome.demos")
        Ui.node("again")
        assertEquals("gear", model.clip?.id)
        assertNull(model.playing)
      }

  @Test
  fun aPairedPhoneGetsNoChoiceAfterTheFirstScreen() =
      Ui.play("desktop" to "paired") {
        Ui.reads("connect", "MacBook Pro")
        Ui.activate("tab.settings")
        Ui.activate("again")
        Ui.activate("welcome.next")
        Ui.node("again")
      }

  @Test
  fun theLicencesOpenAndTheVersionIsTheBuilds() =
      Ui.play {
        Ui.activate("tab.settings")
        says(BuildConfig.VERSION_NAME)
        Ui.activate("licences")
        Ui.activate("licence.licences/androidx.txt")
        until("the text") { Ui.find("licence.text")?.text?.contains("Apache License") == true }
        Ui.activate("back")
        Ui.node("licence.LICENSE")
        Ui.activate("back")
        Ui.node("licences")
      }

  /** Every screen once with Tab and Enter: a focus group above the focus ends the app. */
  @Test
  fun aKeyboardGoesThroughEveryScreen() =
      Ui.play {
        fun enter(tag: String) {
          Ui.tabTo(tag)
          Device.shell("input keyevent KEYCODE_ENTER")
          Thread.sleep(500)
        }
        enter("tab.learn")
        enter("learn.basics")
        enter("next")
        enter("play.strong")
        for (arrow in listOf("DPAD_RIGHT", "DPAD_LEFT", "DPAD_DOWN", "DPAD_UP", "TAB")) {
          Device.shell("input keyevent KEYCODE_$arrow")
        }
        enter("back")
        enter("back")
        enter("learn.own")
        enter("back")
        enter("tab.settings")
        enter("thisPhone")
        enter("tap")
        enter("back")
        enter("licences")
        enter("licence.LICENSE")
        enter("back")
        enter("back")
        enter("computer")
        Ui.node("continue")
      }
}
