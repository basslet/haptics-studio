/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.playback.RenderedClip
import io.github.basslet.hapticsstudio.playback.Rig
import io.github.basslet.hapticsstudio.playback.clip
import io.github.basslet.hapticsstudio.playback.pwle
import io.github.basslet.hapticsstudio.units.Column
import io.github.basslet.hapticsstudio.units.Emphasis
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.Phone
import io.github.basslet.hapticsstudio.units.PlayEvent
import io.github.basslet.hapticsstudio.units.Settings
import io.github.basslet.hapticsstudio.units.Simpler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The model of Play over a recorded motor and sound, and a clock the test moves. */
internal class Table(
    clips: List<RenderedClip>,
    volumeZero: Boolean = false,
    unreadable: Set<String> = emptySet(),
) {
  val rig = Rig()
  val kept = mutableMapOf<String, String>()
  val model: PlayModel

  init {
    rig.isVolumeZero = volumeZero
    rig.unreadable.addAll(unreadable)
    model =
        PlayModel(
            rig.player, phones(), listOf(ClipSection(null, clips)), { rig.now }, rig::after)
    rig.take()
  }

  fun phones() =
      SimplerPhones({ kept[it] }) { key, value ->
        if (value == null) kept.remove(key) else kept[key] = value
      }

  fun press(on: Trigger = Trigger.PLAY) = model.send(PlayEvent.Press(), on)

  fun release(on: Trigger = Trigger.PLAY) = model.send(PlayEvent.Release(), on)

  fun line() =
      model.lengthLine(
          TextCases,
          model.player.hasSound.value,
          model.player.isVolumeZero.value,
          withoutEmphasis = model.player.leavesEmphasisOut.value)
}

internal fun three() = listOf(clip("a", 2000), clip("b", 500), clip("c", 500))

private val STOPPED = listOf("motor stop a", "sound stop a.wav")

class PlayModelTest {
  @Test
  fun opensTheFirstClipAndMakesItsNeighboursReady() {
    val table = Table(three() + clip("d", 100))
    assertEquals("a", table.model.clip?.id)
    assertEquals(
        setOf("motor a", "motor b", "motor d"),
        table.rig.prepared.filter { it.startsWith("motor") }.toSet())
  }

  @Test
  fun aPressStartsOnTouchDownAndTheClipEnds() {
    val table = Table(three())
    table.press()
    assertEquals(listOf("motor play a", "sound play a.wav"), table.rig.take())
    assertEquals(Trigger.PLAY, table.model.playing)
    assertEquals(0L, table.model.elapsed(Trigger.PLAY))
    table.release()
    assertEquals(emptyList<String>(), table.rig.take())
    table.rig.advance(2000)
    assertNull(table.model.playing)
    table.rig.advance(300)
    assertNull(table.model.elapsed(Trigger.PLAY))
  }

  @Test
  fun theRingStaysDarkUntilADecodedSoundLetsThePlayStart() {
    val table = Table(three())
    table.rig.decoding.add("a.wav")
    table.press()
    assertEquals(Trigger.PLAY, table.model.playing)
    assertNull(table.model.elapsed(Trigger.PLAY))
    table.rig.advance(700)
    table.rig.waitingForSound.single()()
    assertEquals(0L, table.model.elapsed(Trigger.PLAY))
  }

  @Test
  fun aShortClipStaysLitAfterItsEnd() {
    val table = Table(listOf(clip("t", 50)))
    table.rig.soundMs["t.wav"] = 10
    table.press()
    table.rig.advance(200)
    assertNull(table.model.playing)
    assertEquals(200L, table.model.elapsed(Trigger.PLAY))
    table.rig.advance(150)
    assertNull(table.model.elapsed(Trigger.PLAY))
  }

  @Test
  fun holdAndLoopStopOnReleaseAndOnCancel() {
    for (mode in listOf(Mode.HOLD, Mode.LOOP)) {
      val table = Table(three())
      table.model.mode = mode
      table.press()
      assertEquals(
          "motor play a${if (mode == Mode.LOOP) " repeating" else ""}", table.rig.take().first())
      table.release()
      assertEquals(STOPPED, table.rig.take())
      table.press()
      table.rig.take()
      table.model.send(PlayEvent.Cancel())
      assertEquals(STOPPED, table.rig.take())
      assertNull(table.model.playing)
      assertNull(table.model.elapsed(Trigger.PLAY))
    }
  }

  @Test
  fun aFingerOnAPlayingOneShotStopsItAndShowsTheSquare() {
    val table = Table(three())
    table.press()
    table.release()
    table.rig.advance(100)
    table.rig.take()
    table.press()
    assertEquals(STOPPED, table.rig.take())
    assertEquals(Trigger.PLAY, table.model.halted)
    table.rig.advance(500)
    table.release()
    assertEquals(emptyList<String>(), table.rig.take())
    assertNull(table.model.halted)
  }

