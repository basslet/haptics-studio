/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.units

import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue

/** The case files of `companion/shared/expected`, and how their results are compared. */
object ExpectedCases {
  fun text(unit: String): String = javaClass.getResource("/$unit.json")!!.readText()

  /** What is wrong with [file], one line per failing case. */
  fun failures(unit: String, file: String, run: (JSONObject) -> Unit): List<String> {
    val cases = JSONArray(file)
    if (cases.length() == 0) return listOf("$unit: no cases")
    return (0 until cases.length()).mapNotNull { i ->
      val case = cases.getJSONObject(i)
      val name = "$unit, ${case.optString("case", "case $i without a name")}"
      try {
        check(case.getString("unit") == unit) { "unit ${case.getString("unit")}" }
        case.getString("case")
        run(case)
        null
      } catch (e: Exception) {
        "$name: $e"
      } catch (e: AssertionError) {
        "$name: ${e.message}"
      } catch (e: NotImplementedError) {
        "$name: ${e.message}"
      }
    }
  }

  fun assertCases(unit: String, run: (JSONObject) -> Unit) {
    val failures = failures(unit, text(unit), run)
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  fun fields(json: JSONObject, required: String, optional: String = "") {
    val keys = json.keys().asSequence().toSet() - "unit" - "case"
    val needed = required.split(" ").toSet()
    val missing = needed - keys
    val unknown = keys - needed - optional.split(" ").toSet()
    check(missing.isEmpty() && unknown.isEmpty()) { "missing fields $missing, unknown fields $unknown" }
  }

  fun same(expected: Any, actual: Any, path: String) {
    when (expected) {
      is JSONObject -> {
        check(actual is JSONObject && actual.keySet() == expected.keySet()) { differs(path, expected, actual) }
        for (key in expected.keySet()) same(expected.get(key), (actual as JSONObject).get(key), "$path.$key")
      }
      is JSONArray -> {
        check(actual is JSONArray && actual.length() == expected.length()) { differs(path, expected, actual) }
        for (i in 0 until expected.length()) same(expected.get(i), (actual as JSONArray).get(i), "$path[$i]")
      }
      is Number ->
          check(actual is Number && abs(actual.toDouble() - expected.toDouble()) <= 0.001) {
            differs(path, expected, actual)
          }
      else -> check(expected == actual) { differs(path, expected, actual) }
    }
  }

  private fun differs(path: String, expected: Any, actual: Any) = "$path: expected $expected, was $actual"

  fun array(items: List<Any?>): JSONArray = JSONArray().also { out -> items.forEach { out.put(it ?: JSONObject.NULL) } }
}
