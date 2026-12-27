/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.os.VibratorManager
import android.view.ViewConfiguration
import androidx.activity.BackEventCompat
import io.github.basslet.hapticsstudio.BuildConfig
import io.github.basslet.hapticsstudio.playback.Device
import kotlin.math.roundToInt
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

  private val doubleTap = ViewConfiguration.getDoubleTapTimeout().toLong()

  /**
   * Two real touches at one place of [tag], [apart] ms between them, [across] its width. The second
   * says when it touched, so that a slow machine does not make the two further apart.
   */
  private fun twice(tag: String, apart: Long, across: Float = 0.5f) {
    val box = Ui.bounds(tag)
    Thread.sleep(doubleTap)
    val x = box.left + box.width() * across
    val first = Ui.Finger(x, box.exactCenterY())
    val lifted = SystemClock.uptimeMillis()
    first.up()
    Thread.sleep(apart)
    val again = if (apart < doubleTap) lifted + apart else SystemClock.uptimeMillis()
    Ui.Finger(x, box.exactCenterY(), again).up()
    Thread.sleep(1000)
  }

  @Test
  fun aDoubleTapOnNextGoesOneStepAndTwoTapsGoTwo() =
      Ui.play { activity ->
        step(1)
        twice("next", apart = 100)
        says("2 of 5")
        twice("next", apart = doubleTap + 1000)
        says("4 of 5")
        Ui.activate("next")
        says("5 of 5")
        // Where Done is, the cards of Learn have their tabs.
        twice("next", apart = 100, across = 0.15f)
        Ui.node("learn.basics")
        assertEquals(Tab.LEARN, Ui.model(activity).tab)
      }

  @Test
  fun aDoubleTapOnLicencesOpensNoLicenceNobodyChose() =
      Ui.play {
        Ui.activate("tab.settings")
        twice("licences", apart = 100)
        Ui.node("licence.LICENSE")
        assertNull(Ui.find("licence.text"))
      }

  @Test
  fun theWayBackOfMakeYourOwnIsAsHighAsThatOfAStep() =
      Ui.play {
        step(1)
        val ofAStep = Ui.bounds("back").top
        Ui.activate("back")
        Ui.activate("learn.own")
        Ui.node("own.open")
        assertEquals(ofAStep, Ui.bounds("back").top)
      }

  @Test
  fun theBackKeyOnTheFirstScreenShownAgainLeadsToSettingsAndPlayHasItsClip() =
      Ui.play("clip" to "gear") { activity ->
        val model = Ui.model(activity)
        Ui.activate("tab.settings")
        Ui.activate("again")
        Ui.node("welcome.next")
        Device.shell("input keyevent KEYCODE_BACK")
        Ui.node("again")
        Ui.activate("tab.play")
        assertNull("nothing in Play's place", model.clipOf(Trigger.LESSON))
        Ui.activate("play")
        until("a start") { model.playing == Trigger.PLAY }
        assertEquals("gear", model.lit?.clip?.id)
      }

  /** Each value under its name, held against what this test asks the system itself. */
  @Test
  fun thisPhoneShowsWhatTheSystemSaid() =
      Ui.play {
        val vibrator =
            Device.context.getSystemService(VibratorManager::class.java).defaultVibrator
        val resonance =
            if (Build.VERSION.SDK_INT < 34) "Needs Android 14"
            else
                vibrator.resonantFrequency.let {
                  if (it.isNaN()) "Unknown" else "${it.roundToInt()} Hz"
                }
        Ui.activate("tab.settings")
        Ui.activate("thisPhone")
        Ui.node("tap")
        fun value(name: String): String? {
          val lines = Ui.nodes(hidden = true).mapNotNull { it.text?.toString() }
          return lines.getOrNull(lines.indexOf(name) + 1)
        }
        assertEquals("Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT}", value("System"))
        assertEquals(if (vibrator.hasAmplitudeControl()) "Yes" else "No", value("Strength control"))
        assertEquals(resonance, value("Resonance"))
      }

  @Test
  fun thisPhoneReadsAgainWhenBatterySaverIsSwitched() {
    val night = Device.shell("cmd uimode night").substringAfter(": ").trim()
    try {
      // The saver darkens a light system, and a screen built anew would read again by itself.
      Device.shell("cmd uimode night yes")
      // The system saves no battery while it charges.
      Device.shell("cmd battery unplug")
      Device.shell("cmd power set-mode 0")
      Ui.play {
        Ui.activate("tab.settings")
        Ui.activate("thisPhone")
        says("Off")
        Device.shell("cmd power set-mode 1")
        says("On")
      }
    } finally {
      Device.shell("cmd power set-mode 0")
      Device.shell("cmd battery reset")
      Device.shell("cmd uimode night $night")
    }
  }

  @Test
  fun theButtonsOfAPairStayRoundOnAVeryNarrowScreen() =
      atSize(270, 900) {
        Ui.play {
          step(2)
          val (strong, subtle) = Ui.bounds("play.strong") to Ui.bounds("play.subtle")
          for (button in listOf(strong, subtle)) assertEquals("$button", button.width(), button.height())
          assertTrue("$strong $subtle", strong.right < subtle.left)
        }
      }

  @Test
  fun threeButtonsStandInOneRowOnANarrowPhoneWithLargeText() =
      atSize(320, 1100, 2f) {
        Ui.play {
          step(4)
          val buttons = listOf("low", "high", "sweep").map { Ui.bounds("play.$it") }
          for (button in buttons) assertEquals("$button", button.width(), button.height())
          assertEquals("$buttons", 1, buttons.map { it.top }.toSet().size)
          assertTrue("$buttons", buttons.zipWithNext().all { (one, next) -> one.right < next.left })
        }
      }

  /** A caption is in no tree a test reads: a word that broke shows as a second line of letters. */
  @Test
  fun aWordOnAButtonShrinksAndDoesNotBreak() =
      atSize(320, 1100, 2f) {
        Ui.play {
          step(3)
          for (clips in listOf(listOf("constant", "changing"), listOf("low", "high", "sweep"))) {
            Thread.sleep(1000)
            val picture = Ui.screen()
            for (clip in clips) {
              assertEquals(clip, 1, linesOfLetters(picture, Ui.bounds("play.$clip")))
            }
            Ui.activate("next")
          }
        }
      }

  /** How many rows of dark pixels, apart from each other, lie inside the round [button]. */
  private fun linesOfLetters(picture: Bitmap, button: Rect): Int {
    val radius = button.width() * 0.45f
    val dark =
        (button.top until button.bottom).map { y ->
          val dy = y - button.exactCenterY()
          (button.left until button.right).any { x ->
            val dx = x - button.exactCenterX()
            dx * dx + dy * dy < radius * radius && Color.luminance(picture.getPixel(x, y)) < 0.2f
          }
        }
    return dark.indices.count { dark[it] && (it == 0 || !dark[it - 1]) }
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
        assertTrue(!Ui.says("The app plays no frequency on this phone: Low and High feel alike."))
        Ui.activate("next")
        says("The app plays no frequency on this phone: Low and High feel alike.")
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
