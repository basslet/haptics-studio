/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.desktop

import io.github.basslet.hapticsstudio.desktop.DesktopRig.Companion.project
import io.github.basslet.hapticsstudio.desktop.DesktopRig.Companion.reply
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The envelope of a clip, which only a phone with envelopes asks for. */
class DesktopEnvelopeTest {
  private val rig = DesktopRig(envelopes = true)

  private fun envelope(id: String = "a", name: String = "envelope") =
      rig.emit("get_android_pwle", reply(name, "clipId" to id))

  private fun points(vararg durations: Long) =
      JSONObject()
          .put("clipId", "a")
          .put(
              "data",
              JSONObject()
                  .put(
                      "control_points",
                      JSONArray(
                          durations.map {
                            JSONObject()
                                .put("amplitude", 1)
                                .put("frequency", 0.5)
                                .put("duration_ms", it)
                          })))

  private fun envelopes() = rig.link.take().filter { it.startsWith("get_android_pwle") }

  @Test
  fun aPhoneWithoutEnvelopesAsksForNone() {
    val plain = DesktopRig()
    plain.connect("a")
    assertEquals(listOf("get_clip a", "get_android a", "get_android a plain"), plain.link.take().filter { "a" in it.split(" ") })
  }

  @Test
  fun theEnvelopeIsAskedForAfterTheWaveforms() {
    rig.connect("a")
    assertEquals(
        listOf("get_clip a", "get_android a", "get_android a plain", "get_android_pwle a"),
        rig.link.take().filter { "a" in it.split(" ") })
    envelope()
    rig.answer("a")
    assertNotNull(rig.clips["a"]?.envelope)
    // The clip of the captured replies.
    assertEquals(rig.clips["a"]!!.shape.lengthMs.toLong(), rig.clips["a"]!!.envelope!!.durationMs)
  }

  @Test
  fun aClipIsPlayableWithoutItsEnvelopeAndTakesItWhenItComes() {
    rig.connect("a")
    rig.answer("a")
    assertNull(rig.clips.getValue("a").envelope)
    envelope()
    assertNotNull(rig.clips.getValue("a").envelope)
    assertEquals(2, rig.changed.size)
  }

  @Test
  fun anOlderDesktopIsNotAskedForIt() {
    rig.connect("a", older = true)
    assertEquals(emptyList<String>(), envelopes())
  }

  @Test
  fun anEditDropsTheEnvelopeAndAsksForTheNewOne() {
    rig.connect("a")
    envelope()
    rig.answer("a")
    rig.link.take()
    rig.update("a")
    assertEquals(listOf("get_android_pwle a"), envelopes())
    rig.answerHaptics("a")
    assertNull(rig.clips.getValue("a").envelope)
  }

  @Test
  fun anEnvelopeLongerThanTheClipIsNotPlayed() {
    rig.connect("a")
    rig.emit("get_android_pwle", points(0, 1002))
    rig.answer("a")
    assertEquals(1000, rig.clips.getValue("a").shape.lengthMs)
    assertNull(rig.clips.getValue("a").envelope)
    // 1 ms more than the clip is the SDK's rounding.
    rig.emit("get_android_pwle", points(0, 1001))
    assertNotNull(rig.clips.getValue("a").envelope)
  }

  @Test
  fun whatIsDamagedOrForNoClipCountsAsNoEnvelope() {
    rig.connect("a")
    rig.answer("a")
    for (bad in
        listOf(
            points(),
            points(-1),
            points(0, 4_000_000_000),
            JSONObject().put("clipId", "a").put("data", "x"),
            JSONObject().put("clipId", "a").put("data", JSONObject.NULL),
            points(10).put("clipId", "unknown"),
        )) {
      rig.emit("get_android_pwle", bad)
      assertNull(rig.clips.getValue("a").envelope)
    }
  }

  /** As after an edit: the desktop announces the clip, then sends the project with its new time. */
  @Test
  fun theProjectSentAfterAnEditKeepsTheNewEnvelope() {
    rig.connect("a")
    rig.answer("a")
    rig.update("a")
    envelope()
    val changed = reply("clip").getLong("lastUpdate")
    rig.emit("current_project", project(listOf("a"), lastUpdate = mapOf("a" to changed)))
    rig.answerHaptics("a")
    assertNotNull(rig.clips.getValue("a").envelope)
  }

  @Test
  fun aClipThatIsGoneTakesItsEnvelopeWithIt() {
    rig.connect("a")
    envelope()
    rig.emit("current_project", project(listOf("b")))
    rig.emit("current_project", project(listOf("a")))
    rig.answer("a")
    assertNull(rig.clips.getValue("a").envelope)
  }

  @Test
  fun anEditOfAClipThatWaitsForItsSoundAsksForTheEnvelopeAgain() {
    rig.connect("a")
    rig.answerHaptics("a")
    rig.link.take()
    rig.update("a")
    assertEquals(listOf("get_android_pwle a"), envelopes())
  }

  @Test
  fun aClipThatIsFetchedAgainDropsItsEnvelope() {
    rig.connect("a")
    envelope()
    rig.answer("a")
    rig.emit("current_project", project(listOf("a"), lastUpdate = mapOf("a" to 2)))
    rig.answerHaptics("a")
    assertNull(rig.clips.getValue("a").envelope)
  }

  /** The points and steps the clip and its envelope take. */
  private fun sizes(): Pair<Int, Int> {
    val other = DesktopRig(envelopes = true)
    other.connect("a")
    other.emit("get_android_pwle", reply("envelope", "clipId" to "a"))
    other.answer("a")
    val clip = other.clips.getValue("a")
    val weight =
        clip.shape.amplitude.size +
            clip.shape.frequency.size +
            clip.waveform!!.timings.size +
            clip.withoutEmphasis!!.timings.size
    return weight to clip.envelope!!.size
  }

  @Test
  fun envelopesCountAgainstWhatIsLeft() {
    val (weight, size) = sizes()
    rig.desktop.project.heldLimit = weight + size - 1
    rig.connect("a")
    rig.answer("a")
    envelope()
    assertNull(rig.clips.getValue("a").envelope)
  }

  @Test
  fun theEnvelopesOfOtherClipsCountToo() {
    val (weight, size) = sizes()
    rig.desktop.project.heldLimit = 2 * weight + 2 * size - 1
    rig.connect("a", "b")
    rig.answer("a", "b")
    envelope("a")
    envelope("b")
    assertNotNull(rig.clips.getValue("a").envelope)
    assertNull(rig.clips.getValue("b").envelope)
  }

  @Test
  fun anEnvelopeNeverCostsAClipItsWaveform() {
    rig.desktop.project.heldLimit = sizes().first
    rig.connect("a")
    envelope()
    rig.answer("a")
    assertNotNull(rig.clips["a"]?.waveform)
  }
}
