/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

import kotlin.math.sqrt
import org.json.JSONArray
import org.json.JSONObject

private const val INTENSITY = "HapticIntensityControl"
private const val SHARPNESS = "HapticSharpnessControl"

/**
 * [Simpler] for a rendered AHAP clip, `{continuous, transients}`. Curve values and the intensity of
 * a transient are square roots of the clip's own numbers; a transient's sharpness is not.
 */
fun Simpler.ahap(input: JSONObject, settings: Settings): JSONObject {
  val limits = Limits(settings)
  val out = JSONObject(input.toString())
  val continuous = out.getJSONObject("continuous")
  continuous.put("Pattern", continuousPattern(continuous.getJSONArray("Pattern"), limits))
  val transients = out.optJSONObject("transients")
  val events =
      if (limits.emphasis && transients != null) {
        transientEvents(transients.getJSONArray("Pattern"), limits)
      } else {
        emptyList()
      }
  if (events.isEmpty()) {
    out.put("transients", JSONObject.NULL)
  } else {
    transients?.put("Pattern", array(events))
  }
  return out
}

private fun array(items: List<Any>) = JSONArray().also { out -> items.forEach { out.put(it) } }

private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

private fun List<JSONObject>.curve(id: String): JSONObject? =
    firstNotNullOfOrNull { it.optJSONObject("ParameterCurve")?.takeIf { c -> c.getString("ParameterID") == id } }

private fun JSONObject.points(): List<Point> =
    getJSONArray("ParameterCurveControlPoints").objects().map {
      Point(it.getDouble("Time"), it.getDouble("ParameterValue"))
    }

private fun controlPoints(points: List<Point>) =
    array(points.map { JSONObject().put("ParameterValue", it.value).put("Time", it.ms) })

private fun JSONObject.set(points: List<Point>) {
  put("ParameterCurveControlPoints", controlPoints(points))
}

private fun continuousPattern(pattern: JSONArray, limits: Limits): JSONArray {
  val entries = pattern.objects()
  val intensity = entries.curve(INTENSITY)
  if (limits.fixedStrength && intensity != null) {
    intensity.set(fullOrNothing(intensity.points(), sqrt(Constants.fullStrengthFrom)))
  }
  val low = sqrt(limits.low)
  val high = sqrt(limits.high)
  fun tune(value: Double) =
      if (limits.fixedFrequency) sqrt(limits.middle) else value.coerceIn(low, high)
  val sharpness = entries.curve(SHARPNESS)
  if (sharpness != null) {
    val points = sharpness.points()
    sharpness.set(
        if (limits.fixedFrequency) {
          points.map { Point(it.ms, tune(it.value)) }
        } else {
          clamp(points, low, high)
        },
    )
    return pattern
  }
  if (intensity == null || tune(0.0) == 0.0) return pattern
  val times = intensity.points()
  val curve =
      JSONObject()
          .put("ParameterID", SHARPNESS)
          .put("Time", times.first().ms)
          .put(
              "ParameterCurveControlPoints",
              controlPoints(listOf(times.first(), times.last()).map { Point(it.ms, tune(0.0)) }),
          )
  val after = entries.indexOfFirst { it.optJSONObject("ParameterCurve") === intensity }
  val out = entries.toMutableList()
  out.add(after + 1, JSONObject().put("ParameterCurve", curve))
  return array(out)
}

private fun transientEvents(pattern: JSONArray, limits: Limits): List<JSONObject> =
    pattern.objects().mapNotNull { entry ->
      val event = entry.getJSONObject("Event")
      val parameters = event.getJSONArray("EventParameters").objects()
      fun value(id: String) =
          parameters.first { it.getString("ParameterID") == id }.getDouble("ParameterValue")
      val strength = value("HapticIntensity")
      if (limits.fixedStrength && strength * strength < Constants.fullStrengthFrom) {
        return@mapNotNull null
      }
      val sharpness =
          if (limits.fixedFrequency) {
            limits.middle
          } else {
            value("HapticSharpness").coerceIn(limits.low, limits.high)
          }
      fun parameter(id: String, value: Double) =
          JSONObject().put("ParameterID", id).put("ParameterValue", value)
      event.put(
          "EventParameters",
          array(
              listOf(
                  parameter("HapticIntensity", if (limits.fixedStrength) 1.0 else strength),
                  parameter("HapticSharpness", sharpness),
              ),
          ),
      )
      entry
    }
