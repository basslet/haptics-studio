/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

import io.github.basslet.hapticsstudio.model.AndroidWaveform
import io.github.basslet.hapticsstudio.units.ExpectedCases.array
import io.github.basslet.hapticsstudio.units.ExpectedCases.fields
import io.github.basslet.hapticsstudio.units.ExpectedCases.same
import org.json.JSONArray
import org.json.JSONObject

/** Simpler cases. */
object SimplerCases {
  private fun range(json: JSONArray): IntRange {
    check(json.length() == 2) { "range $json" }
    return json.getInt(0)..json.getInt(1)
  }

  private fun settings(json: JSONObject): Settings {
    fields(json, "method fixedStrength fixedFrequency emphasis range")
    val method =
        if (json.isNull("method")) {
          null
        } else {
          when (val name = json.getString("method")) {
            "envelope" -> Method.ENVELOPE
            "waveform" -> Method.WAVEFORM
            "onoff" -> Method.ONOFF
            else -> error("unknown method $name")
          }
        }
    return Settings(
        method,
        json.getBoolean("fixedStrength"),
        json.getBoolean("fixedFrequency"),
        json.getBoolean("emphasis"),
        range(json.getJSONArray("range")),
    )
  }

  private fun writeSettings(settings: Settings) =
      JSONObject()
          .put("method", settings.method?.name?.lowercase() ?: JSONObject.NULL)
          .put("fixedStrength", settings.fixedStrength)
          .put("fixedFrequency", settings.fixedFrequency)
          .put("emphasis", settings.emphasis)
          .put("range", array(listOf(settings.range.first, settings.range.last)))

  private fun preset(case: JSONObject) {
    fields(case, "kind phone column settings")
    val phone =
        when (val name = case.getString("phone")) {
          "mid-range" -> Phone.MID_RANGE
          "budget" -> Phone.BUDGET
          "old" -> Phone.OLD
          else -> error("unknown phone $name")
        }
    val column =
        when (val name = case.getString("column")) {
          "ahap" -> Column.AHAP
          "waveform" -> Column.WAVEFORM
          else -> error("unknown column $name")
        }
    same(case.getJSONObject("settings"), writeSettings(Simpler.preset(phone, column)), "settings")
  }

  private fun movedRange(case: JSONObject) {
    fields(case, "kind range end to output")
    val end =
        when (val name = case.getString("end")) {
          "low" -> End.LOW
          "high" -> End.HIGH
          else -> error("unknown end $name")
        }
    val out = Simpler.range(range(case.getJSONArray("range")), end, case.getInt("to"))
    same(case.getJSONArray("output"), array(listOf(out.first, out.last)), "output")
  }

  private fun waveform(json: JSONObject): AndroidWaveform {
    fields(json, "amplitudes timings")
    return AndroidWaveform.fromJson(json)
  }

  private fun writeWaveform(waveform: AndroidWaveform) =
      JSONObject()
          .put("amplitudes", array(waveform.amplitudes.toList()))
          .put("timings", array(waveform.timings.toList()))

  private fun reduced(case: JSONObject, kind: String) {
    fields(case, "kind settings input output")
    val settings = settings(case.getJSONObject("settings"))
    val input = case.getJSONObject("input")
    val output =
        when (kind) {
          "shape" -> DrawCases.writeShape(Simpler.shape(DrawCases.readShape(input), settings))
          "waveform" -> writeWaveform(Simpler.waveform(waveform(input), settings))
          else -> {
            fields(input, "continuous transients")
            Simpler.ahap(input, settings)
          }
        }
    same(case.getJSONObject("output"), output, "output")
  }

  fun simpler(case: JSONObject) {
    when (val kind = case.getString("kind")) {
      "preset" -> preset(case)
      "range" -> movedRange(case)
      "shape", "ahap", "waveform" -> reduced(case, kind)
      else -> error("unknown kind $kind")
    }
  }
}
