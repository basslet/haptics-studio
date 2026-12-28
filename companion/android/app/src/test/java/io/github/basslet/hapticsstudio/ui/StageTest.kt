/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.playback.clip
import io.github.basslet.hapticsstudio.units.Emphasis
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.Phone
import io.github.basslet.hapticsstudio.units.PlayEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lesson steps, the test tap and the first screen, with a recorded motor and sound. */
class StageTest {
  private val table = Table(listOf(clip("one", 2000), clip("two", 2000)))
  private val model = table.model
  private val amplitude = LearnRoute.Step(Lesson.BASICS, 1)

  init {
    model.library =
        listOf("strong", "subtle", "three_clicks", "rowing").map { id ->
          val plain = clip(id, 1500, sound = null)
          plain.copy(shape = plain.shape.copy(emphasis = listOf(Emphasis(0.0, 1.0, 1.0))))
        }
  }

  private fun press(id: String) {
    model.stage(id)
    model.send(PlayEvent.Press(), Trigger.LESSON)
    model.send(PlayEvent.Release(), Trigger.LESSON)
  }

  private fun motorCalls() = table.rig.take().filter { it.startsWith("motor") }

  private fun startStep() {
    model.tab = Tab.LEARN
    model.learnPath = listOf(amplitude)
    table.rig.take()
  }

  @Test
  fun theStepsClipsAreReadyBeforeAPress() {
    startStep()
    assertTrue(table.rig.prepared.containsAll(listOf("motor strong", "motor subtle")))
  }

  @Test
  fun aLessonsButtonPlaysItsClipOnceAsDesignedWhateverPlayIsSetTo() {
    model.mode = Mode.LOOP
    model.pick(Phone.BUDGET)
    startStep()
    press("subtle")
    assertEquals(listOf("motor play subtle"), motorCalls())
    assertEquals(Trigger.LESSON, model.playing)
    assertEquals("subtle", model.stagedId)
    assertEquals("as designed", 1, model.ring(Trigger.LESSON).dots.size)
    table.rig.advance(1500)
    assertNull(model.playing)
  }

  /** Held, not tapped: the first is stopped before the press of the second counts. */
  @Test
  fun theOtherButtonStopsTheFirst() {
    startStep()
    press("strong")
    model.stage("subtle")
    model.send(PlayEvent.Press(), Trigger.LESSON)
    assertEquals(
        listOf("motor play strong", "motor stop strong", "motor play subtle"), motorCalls())
  }

  @Test
  fun everyWayOutOfAStepStopsTheClip() {
    val ways =
        listOf<Pair<String, () -> Unit>>(
            "next" to { model.learnPath = model.learnPath + LearnRoute.Step(Lesson.BASICS, 2) },
            "done" to { model.learnPath = emptyList() },
            "tab" to { model.tab = Tab.PLAY },
            "background" to { model.leave() })
    for ((name, way) in ways) {
      startStep()
      press("strong")
      table.rig.take()
      way()
      assertEquals(name, listOf("motor stop strong"), motorCalls())
      assertNull(name, model.playing)
      assertNull(name, model.lit)
      model.learnPath = emptyList()
      model.tab = Tab.PLAY
    }
  }

  @Test
  fun thisPhoneHasItsTapAndLeavingStopsIt() {
    model.tab = Tab.SETTINGS
    model.settingsPath = listOf(SettingsRoute.Phone)
    press("three_clicks")
    assertEquals(listOf("motor play three_clicks"), motorCalls())
    model.settingsPath = emptyList()
    assertEquals(listOf("motor stop three_clicks"), motorCalls())
  }

  @Test
  fun aStepLeftForPlayIsWholeAgain() {
    startStep()
    model.tab = Tab.PLAY
    table.press()
    assertEquals(listOf("motor play one"), motorCalls())
    table.release()
    model.tab = Tab.LEARN
    table.rig.take()
    press("subtle")
    assertEquals(listOf("motor play subtle"), motorCalls())
  }

  @Test
  fun aScreenThatHasJustArrivedTakesNoTapForTheLengthOfADoubleTap() {
    val first = LearnRoute.Step(Lesson.BASICS, 0)
    fun tooSoonThenInTime(tap: () -> Unit, taken: () -> Boolean) {
      table.rig.advance(model.doubleTapMs - 1)
      tap()
      assertEquals("too soon", false, taken())
      table.rig.advance(1)
      tap()
      assertEquals("in time", true, taken())
    }
    model.push(first)
    assertEquals(listOf(first), model.learnPath)
    tooSoonThenInTime({ model.push(amplitude) }) { model.learnPath == listOf(first, amplitude) }
    tooSoonThenInTime({ model.done() }) { model.learnPath.isEmpty() }
    tooSoonThenInTime({ model.push(SettingsRoute.Licences) }) {
      model.settingsPath == listOf(SettingsRoute.Licences)
    }
  }

