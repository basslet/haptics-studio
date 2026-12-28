/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio

import io.github.basslet.hapticssdk.HapticsSdk
import io.github.basslet.hapticsstudio.model.AndroidPwle
import io.github.basslet.hapticsstudio.playback.ClipLibrary
import io.github.basslet.hapticsstudio.playback.EnvelopeLimits
import io.github.basslet.hapticsstudio.playback.FittedEnvelope
import io.github.basslet.hapticsstudio.playback.fitEnvelope
import io.github.basslet.hapticsstudio.units.Shape
import io.github.basslet.hapticsstudio.units.toHaptic
import java.io.File
import kotlin.math.abs
import org.json.JSONArray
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

  private val limits = EnvelopeLimits(1000, 50f..150f)

  private val library = ClipLibrary { File(folder, it).readText() }
  private val shapes = (library.demos + library.lessons).associate { it.id to it.shape }

  private fun rendered(shape: Shape, target: String) =
      JSONObject(checkNotNull(HapticsSdk.render(shape.toHaptic().toString(), target)))

  /** The desktop's envelope leaves emphasis out. */
  private fun plainEnvelope(shape: Shape) = rendered(shape.copy(emphasis = emptyList()), "envelope")

  /** Every shared clip against the desktop's rendering of it. */
  @Test
  fun everyClipIsRenderedAsOnTheDesktop() {
    val expected = JSONArray(File(System.getProperty("expectedDir"), "Vibration.json").readText())
    val cases = List(expected.length()) { expected.getJSONObject(it) }
    assertEquals(shapes.keys, cases.map { it.getString("clip") }.toSet())
    for (case in cases) {
      val id = case.getString("clip")
      val shape = shapes.getValue(id)
      assertSame("$id waveform", case.getJSONObject("waveform"), rendered(shape, "waveform"))
      assertSame("$id envelope", case.getJSONObject("envelope"), plainEnvelope(shape))
    }
  }

  private fun assertSame(where: String, expected: Any, actual: Any) {
    when (expected) {
      is JSONObject -> {
        val there = actual as JSONObject
        assertEquals(where, expected.keys().asSequence().toSet(), there.keys().asSequence().toSet())
        for (key in expected.keys()) assertSame("$where $key", expected.get(key), there.get(key))
      }
      is JSONArray -> {
        val there = actual as JSONArray
        assertEquals(where, expected.length(), there.length())
        for (i in 0 until expected.length()) assertSame("$where $i", expected.get(i), there.get(i))
      }
      // The expected values are rounded to a millionth.
      else ->
          assertEquals(where, (expected as Number).toDouble(), (actual as Number).toDouble(), 2e-6)
    }
  }

  /**
   * A hit is 0.75 to full strength and starts at its emphasis, or a hit earlier at the end, close to
   * the highest frequency. Each emphasis needs a hit of its own.
   */
  @Test
  fun everyEmphasisIsInItsEnvelope() {
    var felt = 0
    for ((id, shape) in shapes) {
      val envelope = AndroidPwle.fromJson(rendered(shape, "envelope"))
      val at = times(envelope.durationsMs.toList())
      var from = 0
      for (tap in shape.emphasis.filter { it.amplitude > 0 }) {
        val least = 0.75 + 0.25 * tap.amplitude - 0.001
        val hit =
            (from..at.lastIndex).firstOrNull {
              at[it] - tap.ms in -32.0..1.0 &&
                  envelope.amplitudes[it] >= least &&
                  envelope.frequencies[it] > 0.98
            }
        assertTrue("$id has no hit at ${tap.ms} ms", hit != null)
        from = hit!! + 1
        felt++
      }
    }
    assertTrue(felt > 0)
  }

  /** Each clip that is played as an envelope, by name, with its envelope without emphasis. */
  private fun envelopes(): Map<String, Pair<AndroidPwle, FittedEnvelope>> =
      shapes.entries
          .mapNotNull { (name, shape) ->
            val envelope = AndroidPwle.fromJson(plainEnvelope(shape))
            fitEnvelope(envelope, shape.lengthMs.toLong(), limits)?.let {
              name to (envelope to it)
            }
          }
          .toMap()

  private fun times(durations: List<Long>) = durations.runningReduce(Long::plus)

  @Test
  fun everyClipIsPlayedAsAnEnvelopeWithItsEmphasis() {
    for ((id, shape) in shapes) {
      val envelope = AndroidPwle.fromJson(rendered(shape, "envelope"))
      assertTrue(id, fitEnvelope(envelope, shape.lengthMs.toLong(), limits) != null)
    }
  }

  @Test
  fun aFullStrengthIsReachedAtOnceAndHeld() {
    val fitted = envelopes()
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
  fun theEnvelopesHoldTheStrengthOfTheClips() {
    val fitted = envelopes()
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
  fun noEnvelopeOfAClipIsSilent() {
    for ((name, pair) in envelopes()) {
      assertTrue(name, pair.second.points.any { it.amplitude >= 0.02f })
    }
  }
}
