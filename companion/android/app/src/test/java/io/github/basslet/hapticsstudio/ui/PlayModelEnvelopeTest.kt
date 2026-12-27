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
import io.github.basslet.hapticsstudio.units.Command
import io.github.basslet.hapticsstudio.units.Emphasis
import io.github.basslet.hapticsstudio.units.Method
import io.github.basslet.hapticsstudio.units.Phone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Play on a phone with envelopes. */
class PlayModelEnvelopeTest {
  private val envelope = pwle(Triple(0f, 0f, 0), Triple(1f, 1f, 1000), Triple(0f, 1f, 1000))

  private fun envelopeClip(id: String, emphasis: Boolean): RenderedClip {
    val plain = clip(id, 2000)
    val points = if (emphasis) listOf(Emphasis(0.0, 1.0, 0.5)) else emptyList()
    return plain.copy(shape = plain.shape.copy(emphasis = points), envelope = envelope)
  }

  private fun table(vararg clips: RenderedClip, has: Boolean = true): Table {
    val table = Table(clips.toList())
    table.rig.hasFrequency = has
    table.model.hasFrequency = has
    // Made ready again, now that the motor says what it has.
    table.model.show(listOf(ClipSection(null, clips.map { it.copy(name = it.name + "!") })), null)
    table.rig.envelopes.clear()
    return table
  }

  @Test
  fun withoutEmphasisStandsBesideTheLengthWhereAnEnvelopeLeavesItOut() {
    val table = table(envelopeClip("a", emphasis = true), envelopeClip("b", emphasis = false))
    assertEquals("2.0 s, without emphasis", table.line())
    table.model.open("b")
    assertEquals("2.0 s", table.line())
  }

  @Test
  fun aPhoneWithoutEnvelopesSaysNothingOfTheEmphasis() {
    assertEquals("2.0 s", table(envelopeClip("a", emphasis = true), has = false).line())
  }

  @Test
  fun aSimplerPhoneIsGivenTheEnvelopeItsMethodPlays() {
    val table = table(envelopeClip("a", emphasis = true))
    table.model.pick(Phone.MID_RANGE)
    // Clamped to 25 to 75 %, so it has points where the range is crossed.
    assertEquals(5, table.rig.envelopes.single()!!.size)
    table.rig.envelopes.clear()
    table.model.pick(Phone.OLD)
    assertNull(table.rig.envelopes.single())
    assertEquals("2.0 s", table.line())
  }

  @Test
  fun aSimplerPhoneLeavesWhatIsSaidOfAsDesignedAlone() {
    val table = table(envelopeClip("a", emphasis = true))
    table.model.pick(Phone.OLD)
    assertFalse(table.rig.player.leavesEmphasisOut.value)
    assertTrue(table.rig.player.designedLeavesEmphasisOut.value)
    table.model.pick(Phone.MID_RANGE)
    assertTrue(table.rig.player.leavesEmphasisOut.value)
    assertTrue(table.rig.player.designedLeavesEmphasisOut.value)
  }

  /** The running play keeps what it began with, so the line does too. */
  @Test
  fun aRunningPlayKeepsWhatIsSaidOfTheEmphasis() {
    val rig = Rig()
    rig.hasFrequency = true
    val waveform = envelopeClip("a", emphasis = true).copy(envelope = null)
    rig.player.open(waveform)
    rig.player.perform(Command.START, repeats = true)
    rig.player.update(envelopeClip("a", emphasis = true))
    assertFalse(rig.player.leavesEmphasisOut.value)
    rig.player.perform(Command.STOP, repeats = true)
    assertTrue(rig.player.leavesEmphasisOut.value)
  }

  @Test
  fun aPlayThatEndsSaysWhatTheNextOneLeavesOut() {
    val rig = Rig()
    rig.hasFrequency = true
    rig.player.open(envelopeClip("a", emphasis = true).copy(envelope = null))
    rig.player.perform(Command.START, repeats = false)
    rig.player.update(envelopeClip("a", emphasis = true))
    rig.advance(2000)
    assertTrue(rig.player.leavesEmphasisOut.value)
  }

  @Test
  fun offSaysWhichMethodTheOpenClipUses() {
    val table = table(envelopeClip("a", emphasis = false), clip("b", 2000))
    assertEquals(Method.ENVELOPE, table.model.methodOfOpenClip())
    table.model.open("b")
    assertEquals(Method.WAVEFORM, table.model.methodOfOpenClip())
    // The envelope arrives late.
    val late = envelopeClip("b", emphasis = false)
    table.rig.player.update(late)
    table.model.show(listOf(ClipSection(null, listOf(late))), "b")
    assertEquals(Method.ENVELOPE, table.model.methodOfOpenClip())
  }

  /** A debug build can make the phone one without envelopes. */
  @Test
  fun offNamesWaveformWhereThePhoneHasNoEnvelopes() {
    val table = table(envelopeClip("a", emphasis = false))
    table.model.hasFrequency = false
    assertEquals(Method.WAVEFORM, table.model.methodOfOpenClip())
  }

  @Test
  fun offNamesNoMethodWhereNothingVibrates() {
    assertNull(table(clip("a", 0)).model.methodOfOpenClip())
    val table = table(clip("a", 2000))
    table.model.hasHaptics = false
    assertNull(table.model.methodOfOpenClip())
  }
}
