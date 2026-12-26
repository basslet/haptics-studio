/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import io.github.basslet.hapticsstudio.model.AndroidWaveform
import io.github.basslet.hapticsstudio.units.Command
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.Phone
import io.github.basslet.hapticsstudio.units.PlayEvent
import io.github.basslet.hapticsstudio.units.Column
import io.github.basslet.hapticsstudio.units.Simpler
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerTest {
  @Test
  fun endedWaitsForBoth() {
    for ((haptics, sound) in listOf(2000 to 500, 500 to 2000)) {
      val screen = Screen(Mode.ONESHOT, clip("kick", haptics), soundMs = sound)
      screen.press()
      screen.rig.advance(1999)
      assertEquals("$haptics $sound", 0, screen.ended)
      screen.rig.advance(1)
      assertEquals("$haptics $sound", 1, screen.ended)
    }
  }

  @Test
  fun untilBothAreOverAReleaseStopsBoth() {
    val screen = Screen(Mode.HOLD, clip("kick", 500), soundMs = 2000)
    screen.press()
    screen.rig.advance(1000)
    screen.rig.take()
    screen.release()
    assertEquals(STOP, screen.rig.take())
  }

  @Test
  fun aStoppedPlayNeverEnds() {
    val screen = Screen(Mode.HOLD, clip("kick", 500))
    screen.press()
    screen.release()
    screen.rig.advance(5000)
    assertEquals(0, screen.ended)
  }

  @Test
  fun aCutOffPlayNeverEndsAlsoWhenItsCallbackComesLate() {
    val screen = Screen(Mode.ONESHOT, clip("kick", 500), soundMs = 5000)
    screen.press()
    screen.release()
    screen.rig.advance(400)
    screen.press()
    // The old play's sound reports after the new start, and its haptics' time passes.
    screen.rig.soundDone[0]()
    screen.rig.advance(200)
    assertEquals(0, screen.ended)
    // The new play still needs its own sound: haptics alone do not end it.
    screen.rig.advance(1000)
    assertEquals(0, screen.ended)
    screen.rig.soundDone[1]()
    assertEquals(1, screen.ended)
  }

  @Test
  fun theSoundEndsAtTheTrim() {
    val screen = Screen(Mode.ONESHOT, clip("kick", 700, trimAt = 0.7))
    assertEquals(listOf<Double?>(0.7), screen.rig.trims)
  }

  @Test
  fun onlyTheOpenClipAndItsNeighboursAreReady() {
    val rig = Rig()
    val (kick, gear, rain) = listOf(clip("kick", 9), clip("gear", 9), clip("rain", 9))
    rig.player.open(kick, listOf(gear))
    assertEquals(
        listOf("motor kick", "sound kick.wav", "motor gear", "sound gear.wav"), rig.prepared)
    rig.player.open(gear, listOf(kick, rain))
    assertEquals(listOf("motor rain", "sound rain.wav"), rig.prepared.takeLast(2))
    assertEquals(6, rig.prepared.size)
    rig.player.open(rain)
    rig.player.open(kick)
    assertEquals(8, rig.prepared.size)
    assertEquals("getting ready plays nothing", emptyList<String>(), rig.take())
    assertEquals(listOf("gear.wav", "kick.wav", "rain.wav"), rig.released.sorted())
  }

  @Test
  fun anEditReplacesBothAndARunningPlayEndsAsItBegan() {
    for (mode in listOf(Mode.ONESHOT, Mode.LOOP)) {
      val screen = Screen(mode, clip("kick", 500))
      screen.press()
      screen.rig.take()
      screen.rig.player.update(clip("kick", 500, sound = "edit.wav", motor = "edit"))
      assertEquals(emptyList<String>(), screen.rig.take())
      assertEquals("the running sound is kept", emptyList<String>(), screen.rig.released)
      screen.send(PlayEvent.Leave)
      assertEquals(STOP, screen.rig.take())
      assertEquals(listOf("kick.wav"), screen.rig.released)
      screen.release()
      screen.press()
      val repeats = mode == Mode.LOOP
      assertEquals(
          listOf(
              "motor play edit${if (repeats) " repeating" else ""}",
              "sound play edit.wav${if (repeats) " every 500" else ""}",
          ),
          screen.rig.take(),
      )
    }
  }

  @Test
  fun anEditOfOnlyTheSoundFileIsReadAgain() {
    val kick = clip("kick", 500)
    val screen = Screen(Mode.ONESHOT, kick)
    // The same clip: only the file behind it changed.
    screen.rig.player.update(kick)
    assertEquals(2, screen.rig.prepared.count { it == "sound kick.wav" })
    assertEquals(2, screen.rig.prepared.count { it == "motor kick" })
    assertEquals(listOf("kick.wav"), screen.rig.released)
  }

  @Test
  fun aSimplerPhonePlaysTheRenderingThatSuitsIt() {
    val rig = Rig()
    val designed = AndroidWaveform(intArrayOf(1, 200), longArrayOf(10, 10))
    val without = AndroidWaveform(intArrayOf(3, 90), longArrayOf(10, 10))
    rig.player.open(clip("kick", 20).copy(waveform = designed, withoutEmphasis = without))
    val midRange = Simpler.preset(Phone.MID_RANGE, Column.WAVEFORM).copy(emphasis = true)
    rig.player.simpler = midRange.copy(method = null)
    assertArrayEquals(intArrayOf(1, 200), rig.waveforms.last().amplitudes)
    rig.player.simpler = Simpler.preset(Phone.BUDGET, Column.WAVEFORM)
    assertArrayEquals(intArrayOf(3, 90), rig.waveforms.last().amplitudes)
    rig.player.simpler = Simpler.preset(Phone.OLD, Column.WAVEFORM)
    assertArrayEquals("full or nothing", intArrayOf(0, 255), rig.waveforms.last().amplitudes)
    rig.player.simpler = null
    assertArrayEquals(intArrayOf(1, 200), rig.waveforms.last().amplitudes)
    assertEquals("the sound stays", 1, rig.prepared.count { it.startsWith("sound") })
  }

  @Test
  fun choosingASimplerPhoneLeavesTheRunningPlay() {
    val screen = Screen(Mode.ONESHOT, clip("kick", 500))
    screen.press()
    screen.rig.take()
    screen.rig.player.simpler = Simpler.preset(Phone.BUDGET, Column.WAVEFORM)
    assertEquals(emptyList<String>(), screen.rig.take())
    screen.rig.advance(500)
    assertEquals(1, screen.ended)
  }

  @Test
  fun aPressWaitsForItsSoundBeforeAnythingStarts() {
    val screen = Screen(Mode.ONESHOT, clip("kick", 500))
    screen.press()
    assertEquals(0, screen.rig.callsWhenReady)
    assertEquals(START, screen.rig.take())
  }

  @Test
  fun aSoundStillDecodedDoesNotHoldTheCallerAndBothStartTogether() {
    val screen = Screen(Mode.ONESHOT, clip("kick", 500))
    var started = 0
    screen.rig.player.onStarted = { started++ }
    screen.rig.decoding.add("kick.wav")
    screen.press()
    assertEquals(emptyList<String>(), screen.rig.take())
    assertEquals(0, started)
    screen.rig.waitingForSound.single()()
    assertEquals(START, screen.rig.take())
    assertEquals(1, started)
  }

  @Test
  fun aPressThatIsOverBeforeItsSoundIsDecodedPlaysNothing() {
    val screen = Screen(Mode.HOLD, clip("kick", 500))
    screen.rig.decoding.add("kick.wav")
    screen.press()
    screen.release()
    screen.rig.take()
    screen.rig.waitingForSound.single()()
    assertEquals(emptyList<String>(), screen.rig.take())
  }

  @Test
  fun asDesignedLeavesTheSimplerPhoneOut() {
    val screen = Screen(Mode.ONESHOT, clip("kick", 500, motor = "full"))
    val strong = clip("kick", 500, motor = "full").copy(withoutEmphasis = clip("x", 1, motor = "bare").waveform)
    screen.rig.player.open(clip("gear", 500))
    screen.rig.player.open(strong)
    screen.rig.player.simpler = Simpler.preset(Phone.BUDGET, Column.WAVEFORM)
    screen.rig.take()
    screen.rig.player.perform(Command.START, repeats = false)
    assertEquals("motor play bare", screen.rig.take().first())
    screen.rig.player.perform(Command.START, repeats = false, asDesigned = true)
    assertEquals("motor play full", screen.rig.take()[2])
    screen.rig.player.simpler = null
    screen.rig.player.perform(Command.START, repeats = false, asDesigned = true)
    assertEquals("motor play full", screen.rig.take()[2])
  }

  @Test
  fun aSoundThatTurnsOutUnreadableLeavesTheHaptics() {
    val screen = Screen(Mode.ONESHOT, clip("kick", 500))
    screen.rig.unready.add("kick.wav")
    screen.press()
    assertEquals(listOf("motor play kick"), screen.rig.take())
    assertFalse(screen.rig.player.hasSound.value)
    screen.rig.advance(500)
    assertEquals(1, screen.ended)
  }

  @Test
  fun aDeviceWithoutVibratorPlaysTheSound() {
    val screen = Screen(Mode.ONESHOT, clip("kick", 500))
    screen.rig.isAvailable = false
    screen.rig.player.update(clip("kick", 500))
    assertFalse(screen.rig.player.hasHaptics)
    screen.press()
    assertEquals(listOf("sound play kick.wav"), screen.rig.take())
    screen.rig.advance(500)
    assertEquals(1, screen.ended)
  }

  @Test
  fun aSoundThatCannotBeReadLeavesTheHaptics() {
    val screen = Screen(Mode.ONESHOT, clip("gear", 500))
    screen.rig.unreadable.add("kick.wav")
    screen.rig.player.open(clip("kick", 500))
    assertFalse(screen.rig.player.hasSound.value)
    screen.press()
    assertEquals(listOf("motor play kick"), screen.rig.take())
    screen.rig.advance(500)
    assertEquals(1, screen.ended)
  }

  @Test
  fun aClipWithoutSoundPlaysItsHaptics() {
    val screen = Screen(Mode.ONESHOT, clip("kick", 500, sound = null))
    assertFalse(screen.rig.player.hasSound.value)
    screen.press()
    assertEquals(listOf("motor play kick"), screen.rig.take())
    screen.rig.advance(500)
    assertEquals(1, screen.ended)
  }

  @Test
  fun aSoundThatCannotStartDoesNotHoldUpTheEnd() {
    val screen = Screen(Mode.ONESHOT, clip("kick", 500))
    screen.rig.soundStarts = false
    screen.press()
    screen.rig.advance(500)
    assertEquals(1, screen.ended)
    assertTrue(screen.rig.player.hasSound.value)
  }

  @Test
  fun aClipWithoutHapticsDoesNothing() {
    val screen = Screen(Mode.ONESHOT, clip("kick", 0))
    screen.press()
    screen.release()
    screen.rig.player.perform(Command.START, repeats = false)
    screen.rig.advance(5000)
    assertEquals(emptyList<String>(), screen.rig.take())
    assertEquals(0, screen.ended)
  }

  @Test
  fun nothingIsOpenNothingPlays() {
    val rig = Rig()
    rig.player.perform(Command.START, repeats = false)
    rig.player.perform(Command.STOP, repeats = false)
    assertEquals(emptyList<String>(), rig.take())
  }

  @Test
  fun aClipOfTenMinutesPlaysToItsEnd() {
    val screen = Screen(Mode.ONESHOT, clip("kick", 600_000), soundMs = 600_000)
    screen.press()
    screen.release()
    screen.rig.advance(599_999)
    assertEquals(0, screen.ended)
    screen.rig.advance(1)
    assertEquals(1, screen.ended)
  }

  /** Audio focus lost, a call and unplugged headphones all arrive as this one report. */
  @Test
  fun anInterruptionStopsAndTheNextPressWorks() {
    val screen = Screen(Mode.ONESHOT, clip("kick", 2000))
    screen.press()
    screen.release()
    screen.rig.take()
    screen.rig.onInterrupted?.invoke()
    assertEquals(STOP, screen.rig.take())
    screen.rig.advance(5000)
    assertEquals(0, screen.ended)
    // A one-shot this long would stop on a press if it still counted as playing.
    screen.press()
    assertEquals(START, screen.rig.take())
  }

  @Test
  fun anInterruptionWithNothingPlayingIsNotReported() {
    val rig = Rig()
    var cuts = 0
    rig.player.onCut = { cuts++ }
    rig.player.open(clip("kick", 500))
    rig.onInterrupted?.invoke()
    assertEquals(0, cuts)
    rig.player.perform(Command.START, repeats = false)
    rig.onInterrupted?.invoke()
    assertEquals(1, cuts)
  }

  @Test
  fun theVolumeAtZeroAndItsChangesAreReported() {
    val rig = Rig()
    rig.isVolumeZero = true
    assertTrue(rig.player.isVolumeZero.value)
    rig.isVolumeZero = false
    rig.onVolumeChange?.invoke()
    assertFalse(rig.player.isVolumeZero.value)
    rig.isVolumeZero = true
    rig.onVolumeChange?.invoke()
    assertTrue(rig.player.isVolumeZero.value)
  }

  @Test
  fun openingAClipReadsTheVolumeAgain() {
    val rig = Rig()
    assertFalse(rig.player.isVolumeZero.value)
    rig.isVolumeZero = true
    rig.player.open(clip("kick", 500))
    assertTrue(rig.player.isVolumeZero.value)
  }

  @Test
  fun closingStopsAndReleasesEverySound() {
    val rig = Rig()
    rig.player.open(clip("kick", 500), listOf(clip("gear", 500)))
    rig.player.perform(Command.START, repeats = true)
    rig.take()
    rig.player.close()
    assertEquals(STOP, rig.take())
    assertEquals(listOf("gear.wav", "kick.wav"), rig.released.sorted())
  }
}