  @Test
  fun aTapCountsFromWhenTheFingerTouchedHoweverLateItIsWorkedOff() {
    model.push(LearnRoute.Step(Lesson.BASICS, 0))
    model.touchedAt = table.rig.now + model.doubleTapMs - 1
    table.rig.advance(5000)
    model.push(amplitude)
    assertEquals("touched too soon", 1, model.learnPath.size)
    model.touchedAt = table.rig.now
    model.push(amplitude)
    assertEquals(2, model.learnPath.size)
  }

  /** The first screen plays its demo once, whatever Play is set to and whatever it has open. */
  @Test
  fun theFirstScreenPlaysItsDemo() {
    for (mode in listOf(Mode.ONESHOT, Mode.LOOP, Mode.SCROLL)) {
      for (open in listOf(listOf(clip("one", 2000)), listOf(clip("empty", 0)), emptyList())) {
        model.mode = mode
        model.pick(Phone.BUDGET)
        model.show(listOf(ClipSection(null, open)), null, "Game")
        model.isAtStart = true
        table.rig.take()
        press("rowing")
        assertEquals("$mode $open", listOf("motor play rowing"), motorCalls())
        assertEquals(Trigger.LESSON, model.playing)
        model.isAtStart = false
        assertEquals("$mode $open", listOf("motor stop rowing"), motorCalls())
        assertEquals(open.firstOrNull()?.id, model.clip?.id)
      }
    }
  }

  @Test
  fun aLessonsClipCanStillBeStoppedAfterAClipWasPickedOnTheComputer() {
    startStep()
    press("strong")
    model.show(model.sections, "two", "Game")
    table.rig.take()
    model.learnPath = emptyList()
    assertEquals(listOf("motor stop strong"), motorCalls())
    assertNull(model.playing)
    assertNull(model.lit)
  }

  @Test
  fun aClipPickedOnTheComputerDoesNotTakeTheLessonsPlace() {
    startStep()
    press("strong")
    table.rig.take()
    model.show(model.sections, "two", "Game")
    assertEquals("the lesson's clip plays on", emptyList<String>(), motorCalls())
    assertEquals(Trigger.LESSON, model.playing)
    assertEquals("two", model.clip?.id)
    table.rig.advance(1500)
    press("strong")
    assertEquals(listOf("motor play strong"), motorCalls())
    model.tab = Tab.PLAY
    table.rig.take()
    table.press()
    assertEquals(listOf("motor play two"), motorCalls())
  }

  private fun onAPhoneWithEnvelopes(vararg waveforms: String) {
    table.rig.hasFrequency = true
    model.hasFrequency = true
    table.rig.waveformOnly.clear()
    table.rig.waveformOnly.addAll(waveforms)
  }

  @Test
  fun aLessonTheTestTapAndTheFirstScreenAreAllowedAnEnvelope() {
    onAPhoneWithEnvelopes()
    model.pick(Phone.BUDGET)
    startStep()
    assertTrue(model.player.playsEnvelope("strong"))
    model.tab = Tab.SETTINGS
    model.settingsPath = listOf(SettingsRoute.Phone)
    assertTrue(model.player.playsEnvelope(TEST_TAP))
    model.settingsPath = emptyList()
    model.isAtStart = true
    assertTrue(model.player.playsEnvelope("rowing"))
  }

  @Test
  fun aStepHasItsFrequencyOnlyWhereAllItPlaysAreEnvelopes() {
    val frequency = Lesson.BASICS.steps[3]
    model.library += listOf("low", "high", "sweep").map { clip(it, 1500, sound = null) }
    onAPhoneWithEnvelopes()
    model.tab = Tab.LEARN
    model.learnPath = listOf(LearnRoute.Step(Lesson.BASICS, 3))
    assertTrue(model.playsFrequency(frequency))
    model.learnPath = emptyList()
    onAPhoneWithEnvelopes("sweep")
    model.learnPath = listOf(LearnRoute.Step(Lesson.BASICS, 3))
    assertFalse("sweep has no envelope", model.playsFrequency(frequency))
  }

  @Test
  fun aPhoneThatPlaysNoFrequencyHasNoneOnAnyStep() {
    model.hasFrequency = false
    startStep()
    assertFalse(model.playsFrequency(Lesson.BASICS.steps[1]))
  }
}
