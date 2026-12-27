/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio

import io.github.basslet.hapticsstudio.model.AndroidPwle
import io.github.basslet.hapticsstudio.playback.EnvelopeLimits
import io.github.basslet.hapticsstudio.playback.FittedEnvelope
import io.github.basslet.hapticsstudio.playback.fitEnvelope
import java.io.File
import kotlin.math.abs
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

  private val finest = EnvelopeLimits(1, 1000)
  private val coarse = EnvelopeLimits(20, 1000)

  /** Each clip that [limits] take as an envelope, by name, with the clip's own envelope. */
  private fun envelopes(limits: EnvelopeLimits): Map<String, Pair<AndroidPwle, FittedEnvelope>> =
      index()
          .mapNotNull { entry ->
            val name = entry.getString("file").removeSuffix(".json")
            val clip = JSONObject(File(folder, "$name.json").readText())
            val envelope = AndroidPwle.fromJson(clip.getJSONObject("envelope"))
            fitEnvelope(envelope, clip.getLong("lengthMs"), limits)?.let { name to (envelope to it) }
          }
          .toMap()

  private fun times(durations: List<Long>) = durations.runningReduce(Long::plus)

  private val names = index().map { it.getString("file").removeSuffix(".json") }.toSet()

  /** Three clicks is emphasis alone, so its envelope is never felt. */
  @Test
  fun aPhoneWithShortPointsTakesEveryClipThatIsEverFelt() {
    assertEquals(names - "three_clicks", envelopes(finest).keys)
  }

  @Test
  fun aFullStrengthIsReachedAtOnceAndHeld() {
    val fitted = envelopes(finest)
    for (name in listOf("strong", "constant")) {
      val (clip, envelope) = checkNotNull(fitted[name]) { "$name is a waveform" }
      val at = times(envelope.points.map { it.durationMs })
      val rise = times(clip.durationsMs.toList())[clip.amplitudes.indexOfFirst { it == 1f }]
      val full = envelope.points.indices.filter { envelope.points[it].amplitude == 1f }
      assertTrue("$name rises at ${at[full.first()]} ms", at[full.first()] - rise <= 5)
      assertEquals(name, (full.first()..full.last()).toList(), full)
      assertTrue("$name holds to ${at[full.last()]} ms", at[full.last()] >= rise + 1850)
    }
  }

  /** The first point of a rendered envelope takes no time, which the system refuses. */
  @Test
  fun aPhoneWithShortPointsHoldsTheStrengthOfTheClips() {
    val fitted = envelopes(finest)
    for (name in listOf("strong", "subtle", "constant", "changing", "low", "high", "kick")) {
      val (clip, envelope) = checkNotNull(fitted[name]) { "$name is a waveform" }
      val at = times(envelope.points.map { it.durationMs })
      times(clip.durationsMs.toList()).forEachIndexed { i, ms ->
        // What is silent is exactly 0.
        val strength = clip.amplitudes[i].takeIf { it >= 1f / 255 } ?: 0f
        val there =
            envelope.points.indices.any {
              abs(at[it] - ms) <= 5 && envelope.points[it].amplitude == strength
            }
        // The silent point at the start only sets the first frequency.
        assertTrue("$name at $ms ms", there || (ms == 0L && clip.amplitudes[i] < 0.02f))
      }
      assertTrue(name, envelope.points.all { it.durationMs >= 1 })
      assertEquals(name, 0f, envelope.points.last().amplitude, 0f)
    }
  }

  @Test
  fun aPhoneWithLongPointsTakesOnlyTheClipsWithoutShortOnes() {
    val short =
        names.filter { name ->
          val clip = JSONObject(File(folder, "$name.json").readText())
          AndroidPwle.fromJson(clip.getJSONObject("envelope")).durationsMs.any { it in 1..19 }
        }
    val fitted = envelopes(coarse)
    assertEquals(names - short.toSet() - "three_clicks", fitted.keys)
    for ((name, pair) in fitted) {
      assertTrue(name, pair.second.points.all { it.durationMs >= 20 })
    }
  }

  @Test
  fun noEnvelopeOfAClipIsSilent() {
    for (limits in listOf(finest, coarse)) {
      for ((name, pair) in envelopes(limits)) {
        assertTrue(name, pair.second.points.any { it.amplitude >= 0.02f })
      }
    }
  }
}
