/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio

import io.github.basslet.hapticsstudio.model.AndroidPwle
import io.github.basslet.hapticsstudio.playback.EnvelopeLimits
import io.github.basslet.hapticsstudio.playback.fitEnvelope
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The clips of `companion/shared`, as the APK carries them. */
class SharedClipsTest {
  private val folder = File(System.getProperty("assetsDir"), "clips")

  private fun index(): List<JSONObject> {
    val clips = JSONObject(File(folder, "index.json").readText()).getJSONArray("clips")
    return List(clips.length()) { clips.getJSONObject(it) }
  }

  private fun assertThere(name: String) = assertTrue("$name is missing", File(folder, name).isFile)

  @Test
  fun everyDemoIsThereWithItsSound() {
    val demos = index().filter { it.getString("use") == "demo" }
    assertEquals(
      listOf("Kick", "Switch", "Snow step", "Sword hit", "Gear", "Mallet", "Rowing", "Rain"),
      demos.map { it.getString("name") },
    )
    for (demo in demos) {
      assertTrue("${demo.getString("name")} has no sound", !demo.isNull("sound"))
      assertThere(demo.getString("sound"))
    }
  }

  @Test
  fun everyEntryHasItsFiles() {
    assertThere("LICENSE.txt")
    for (clip in index()) {
      assertThere(clip.getString("file"))
      if (!clip.isNull("sound")) assertThere(clip.getString("sound"))
    }
  }

  /** The first point of a rendered envelope takes no time, which the system refuses. */
  @Test
  fun theEnvelopeOfARealClipIsFitted() {
    val kick = JSONObject(File(folder, "kick.json").readText())
    val envelope = AndroidPwle.fromJson(kick.getJSONObject("envelope"))
    assertEquals(0L, envelope.durationsMs.first())
    val fitted = fitEnvelope(envelope, 785, EnvelopeLimits(16, 20, 1000, 10_000))!!
    assertEquals(785L, fitted.points.sumOf { it.durationMs })
    assertTrue(fitted.points.all { it.durationMs >= 20 })
    assertEquals(0f, fitted.points.last().amplitude, 0f)
  }
}