  @Test
  fun aSecondFingerDoesNothing() {
    val table = Table(three())
    table.model.mode = Mode.HOLD
    table.press()
    table.rig.take()
    table.model.send(PlayEvent.Press(2))
    table.model.send(PlayEvent.Release(2))
    assertEquals(emptyList<String>(), table.rig.take())
    assertEquals(Trigger.PLAY, table.model.playing)
  }

  @Test
  fun activateStartsAndStops() {
    val table = Table(three())
    table.model.mode = Mode.LOOP
    table.model.send(PlayEvent.Activate)
    assertEquals(Trigger.PLAY, table.model.playing)
    table.model.send(PlayEvent.Activate)
    assertNull(table.model.playing)
  }

  @Test
  fun leavingPlayStopsTheClip() {
    val ways: Map<String, (Table) -> Unit> =
        mapOf(
            "another clip" to { it.model.open("c") },
            "next" to { it.model.step(1) },
            "previous" to { it.model.step(-1) },
            "mode" to { it.model.mode = Mode.HOLD },
            "learn" to { it.model.tab = Tab.LEARN },
            "settings" to { it.model.tab = Tab.SETTINGS },
            "list" to { it.model.panel = Panel.CLIPS },
            "simpler" to { it.model.panel = Panel.SIMPLER },
            "connect" to { it.model.panel = Panel.CONNECT },
            "background" to { it.model.leave() },
            "interrupted" to { it.rig.onInterrupted!!.invoke() })
    for ((way, leave) in ways) {
      val table = Table(three())
      table.model.mode = Mode.LOOP
      table.press()
      table.rig.take()
      leave(table)
      assertEquals(way, STOPPED, table.rig.take().filter { " stop " in it })
      assertNull(way, table.model.playing)
      assertNull(way, table.model.elapsed(Trigger.PLAY))
      // Coming back does not resume it, and the finger that was down stops nothing.
      table.model.tab = Tab.PLAY
      table.model.panel = null
      table.release()
      assertEquals(way, emptyList<String>(), table.rig.take().filter { " play " in it })
    }
  }

  @Test
  fun theListWrapsAround() {
    val table = Table(three())
    table.model.step(-1)
    assertEquals("c", table.model.clip?.id)
    table.model.step(1)
    assertEquals("a", table.model.clip?.id)
  }

  @Test
  fun anEditedLengthCountsFromThePressAfterThePlayIsOver() {
    val table = Table(listOf(clip("a", 2000)))
    table.press()
    table.release()
    table.rig.take()
    // Shorter than a second: a press no longer stops it.
    table.model.show(listOf(ClipSection(null, listOf(clip("a", 500)))), "a")
    assertEquals(emptyList<String>(), table.rig.take())
    assertEquals(Trigger.PLAY, table.model.playing)
    table.rig.advance(3000)
    table.press()
    table.release()
    table.rig.take()
    table.press()
    assertTrue("motor play a" in table.rig.take())
  }

  @Test
  fun aClipWithoutHapticsPlaysNothing() {
    val table = Table(listOf(clip("a", 0)))
    for (mode in Mode.entries) {
      table.model.mode = mode
      table.press()
      table.model.turn(90.0, 1)
      table.model.send(PlayEvent.Activate)
      table.release()
    }
    assertEquals(emptyList<String>(), table.rig.take())
    assertNull(table.model.playing)
    assertEquals("no haptics yet", table.line())
  }

  @Test
  fun theLineBesideTheLength() {
    assertEquals("785 ms, no sound", Table(listOf(clip("a", 785, sound = null)), true).line())
    assertEquals("785 ms, volume off", Table(listOf(clip("a", 785)), true).line())
    assertEquals(
        "785 ms, no sound", Table(listOf(clip("a", 785)), unreadable = setOf("a.wav")).line())
    val long = Table(listOf(clip("a", 30000)))
    long.press()
    long.rig.advance(12400)
    assertEquals("12.4 of 30.0 s", long.line())
    long.model.mode = Mode.SCROLL
    assertEquals("30.0 s", long.line())
  }

  @Test
  fun theGripMovesByWhatTheFingerMovedAndEveryStepHits() {
    val table = Table(listOf(clip("a", 460)))
    table.model.mode = Mode.SCROLL
    assertEquals(90.0, table.model.gripDeg, 0.0)
    assertFalse(table.model.turned)
    table.press()
    assertEquals(emptyList<String>(), table.rig.take())
    table.model.turn(30.0, 1)
    assertEquals(120.0, table.model.gripDeg, 0.0)
    assertTrue(table.model.turned)
    assertNull(table.model.gapMs)
    assertEquals(listOf("motor play a", "sound play a.wav"), table.rig.take())
    table.rig.advance(120)
    table.model.turn(30.0, 1)
    assertEquals(120, table.model.gapMs)
    table.model.turn(30.0, 2)
    assertEquals(150.0, table.model.gripDeg, 0.0)
    table.rig.take()
    table.release()
    assertEquals(STOPPED, table.rig.take())
  }

