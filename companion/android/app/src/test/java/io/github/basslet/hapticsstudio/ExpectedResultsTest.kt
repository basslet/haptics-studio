/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio

import io.github.basslet.hapticsstudio.ui.TextCases
import io.github.basslet.hapticsstudio.units.DrawCases
import io.github.basslet.hapticsstudio.units.ExpectedCases
import io.github.basslet.hapticsstudio.units.ExpectedCases.assertCases
import io.github.basslet.hapticsstudio.units.PlayCases
import io.github.basslet.hapticsstudio.units.SimplerCases
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every case of `companion/shared/expected`, one test per file. */
class ExpectedResultsTest {
  private val units: Map<String, (JSONObject) -> Unit> =
      mapOf(
          "Shape" to DrawCases::shape,
          "Ring" to DrawCases::ring,
          "Dial" to DrawCases::dial,
          "PlayLogic" to PlayCases::play,
          "Simpler" to SimplerCases::simpler,
          "Length" to TextCases::length,
          "Age" to TextCases::age,
      )

  private fun run(unit: String) = assertCases(unit, units.getValue(unit))

  @Test fun shape() = run("Shape")

  @Test fun ring() = run("Ring")

  @Test fun dial() = run("Dial")

  @Test fun playLogic() = run("PlayLogic")

  @Test fun simpler() = run("Simpler")

  @Test fun length() = run("Length")

  @Test fun age() = run("Age")

  @Test
  fun everyFileHasItsUnit() {
    val files = File(System.getProperty("expectedDir")!!).list()!!.filterNot { it.startsWith(".") }
    // What the two apps render: Ahap for the iPhone, Android for `SharedClipsTest`.
    assertEquals((units.keys + "Ahap" + "Vibration").map { "$it.json" }.sorted(), files.sorted())
  }

  @Test
  fun anEmptyFileFails() {
    for ((unit, check) in units) {
      assertEquals(listOf("$unit: no cases"), ExpectedCases.failures(unit, "[]", check))
    }
  }

  private fun assertRejected(unit: String, change: (JSONObject) -> Unit) {
    val case = JSONArray(ExpectedCases.text(unit)).getJSONObject(0)
    assertEquals(emptyList<String>(), failuresOf(unit, case))
    change(case)
    assertTrue("$unit accepted $case", failuresOf(unit, case).size == 1)
  }

  private fun failuresOf(unit: String, case: JSONObject) =
      ExpectedCases.failures(unit, JSONArray().put(case).toString(), units.getValue(unit))

  @Test
  fun anUnknownUnitOrFieldFails() {
    for (unit in units.keys) {
      assertRejected(unit) { it.put("unit", "Other") }
      assertRejected(unit) { it.put("extra", 1) }
    }
    assertRejected("Ring") { it.getJSONObject("shape").put("case", "typo") }
  }

  @Test
  fun anUnknownModeFails() {
    for (unit in listOf("Ring", "PlayLogic")) assertRejected(unit) { it.put("mode", "shake") }
  }
}
