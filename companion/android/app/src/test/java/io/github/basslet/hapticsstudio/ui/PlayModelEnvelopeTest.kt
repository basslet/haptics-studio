/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.playback.PlayableClip
import io.github.basslet.hapticsstudio.playback.clip
import io.github.basslet.hapticsstudio.units.Emphasis
import io.github.basslet.hapticsstudio.units.Method
import io.github.basslet.hapticsstudio.units.Phone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Play on a phone with envelopes. */
class PlayModelEnvelopeTest {
  private fun table(vararg clips: PlayableClip, waveformOnly: String? = null): Table {
    val table = Table(clips.toList())
    table.rig.hasFrequency = true
    table.model.hasFrequency = true
    waveformOnly?.let(table.rig.waveformOnly::add)
    // Made ready again, now that the motor says what it has.
    table.model.show(listOf(ClipSection(null, clips.map { it.copy(name = it.name + "!") })), null)
    table.rig.shapes.clear()
    table.rig.allowed.clear()
    return table
  }

  private fun tapped(): PlayableClip {
    val plain = clip("a", 2000)
    return plain.copy(shape = plain.shape.copy(emphasis = listOf(Emphasis(0.0, 1.0, 0.5))))
  }

  @Test
  fun aSimplerPhoneWithEnvelopesKeepsTheEmphasisAndOneWithoutIsNotGivenOne() {
    val table = table(tapped())
    table.model.pick(Phone.MID_RANGE)
    // The simpler phone is prepared first, then the clip as designed is held beside it.
    assertEquals(1, table.rig.shapes.single().emphasis.size)
    assertEquals(listOf(true), table.rig.allowed)
    table.rig.shapes.clear()
    table.rig.allowed.clear()
    table.model.pick(Phone.OLD)
    assertEquals(listOf(false), table.rig.allowed)
  }

  @Test
  fun offSaysWhichMethodTheOpenClipUses() {
    val table = table(clip("a", 2000), clip("b", 2000), waveformOnly = "b")
    assertEquals(Method.ENVELOPE, table.model.methodOfOpenClip())
    table.model.open("b")
    assertEquals(Method.WAVEFORM, table.model.methodOfOpenClip())
  }

  /** A debug build can make the phone one without envelopes. */
  @Test
  fun offNamesWaveformWhereThePhoneHasNoEnvelopes() {
    val table = table(clip("a", 2000))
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