  /** The motor is busy after a waveform, so close hits are fewer and shorter. */
  @Test
  fun closeHitsOfAWaveformAreDroppedOrCutWithTheirSoundWhole() {
    val table = Table(listOf(clip("a", 460)))
    table.model.mode = Mode.SCROLL
    table.press()
    table.model.turn(30.0, 1)
    table.rig.take()
    table.rig.advance(60)
    table.model.turn(30.0, 1)
    assertEquals(emptyList<String>(), table.rig.take())
    table.rig.advance(40)
    table.model.turn(1.0, 1)
    assertEquals(
        listOf("motor stop a", "sound stop a.wav", "motor play a first 30", "sound play a.wav"),
        table.rig.take())
  }

  @Test
  fun closeHitsOfAnEnvelopePlayAsBefore() {
    val envelope = pwle(Triple(1f, 0.5f, 10), Triple(0f, 0.5f, 10))
    val table = Table(listOf(clip("a", 460).copy(envelope = envelope)))
    table.rig.hasFrequency = true
    table.model.player.update(table.model.clip!!)
    table.model.mode = Mode.SCROLL
    table.press()
    table.model.turn(30.0, 1)
    table.rig.take()
    table.rig.advance(50)
    table.model.turn(30.0, 1)
    assertEquals(
        listOf("motor stop a", "sound stop a.wav", "motor play a", "sound play a.wav"),
        table.rig.take())
  }

  @Test
  fun aScreenReaderTurnsTheRingAStepAtATime() {
    val table = Table(listOf(clip("a", 2000)))
    table.model.mode = Mode.SCROLL
    table.model.adjust(1)
    assertEquals(120.0, table.model.gripDeg, 0.0)
    assertEquals(listOf("motor play a", "sound play a.wav"), table.rig.take())
    table.rig.advance(100)
    table.model.adjust(-1)
    assertEquals(90.0, table.model.gripDeg, 0.0)
    assertTrue("motor play a first 30" in table.rig.take())
    // A finger that comes down takes over.
    table.press()
    table.model.turn(30.0, 1)
    assertEquals(120.0, table.model.gripDeg, 0.0)
  }

  @Test
  fun theSimplerPhoneIsReadyBeforeThePress() {
    val table = Table(listOf(clip("a", 2000)))
    table.model.pick(Phone.BUDGET)
    assertEquals(Simpler.preset(Phone.BUDGET, Column.WAVEFORM), table.rig.player.simpler)
    val ready = table.rig.prepared.size
    table.press()
    assertEquals(ready, table.rig.prepared.size)
  }

  @Test
  fun thePanelPlaysAsDesignedAndAsTheSimplerPhoneOneAtATime() {
    val table = Table(listOf(clip("a", 2000)))
    table.model.pick(Phone.BUDGET)
    table.model.panel = Panel.SIMPLER
    table.rig.take()
    table.press(Trigger.DESIGNED)
    table.release(Trigger.DESIGNED)
    assertEquals(Trigger.DESIGNED, table.model.playing)
    table.rig.take()
    table.press(Trigger.SIMPLER)
    assertEquals(STOPPED, table.rig.take().take(2))
    assertEquals(Trigger.SIMPLER, table.model.playing)
    assertNull(table.model.elapsed(Trigger.DESIGNED))
    table.model.panel = null
    assertNull(table.model.playing)
  }

  @Test
  fun theSettingsOfTheSimplerPhonesSurviveARestart() {
    val table = Table(three())
    table.model.pick(Phone.OLD)
    val preset = Simpler.preset(Phone.OLD, Column.WAVEFORM)
    val settings: Settings = preset.copy(emphasis = true, range = 40..50)
    table.model.change(settings)
    assertTrue(table.model.phones.isChanged)
    assertEquals(settings, table.rig.player.simpler)

    val again = table.phones()
    assertEquals(Phone.OLD, again.selected)
    assertEquals(settings, again.active)
    assertEquals(Simpler.preset(Phone.BUDGET, Column.WAVEFORM), again.settings(Phone.BUDGET))

    table.model.reset()
    assertFalse(table.model.phones.isChanged)
    assertEquals(preset, table.rig.player.simpler)
    table.model.pick(null)
    assertNull(table.rig.player.simpler)
    assertNull(table.phones().selected)
  }

  @Test
  fun theRingIsDrawnAsItPlays() {
    val loud =
        clip("a", 2000).let {
          it.copy(shape = it.shape.copy(emphasis = listOf(Emphasis(0.0, 1.0, 1.0))))
        }
    val table = Table(listOf(loud))
    assertEquals(1, table.model.ring(Trigger.PLAY).dots.size)
    table.model.pick(Phone.BUDGET)
    assertEquals(0, table.model.ring(Trigger.PLAY).dots.size)
    assertEquals(1, table.model.ring(Trigger.DESIGNED).dots.size)
  }
}
