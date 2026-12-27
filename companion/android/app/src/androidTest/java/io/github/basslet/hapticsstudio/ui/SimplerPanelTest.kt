/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import io.github.basslet.hapticsstudio.playback.Device
import io.github.basslet.hapticsstudio.playback.SystemMotor
import io.github.basslet.hapticsstudio.units.Method
import io.github.basslet.hapticsstudio.units.Phone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** The panel that simulates a simpler phone. */
class SimplerPanelTest {
  @get:Rule val screen = PhoneScreen()

  private fun until(what: String, done: () -> Boolean) = Device.until(what, 10_000, done)

  // The replacement of isChecked is not there before Android 16.
  @Suppress("DEPRECATION")
  private fun switch(tag: String, checked: Boolean, enabled: Boolean) =
      until("$tag checked $checked, enabled $enabled") {
        val node = Ui.node(tag)
        node.isChecked == checked && node.isEnabled == enabled
      }

  @Test
  fun offShowsWhatItIsForAndOnlyTheClipAsDesigned() =
      Ui.play {
        Ui.activate("simpler")
        Ui.node("play.designed")
        assertNull(Ui.find("play.simpler"))
        assertNull(Ui.find("strength"))
        until("what it is for") {
          Ui.nodes().any { it.text?.startsWith("Pick a phone to feel") == true }
        }
      }

  /**
   * The method row after Off, with High open: a lesson's clip, with no point shorter than the
   * emulator takes, as most demos have.
   */
  private fun offNames(method: String, vararg extras: Pair<String, Any>) =
      Ui.play("phone" to "BUDGET", *extras) { activity ->
        val model = Ui.model(activity)
        activity.onActivity {
          val high = model.library.filter { it.id == "high" }
          model.show(listOf(ClipSection(null, high)), "high")
        }
        Ui.activate("simpler")
        Ui.tap("phone.OFF")
        Ui.reads("method.used", method)
      }

  @Test
  fun offNamesWaveformOnAPhoneWithoutEnvelopes() = offNames("Waveform", "noFrequency" to true)

  @Test
  fun offNamesTheEnvelopeWhereThePhoneTakesOne() {
    assumeTrue(SystemMotor(Device.context).hasFrequency)
    offNames("Envelope")
  }

  @Test
  fun midRangeIsShownAsWhatThisPhoneDoesAlready() =
      Ui.play("noFrequency" to true) {
        Ui.activate("simpler")
        assertFalse(Ui.node("phone.MID_RANGE").isEnabled)
        // The panel slides in, so its words arrive after its first node.
        until("the note") { Ui.says("Mid-range: this is what your phone does.") }
        assertNull(Ui.find("method.ENVELOPE"))
      }

  @Test
  fun aPhoneWithEnvelopesOffersThemAndMidRangeIsOne() =
      Ui.play { activity ->
        Ui.activate("simpler")
        until("Mid-range") { Ui.node("phone.MID_RANGE").isEnabled }
        Ui.tap("phone.MID_RANGE")
        until("Envelope") { Ui.node("method.ENVELOPE").isSelected }
        assertFalse(Ui.says("Mid-range: this is what your phone does."))
        switch("strength", checked = false, enabled = true)
        switch("frequency", checked = false, enabled = true)
        switch("emphasis", checked = false, enabled = false)
        assertTrue(Ui.says("25 to 75 %"))
        assertEquals(Method.ENVELOPE, Ui.model(activity).phones.active?.method)
      }

  @Test
  fun draggingAnEndOfTheRangeChangesIt() =
      Ui.play("phone" to "MID_RANGE") { activity ->
        Ui.activate("simpler")
        val model = Ui.model(activity)
        Ui.node("range").performAction(AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
        val box = Ui.still("range")
        // The lower end stands a quarter along: the finger takes the end it touches.
        val range = Ui.Finger(box.left + box.width() * 0.25f, box.exactCenterY())
        for (along in listOf(0.2f, 0.1f, 0.05f)) {
          range.move(box.left + box.width() * along, box.exactCenterY())
        }
        range.up()
        until("a lower end") { model.phones.active!!.range.first < 20 }
        assertEquals(75, model.phones.active!!.range.last)
      }

  @Test
  fun aMethodFixesWhatItCannotDo() =
      Ui.play { activity ->
        Ui.activate("simpler")
        Ui.tap("phone.BUDGET")
        until("Budget") { Ui.model(activity).phones.selected == Phone.BUDGET }
        until("Waveform") { Ui.node("method.WAVEFORM").isSelected }
        switch("strength", checked = false, enabled = true)
        switch("frequency", checked = true, enabled = false)
        switch("emphasis", checked = false, enabled = true)
        assertFalse(Ui.node("range").isEnabled)
        assertTrue(Ui.says("None"))
        Ui.tap("method.ONOFF")
        until("On/off") { Ui.model(activity).phones.active?.method == Method.ONOFF }
        switch("strength", checked = true, enabled = false)
      }

  @Test
  fun changedSettingsSurviveARestartAndResetBringsOursBack() {
    Ui.play {
      Ui.activate("simpler")
      Ui.tap("phone.BUDGET")
      assertNull(Ui.find("reset"))
      Ui.tap("emphasis")
      switch("emphasis", checked = true, enabled = true)
      Ui.node("reset")
    }
    Ui.play(keep = true) { activity ->
      Ui.reads("simpler", "Like a budget phone")
      assertEquals(true, Ui.model(activity).phones.active?.emphasis)
      Ui.activate("simpler")
      switch("emphasis", checked = true, enabled = true)
      Ui.tap("reset")
      switch("emphasis", checked = false, enabled = true)
      Ui.gone("reset")
      Ui.tap("phone.OFF")
      Ui.tap("done")
      Ui.reads("simpler", "Simulate a simpler phone")
    }
  }

  @Test
  fun bothButtonsPlayOneAtATimeAndClosingStops() =
      Ui.play("clip" to "rain", "phone" to "OLD") { activity ->
        val model = Ui.model(activity)
        Ui.activate("simpler")
        Ui.reads("play.designed", "Play, As designed")
        Ui.reads("play.simpler", "Play, Old")
        Ui.tap("play.designed")
        until("as designed") { model.playing == Trigger.DESIGNED }
        Ui.tap("play.simpler")
        until("the old phone") { model.playing == Trigger.SIMPLER }
        Ui.tap("done")
        until("a stop") { model.playing == null }
      }
}
