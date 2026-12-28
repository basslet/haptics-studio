// SPDX-License-Identifier: MIT

package io.github.basslet.hapticsstudio.units

import io.github.basslet.hapticssdk.HapticsSdk
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** A shape written back as a clip, and what the Haptics SDK makes of it. */
class HapticTest {
  private fun shape(envelopes: String, trimAt: Double = 0.0) =
      Shape.from(JSONObject("""{"signals":{"continuous":{"envelopes":{$envelopes}}}}"""), trimAt)

  private val tapped =
      """"amplitude":[{"time":0,"amplitude":0.2},
        {"time":0.5,"amplitude":0.4,"emphasis":{"amplitude":0.9,"frequency":0.3}},
        {"time":0.5,"amplitude":0.1},
        {"time":1,"amplitude":0.6,"emphasis":{"amplitude":0.7,"frequency":1}}],
      "frequency":[{"time":0,"frequency":0},{"time":1,"frequency":1}]"""

  private fun points(shape: Shape): List<JSONObject> {
    val array: JSONArray =
        shape
            .toHaptic()
            .getJSONObject("signals")
            .getJSONObject("continuous")
            .getJSONObject("envelopes")
            .getJSONArray("amplitude")
    return List(array.length()) { array.getJSONObject(it) }
  }

  /** The emphasis on each point of the clip, or `null`. */
  private fun taps(shape: Shape) =
      points(shape).map { it.optJSONObject("emphasis")?.getDouble("amplitude") }

  private fun rendered(shape: Shape, target: String) =
      HapticsSdk.render(shape.toHaptic().toString(), target)

  @Test
  fun aShapeIsWrittenBackAsItsClip() {
    val shape = shape(tapped)
    assertEquals(shape, Shape.from(shape.toHaptic()))
    // On a step, the emphasis stays with the first of the two points.
    assertEquals(listOf(null, 0.9, null, 0.7), taps(shape))
  }

  @Test
  fun aTrimmedClipEndsAtItsTrimWithTheTapsBeforeIt() {
    val trimmed = shape(tapped, trimAt = 0.75)
    assertEquals(listOf(null, 0.9, null, null), taps(trimmed))
    val timings = JSONObject(rendered(trimmed, "waveform")!!).getJSONArray("timings")
    assertEquals(750, (0 until timings.length()).sumOf { timings.getInt(it) })
  }

  @Test
  fun aSimplerPhoneIsRenderedFromItsOwnPoints() {
    val designed = shape(tapped)
    for (phone in Phone.entries) {
      val simpler = Simpler.shape(designed, Simpler.preset(phone, Column.WAVEFORM))
      for (target in listOf("waveform", "envelope")) {
        assertNotNull("$phone $target", rendered(simpler, target))
      }
      assertEquals("$phone", if (phone == Phone.MID_RANGE) 2 else 0, taps(simpler).count { it != null })
    }
  }

  /** The SDK refuses an emphasis that is weaker than its point. */
  @Test
  fun anEmphasisWeakerThanItsPointIsRaisedToIt() {
    val weak =
        shape(
            """"amplitude":[{"time":0,"amplitude":0.8,"emphasis":{"amplitude":0.3,"frequency":0}},
              {"time":1,"amplitude":0}]""")
    assertEquals(listOf(0.8, null), taps(weak))
    assertNotNull(rendered(weak, "waveform"))
  }

  @Test
  fun onAStepAnEmphasisGoesToThePointThatIsNotStronger() {
    val step =
        shape(
            """"amplitude":[{"time":0,"amplitude":0.9},{"time":0.5,"amplitude":0.9},
              {"time":0.5,"amplitude":0.1,"emphasis":{"amplitude":0.2,"frequency":0}},
              {"time":1,"amplitude":0}]""")
    assertEquals(listOf(null, null, 0.2, null), taps(step))
  }

  @Test
  fun onARisingStepAnEmphasisGoesToTheStrongerPoint() {
    fun rising(first: String, second: String) =
        shape(
            """"amplitude":[{"time":0,"amplitude":0.1},{"time":0.5,"amplitude":0.1$first},
              {"time":0.5,"amplitude":0.8$second},{"time":1,"amplitude":0}]""")
    fun tap(strength: Double) = ""","emphasis":{"amplitude":$strength,"frequency":0}"""
    assertEquals(listOf(null, null, 0.9, null), taps(rising("", tap(0.9))))
    // One that is too weak for the second point belongs to the first.
    assertEquals(listOf(null, 0.4, null, null), taps(rising(tap(0.4), "")))
    assertEquals(listOf(null, 0.85, 0.9, null), taps(rising(tap(0.85), tap(0.9))))
  }

  @Test
  fun anEmphasisWithoutAPointLeavesTheOthers() {
    val shape =
        Shape(
            3,
            listOf(0.0, 1.0, 3.0).map { Point(it, 0.0) },
            emptyList(),
            listOf(1.0, 2.0, 3.0).map { Emphasis(it, 1.0, 0.0) })
    assertEquals(listOf(false, true, true), taps(shape).map { it != null })
  }

  /** "Full or nothing" adds a step where a line reaches 2 %, also where a point sits right there. */
  @Test
  fun fullOrNothingKeepsEveryTapOnAPointOfTwoPercent() {
    val settings = Settings(Method.ONOFF, true, false, true, 0..100)
    var lost = 0
    for (index in 1..4000) {
      val from = index * 0.137
      val at = from + (index % 97) * 0.731 + 0.3
      val points =
          listOf(Point(0.0, 0.0), Point(from, 0.001 * (index % 19)), Point(at, 0.02), Point(at + 50, 0.5))
      val shape = Shape((at + 50).toInt(), points, emptyList(), listOf(Emphasis(at, 0.5, 0.0)))
      if (taps(Simpler.shape(shape, settings)).all { it == null }) lost++
    }
    assertEquals(0, lost)
  }

  @Test
  fun anEmptyClipIsNotRendered() {
    assertNull(rendered(Shape(0, emptyList(), emptyList(), emptyList()), "waveform"))
  }
}
