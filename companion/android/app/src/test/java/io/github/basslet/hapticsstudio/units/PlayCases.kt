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

/** PlayLogic cases. */
object PlayCases {
  private fun finger(event: JSONArray, at: Int): Int {
    check(event.length() == at || event.length() == at + 1) { "event $event" }
    return event.optInt(at, 1)
  }

  private fun event(json: JSONArray): PlayEvent =
      when (val name = json.getString(0)) {
        "press" -> PlayEvent.Press(finger(json, 2))
        "release" -> PlayEvent.Release(finger(json, 2))
        "cancel" -> PlayEvent.Cancel(finger(json, 2))
        "turn" -> PlayEvent.Turn(json.getDouble(2), finger(json, 3))
        "activate", "leave", "ended" -> {
          check(json.length() == 2) { "event $json" }
          when (name) {
            "activate" -> PlayEvent.Activate
            "leave" -> PlayEvent.Leave
            else -> PlayEvent.Ended
          }
        }
        else -> error("unknown event $name")
      }

  fun play(case: JSONObject) {
    fields(case, "mode lengthMs events commands", optional = "gripDeg")
    val logic =
        PlayLogic(
            DrawCases.mode(case.getString("mode")),
            case.getInt("lengthMs"),
            case.optDouble("gripDeg", 0.0),
        )
    val events = case.getJSONArray("events")
    val commands =
        (0 until events.length()).mapNotNull { i ->
          val json = events.getJSONArray(i)
          val atMs = json.getLong(1)
          logic.on(event(json), atMs)?.let {
            array(listOf(if (it == Command.START) "start" else "stop", atMs))
          }
        }
    same(case.getJSONArray("commands"), array(commands), "commands")
  }
}
