/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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

  @Test
  fun theExpectedResultsAreThere() {
    for (unit in listOf("Shape", "Ring", "Dial", "PlayLogic", "Simpler", "Length", "Age")) {
      val file = javaClass.getResource("/$unit.json")
      assertNotNull("expected/$unit.json is missing", file)
    }
  }
}
