/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.playback

import android.content.res.AssetManager
import io.github.basslet.hapticsstudio.model.AndroidPwle
import io.github.basslet.hapticsstudio.model.AndroidWaveform
import io.github.basslet.hapticsstudio.units.Shape
import org.json.JSONObject

/** A clip as [Player] takes it: rendered, with its sound. */
data class RenderedClip(
    val id: String,
    val name: String,
    val shape: Shape,
    val waveform: AndroidWaveform?,
    val withoutEmphasis: AndroidWaveform?,
    val sound: SoundSource?,
    /** Seconds; the sound ends here. The haptics come cut already. */
    val trimAt: Double? = null,
    val envelope: AndroidPwle? = null,
)

/**
 * The demos and the lesson clips the app carries, in the order of their index. [read] returns the
 * text of a file in the `clips` folder.
 */
class ClipLibrary(read: (String) -> String) {
  constructor(
      assets: AssetManager
  ) : this({ name -> assets.open("clips/$name").bufferedReader().use { it.readText() } })

  val demos: List<RenderedClip>
  val lessons: List<RenderedClip>

  init {
    val index = JSONObject(read("index.json")).getJSONArray("clips")
    val entries = List(index.length()) { index.getJSONObject(it) }
    fun load(use: String) =
        entries
            .filter { it.getString("use") == use }
            .map { clip(it, JSONObject(read(it.getString("file")))) }
    demos = load("demo")
    lessons = load("lesson")
  }

  private fun clip(entry: JSONObject, file: JSONObject) =
      RenderedClip(
          id = entry.getString("id"),
          name = entry.getString("name"),
          shape = Shape.from(file.getJSONObject("haptic")),
          waveform = AndroidWaveform.fromJson(file.getJSONObject("waveform")),
          withoutEmphasis =
              AndroidWaveform.fromJson(
                  file.getJSONObject("withoutEmphasis").getJSONObject("waveform")),
          sound =
              if (entry.isNull("sound")) null
              else SoundSource("clips/${entry.getString("sound")}", inAssets = true),
          envelope = AndroidPwle.fromJson(file.getJSONObject("envelope")),
      )
}
