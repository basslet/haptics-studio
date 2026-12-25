/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.units.Age
import io.github.basslet.hapticsstudio.units.ExpectedCases.fields
import io.github.basslet.hapticsstudio.units.ExpectedCases.same
import io.github.basslet.hapticsstudio.units.Length
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.json.JSONObject
import org.w3c.dom.Element

/** Length and age cases, with the words of `strings.xml`. */
object TextCases : Words {
  private val resources =
      DocumentBuilderFactory.newInstance()
          .newDocumentBuilder()
          .parse(File("src/main/res/values/strings.xml"))
          .documentElement

  private fun named(tag: String, id: Int, ids: Class<*>): Element {
    val name = ids.fields.single { it.getInt(null) == id }.name
    val all = resources.getElementsByTagName(tag)
    return (0 until all.length).map { all.item(it) as Element }.single { it.getAttribute("name") == name }
  }

  override fun string(id: Int, vararg args: Any): String =
      named("string", id, R.string::class.java).textContent.format(Locale.ENGLISH, *args)

  override fun plural(id: Int, count: Int): String {
    val items = named("plurals", id, R.plurals::class.java).getElementsByTagName("item")
    val quantity = if (count == 1) "one" else "other"
    val item = (0 until items.length).map { items.item(it) as Element }.single { it.getAttribute("quantity") == quantity }
    return item.textContent.format(Locale.ENGLISH, count)
  }

  fun length(case: JSONObject) {
    fields(case, "lengthMs elapsedMs text listText")
    val elapsed = if (case.isNull("elapsedMs")) null else case.getLong("elapsedMs")
    val length = Length.of(case.getInt("lengthMs"), elapsed)
    same(case.getString("text"), length.text(this), "text")
    same(case.getString("listText"), length.listText(this), "listText")
  }

  fun age(case: JSONObject) {
    fields(case, "seconds text spoken")
    val age = Age.of(case.getLong("seconds"))
    same(case.getString("text"), age.text(this), "text")
    same(case.getString("spoken"), age.spoken(this), "spoken")
  }
}
