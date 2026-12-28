/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

import io.github.basslet.hapticsstudio.units.ExpectedCases.array
import io.github.basslet.hapticsstudio.units.ExpectedCases.fields
import io.github.basslet.hapticsstudio.units.ExpectedCases.same
import org.json.JSONArray
import org.json.JSONObject

/** Shape, Ring and Dial cases. */
object DrawCases {
  fun mode(name: String): Mode =
      when (name) {
        "oneshot" -> Mode.ONESHOT
        "hold" -> Mode.HOLD
        "loop" -> Mode.LOOP
        "scroll" -> Mode.SCROLL
        else -> error("unknown mode $name")
      }

  private fun <T> list(json: JSONArray, size: Int, item: (JSONArray) -> T): List<T> =
      List(json.length()) {
        val entry = json.getJSONArray(it)
        check(entry.length() == size) { "entry $entry" }
        item(entry)
      }

  private fun points(json: JSONArray) = list(json, 2) { Point(it.getDouble(0), it.getDouble(1)) }

  fun readShape(json: JSONObject): Shape {
    fields(json, "lengthMs amplitude frequency emphasis")
    return Shape(
        json.getInt("lengthMs"),
        points(json.getJSONArray("amplitude")),
        points(json.getJSONArray("frequency")),
        list(json.getJSONArray("emphasis"), 3) { Emphasis(it.getDouble(0), it.getDouble(1), it.getDouble(2)) },
    )
  }

  fun writeShape(shape: Shape): JSONObject =
      JSONObject()
          .put("lengthMs", shape.lengthMs)
          .put("amplitude", array(shape.amplitude.map { array(listOf(it.ms, it.value)) }))
          .put("frequency", array(shape.frequency.map { array(listOf(it.ms, it.value)) }))
          .put("emphasis", array(shape.emphasis.map { array(listOf(it.ms, it.amplitude, it.frequency)) }))

  /** The clip format has more in it than the unit reads, so an unknown field is looked for here. */
  private fun knownHaptic(haptic: JSONObject) {
    fields(haptic, "version signals")
    fields(haptic.getJSONObject("signals"), "continuous")
    val continuous = haptic.getJSONObject("signals").getJSONObject("continuous")
    fields(continuous, "envelopes")
    val envelopes = continuous.getJSONObject("envelopes")
    fields(envelopes, "amplitude", "frequency")
    val amplitude = envelopes.getJSONArray("amplitude")
    for (i in 0 until amplitude.length()) {
      val point = amplitude.getJSONObject(i)
      fields(point, "time amplitude", "emphasis")
      point.optJSONObject("emphasis")?.let { fields(it, "amplitude frequency") }
    }
    val frequency = envelopes.optJSONArray("frequency") ?: JSONArray()
    for (i in 0 until frequency.length()) fields(frequency.getJSONObject(i), "time frequency")
  }

  fun shape(case: JSONObject) {
    fields(case, "haptic shape", "trimAt")
    val haptic = case.getJSONObject("haptic")
    knownHaptic(haptic)
    val trimAt = if (case.has("trimAt")) case.getDouble("trimAt") else 0.0
    same(case.getJSONObject("shape"), writeShape(Shape.from(haptic, trimAt)), "shape")
  }

  fun ring(case: JSONObject) {
    fields(case, "shape mode elapsedMs bars dots strokes")
    val elapsed = if (case.isNull("elapsedMs")) null else case.getLong("elapsedMs")
    val ring = Ring(readShape(case.getJSONObject("shape")), mode(case.getString("mode")))
    val lit = ring.lit(elapsed)
    val bars = ring.bars.mapIndexed { i, bar -> bar?.let { array(listOf(it.height, it.hue, lit[i])) } }
    same(case.getJSONArray("bars"), array(bars), "bars")
    same(case.getJSONArray("dots"), array(ring.dots.map { array(listOf(it.bar, it.strength)) }), "dots")
    val strokes = JSONObject()
    for (group in listOf(1, 2)) {
      val starts = ring.bars.indices step group
      val drawn = starts.map { ring.stroke(it, group)?.let { bar -> array(listOf(bar.height, bar.hue)) } }
      strokes.put("$group", array(drawn))
    }
    same(case.getJSONObject("strokes"), strokes, "strokes")
  }

  fun dial(case: JSONObject) {
    fields(case, "gripDeg turned grip steps arrows")
    val dial = Dial.from(case.getDouble("gripDeg"), case.getBoolean("turned"))
    same(case.get("grip"), dial.grip, "grip")
    same(case.getJSONArray("steps"), array(dial.steps), "steps")
    same(case.get("arrows"), dial.arrows, "arrows")
  }
}
