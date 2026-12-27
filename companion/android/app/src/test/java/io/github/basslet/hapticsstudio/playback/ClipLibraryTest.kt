/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import io.github.basslet.hapticsstudio.units.Command
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The clips the APK carries, read from disk: nothing here has a network. */
class ClipLibraryTest {
  private val library =
      ClipLibrary { File(System.getProperty("assetsDir"), "clips/$it").readText() }

  @Test
  fun demosComeInTheOrderOfTheIndex() {
    assertEquals(
        listOf("kick", "switch", "snow_step", "sword_hit", "gear", "mallet", "rowing", "rain"),
        library.demos.map { it.id },
    )
    val kick = library.demos.first()
    assertEquals("Kick", kick.name)
    assertEquals(785, kick.shape.lengthMs)
    assertEquals(785L, kick.waveform!!.timings.sum())
    assertEquals(785L, kick.withoutEmphasis!!.timings.sum())
    assertEquals(785L, kick.envelope!!.durationMs)
    assertEquals(SoundSource("clips/kick.wav", inAssets = true), kick.sound)
  }

  @Test
  fun lessonClipsAreThere() {
    assertEquals(11, library.lessons.size)
    assertEquals(null, library.lessons.first { it.id == "strong" }.sound)
    assertEquals("clips/snow_step.wav", library.lessons.first { it.id == "snow" }.sound!!.path)
  }

  @Test
  fun everyDemoPlaysWithoutNetwork() {
    assertTrue(library.demos.isNotEmpty())
    for (demo in library.demos) {
      val rig = Rig()
      rig.player.open(demo)
      rig.player.perform(Command.START, repeats = false)
      assertEquals(demo.id, 2, rig.take().size)
    }
  }
}
