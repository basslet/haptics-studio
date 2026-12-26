/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.basslet.hapticsstudio.units.Column
import io.github.basslet.hapticsstudio.units.Method
import io.github.basslet.hapticsstudio.units.Phone
import io.github.basslet.hapticsstudio.units.Settings
import io.github.basslet.hapticsstudio.units.Simpler
import org.json.JSONException
import org.json.JSONObject

/**
 * The three simpler phones as the person has set them, kept over a restart. [read] and [write] are
 * the store; a `null` value removes the key.
 */
class SimplerPhones(
    private val read: (String) -> String?,
    private val write: (String, String?) -> Unit,
) {
  private var selectedState by mutableStateOf(Phone.entries.find { it.name == read(SELECTED) })

  /** The one that is on, or `null` for off. */
  var selected: Phone?
    get() = selectedState
    set(value) {
      selectedState = value
      write(SELECTED, value?.name)
    }

  private val changed =
      mutableStateMapOf<Phone, Settings>().apply {
        for (phone in Phone.entries) read(key(phone))?.let(::decode)?.let { put(phone, it) }
      }

  val active: Settings?
    get() = selected?.let(::settings)

  /** Whether Reset would change something about the one that is on. */
  val isChanged: Boolean
    get() = selected?.let { settings(it) != preset(it) } == true

  fun settings(phone: Phone): Settings = changed[phone] ?: preset(phone)

  /** Keeps the settings of the one that is on. */
  fun set(settings: Settings) {
    val phone = selected ?: return
    changed[phone] = settings
    write(key(phone), encode(settings))
  }

  fun reset() {
    val phone = selected ?: return
    changed.remove(phone)
    write(key(phone), null)
  }

  private fun preset(phone: Phone) = Simpler.preset(phone, Column.WAVEFORM)

  private fun key(phone: Phone) = "$SELECTED.${phone.name}"

  private fun encode(settings: Settings) =
      JSONObject()
          .put("method", settings.method?.name)
          .put("fixedStrength", settings.fixedStrength)
          .put("fixedFrequency", settings.fixedFrequency)
          .put("emphasis", settings.emphasis)
          .put("low", settings.range.first)
          .put("high", settings.range.last)
          .toString()

  /** `null`, which means the start values, for what an earlier or later version kept otherwise. */
  private fun decode(text: String): Settings? =
      try {
        val json = JSONObject(text)
        Settings(
            Method.entries.find { it.name == json.optString("method") },
            json.getBoolean("fixedStrength"),
            json.getBoolean("fixedFrequency"),
            json.getBoolean("emphasis"),
            json.getInt("low")..json.getInt("high"),
        )
      } catch (_: JSONException) {
        null
      }

  private companion object {
    const val SELECTED = "simplerPhone"
  }
}
