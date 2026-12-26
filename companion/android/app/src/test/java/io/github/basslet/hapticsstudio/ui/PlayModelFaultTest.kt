/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.playback.clip
import io.github.basslet.hapticsstudio.ui.theme.Hues
import io.github.basslet.hapticsstudio.units.Column
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.Phone
import io.github.basslet.hapticsstudio.units.PlayEvent
import io.github.basslet.hapticsstudio.units.Point
import io.github.basslet.hapticsstudio.units.Simpler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What an edit, a list that changes, a second finger or an old store does to Play. */
class PlayModelFaultTest {
  private fun Table.edit(vararg lengths: Pair<String, Int>, open: String? = model.clip?.id) =
      model.show(listOf(ClipSection(null, lengths.map { clip(it.first, it.second) })), open)

  @Test
  fun inLoopTheTimeCountsWithinTheTurn() {
    val table = Table(listOf(clip("a", 4000)))
    table.model.mode = Mode.LOOP
    table.press()
    table.rig.advance(9500)
    assertEquals("1.5 of 4.0 s", table.line())
  }

  @Test
  fun theLineThatDoesNotCountStays() {
    val table = Table(listOf(clip("a", 4000)))
    table.press()
    table.rig.advance(1500)
    assertEquals("4.0 s", table.model.lengthLine(TextCases, true, false, counting = false))
  }

  @Test
  fun theRingOfARunningPlayKeepsTheClipItStartedWith() {
    for (edited in listOf(100, 30000)) {
      val table = Table(listOf(clip("a", 2000)))
      table.press()
      table.release()
      val started = table.model.ring(Trigger.PLAY).bars
      table.rig.advance(500)
      table.edit("a" to edited)
      assertEquals("$edited", started, table.model.ring(Trigger.PLAY).bars)
      assertEquals("$edited", "0.5 of 2.0 s", table.line())
      table.rig.advance(1500)
      assertNull("$edited", table.model.playing)
      table.rig.advance(300)
      assertNull("$edited", table.model.elapsed(Trigger.PLAY))
    }
  }

  @Test
  fun theScrollRingHasTheColourOfTheOpenClipAlsoWhileAnOlderOneIsLit() {
    fun of(frequency: Double) =
        clip("a", 2000).let {
          it.copy(shape = it.shape.copy(amplitude = level(1.0), frequency = level(frequency)))
        }
    val table = Table(listOf(of(0.0)))
    table.model.mode = Mode.SCROLL
    table.press()
    table.model.turn(30.0, 1)
    table.model.show(listOf(ClipSection(null, listOf(of(1.0)))), "a")
    assertEquals(Hues.last(), colourOf(table.model))
  }

  private fun level(value: Double) = listOf(Point(0.0, value), Point(2000.0, value))

  @Test
  fun aClipThatIsGoneFromTheListStops() {
    val table = Table(three())
    table.model.mode = Mode.LOOP
    table.press()
    table.rig.take()
    table.edit("b" to 500, "c" to 500, open = "a")
    assertEquals(
        listOf("motor stop a", "sound stop a.wav"), table.rig.take().filter { " stop " in it })
    assertNull(table.model.playing)
    assertEquals("b", table.model.clip?.id)
  }

  @Test
  fun aClipThatLosesItsHapticsWhileItPlaysLeavesNoButtonOn() {
    for (length in listOf(500, 2000)) {
      val table = Table(listOf(clip("a", length)))
      table.press()
      table.release()
      table.edit("a" to 0)
      table.press()
      table.release()
      assertNull("$length", table.model.playing)
      assertNull("$length", table.model.halted)
    }
  }

  @Test
  fun aSecondFingerThatLiftsLeavesTheStoppingOneInPlace() {
    val table = Table(three())
    table.press()
    table.release()
    table.press()
    table.model.send(PlayEvent.Press(2))
    table.model.send(PlayEvent.Release(2))
    assertEquals(Trigger.PLAY, table.model.halted)
    table.release()
    assertNull(table.model.halted)
  }

  @Test
  fun aSecondFingerOnTheRingKeepsTheReadout() {
    val table = Table(listOf(clip("a", 460)))
    table.model.mode = Mode.SCROLL
    table.press()
    table.model.turn(30.0, 1)
    table.rig.advance(120)
    table.model.send(PlayEvent.Press(2))
    table.rig.advance(80)
    table.model.turn(30.0, 1)
    assertEquals(200, table.model.gapMs)
  }

  @Test
  fun hitsStayOnTheMarksWhateverMakesTheRulesAnew() {
    val remade =
        mapOf<String, (Table) -> Unit>(
            "other clip" to { it.model.open("b") },
            "other mode" to {
              it.model.mode = Mode.HOLD
              it.press()
              it.release()
              it.model.mode = Mode.SCROLL
            },
            "edited length" to { it.edit("a" to 900) },
        )
    for ((what, remake) in remade) {
      val table = Table(three())
      table.model.mode = Mode.SCROLL
      table.press()
      table.model.turn(15.0, 1)
      table.release()
      remake(table)
      table.rig.advance(5000)
      table.rig.take()
      table.press()
      table.model.turn(14.0, 1)
      assertEquals(what, emptyList<String>(), table.rig.take())
      table.model.turn(1.0, 1)
      assertTrue(what, table.rig.take().any { it.startsWith("motor play") })
    }
  }

  @Test
  fun aTapWhileTheSoundIsDecodedPlaysWhenItIsReady() {
    val table = Table(three())
    table.rig.decoding.add("a.wav")
    table.press()
    table.release()
    table.rig.take()
    table.rig.waitingForSound.single()()
    assertEquals(listOf("motor play a", "sound play a.wav"), table.rig.take())
  }

  @Test
  fun keptSettingsThatCannotBeReadAreTheStartValues() {
    for (kept in listOf("{}", "{\"method\":\"ONOFF\"}", "no JSON")) {
      val table = Table(three())
      table.kept["simplerPhone"] = Phone.OLD.name
      table.kept["simplerPhone.BUDGET"] = kept
      val phones = table.phones()
      assertEquals(
          kept, Simpler.preset(Phone.BUDGET, Column.WAVEFORM), phones.settings(Phone.BUDGET))
    }
  }
}
